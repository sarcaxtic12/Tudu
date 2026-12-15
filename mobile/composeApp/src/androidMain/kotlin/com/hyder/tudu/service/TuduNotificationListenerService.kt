package com.hyder.tudu.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.hyder.tudu.app.AndroidPreferencesStore
import com.hyder.tudu.data.local.AndroidDatabaseFactory
import com.hyder.tudu.data.local.RawNotificationOutboxEntity
import com.hyder.tudu.shared.NotificationFilter
import com.hyder.tudu.shared.NotificationFilterResult
import com.hyder.tudu.shared.RawNotificationExtras
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.sync.TuduWorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * Stateless Android NotificationListenerService capturing CIBC & Google Wallet notifications.
 *
 * Extracts all 7 standard notification extras strictly via [android.os.Bundle.getCharSequence]
 * (never getString, avoiding SpannableString ClassCastException/null drops), applies
 * [NotificationFilter] off the main binder thread, tracks OS-redacted notifications without
 * requesting RECEIVE_SENSITIVE_NOTIFICATIONS, and persists accepted payloads idempotently to
 * Room's `raw_notification_outbox` before enqueuing WorkManager flush.
 */
class TuduNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val packageName = sbn.packageName ?: return
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val extras = notification.extras

        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val summaryText = extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()
        val infoText = extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()
        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString() }
            .orEmpty()

        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notification.channelId
        } else {
            null
        }
        val postedAtUtcMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val tzIana = TimeZone.getDefault().id.ifBlank { Temporal.DEFAULT_TZ_IANA }

        val rawExtras = RawNotificationExtras(
            packageName = packageName,
            channelId = channelId,
            isGroupSummary = isGroupSummary,
            title = title,
            text = text,
            bigText = bigText,
            subText = subText,
            summaryText = summaryText,
            infoText = infoText,
            textLines = textLines,
            postedAtUtcMs = postedAtUtcMs,
            tzIana = tzIana,
        )

        val appContext = applicationContext
        serviceScope.launch {
            val prefsStore = AndroidPreferencesStore(appContext)
            val ignoreKeywords = prefsStore.load().ignoreKeywords
            val result = NotificationFilter.filter(
                extras = rawExtras,
                ignoreKeywords = ignoreKeywords,
                redactedMessage = resolveSystemRedactedMessage(),
            )

            when (result) {
                is NotificationFilterResult.Dropped -> return@launch
                is NotificationFilterResult.Redacted -> {
                    prefsStore.incrementRedactedNotificationCount()
                }
                is NotificationFilterResult.Accepted -> {
                    val entity = RawNotificationOutboxEntity(
                        payloadSha256 = result.payloadSha256,
                        packageName = result.packageName,
                        channelId = result.channelId,
                        title = result.title,
                        body = result.body,
                        postedAtUtc = result.postedAtUtcMs,
                        tzIana = result.tzIana,
                        status = "pending",
                        attemptCount = 0,
                        lastError = null,
                        createdAtUtc = System.currentTimeMillis(),
                    )
                    val rowId = AndroidDatabaseFactory
                        .getInstance(appContext)
                        .rawNotificationOutboxDao()
                        .insertIgnore(entity)
                    if (rowId != -1L) {
                        TuduWorkScheduler.enqueueNotificationFlush(appContext)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun resolveSystemRedactedMessage(): String? {
        val resId = Resources.getSystem().getIdentifier("redacted_notification_message", "string", "android")
        return if (resId != 0) runCatching { Resources.getSystem().getString(resId) }.getOrNull() else null
    }

    companion object {
        fun isNotificationAccessEnabled(context: Context): Boolean {
            val appContext = context.applicationContext
            val enabledListeners = runCatching {
                Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners").orEmpty()
            }.getOrDefault("")
            return enabledListeners.contains(appContext.packageName)
        }

        fun requestRebind(context: Context) {
            val appContext = context.applicationContext
            if (!isNotificationAccessEnabled(appContext)) return
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(appContext, TuduNotificationListenerService::class.java),
                )
            }
        }
    }
}
