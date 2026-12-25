package com.hyder.tudu.sync

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hyder.tudu.app.AndroidKeystoreTokenStore
import com.hyder.tudu.app.AndroidPreferencesStore
import com.hyder.tudu.app.AndroidSpendAlertsBridge
import com.hyder.tudu.data.local.AndroidDatabaseFactory
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.service.TuduNotificationListenerService
import com.hyder.tudu.shared.MoneyFormatter
import com.hyder.tudu.shared.SpendSettingsConfig
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UserSettingsDocument
import com.hyder.tudu.shared.sync.IngestNotificationRequestDto
import com.hyder.tudu.shared.sync.SyncAuthException
import com.hyder.tudu.shared.sync.SyncOrchestrator
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Background outbox push + gapless delta pull worker.
 * Uses NetworkType.CONNECTED (safe with Tailscale/VPN active on Android without blocking on unmetered/non-roaming).
 */
class TuduSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val tokenStore = AndroidKeystoreTokenStore(applicationContext)
        if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
            return Result.success()
        }

        val db = AndroidDatabaseFactory.getInstance(applicationContext)
        val prefs = AndroidPreferencesStore(applicationContext)
        val api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
        return try {
            val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
            val localStore = RoomSyncLocalStore(db, defaultClientId = clientId)
            val orchestrator = SyncOrchestrator(api = api, store = localStore)
            val nowUtc = System.currentTimeMillis()
            val cutoffHour = prefs.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(nowUtc, TimeZone.getDefault().id, cutoffHour)
            orchestrator.syncNow(todayLogicalDate = today, nowUtc = nowUtc)
            Result.success()
        } catch (e: SyncAuthException) {
            Log.w("TuduSyncWorker", "Sync auth failed: ${e.message}")
            Result.failure()
        } catch (e: IllegalArgumentException) {
            Log.w("TuduSyncWorker", "Invalid server configuration: ${e.message}")
            Result.failure()
        } catch (e: Exception) {
            Log.w("TuduSyncWorker", "Background sync will retry: ${e.message}")
            Result.retry()
        } finally {
            api.close()
        }
    }
}

/**
 * Nightly 95-day local eviction worker enforcing the 5-check safety gate and
 * strictly bypassing sync_outbox so local pruning never sends deletes to labserver.
 */
class TuduEvictionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = AndroidDatabaseFactory.getInstance(applicationContext)
        val prefs = AndroidPreferencesStore(applicationContext)
        return try {
            val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
            val localStore = RoomSyncLocalStore(db, defaultClientId = clientId)
            val cutoffHour = prefs.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(System.currentTimeMillis(), TimeZone.getDefault().id, cutoffHour)
            localStore.runNightlyEviction(todayLogicalDate = today, retentionDays = 95)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

/**
 * Durable notification outbox flush worker: pushes queued CIBC / Google Wallet
 * notifications to labserver (`POST /api/v1/notifications/ingest`), prunes sent rows
 * older than 30 days, and immediately triggers a delta sync when at least one succeeds.
 */
class TuduNotificationFlushWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val tokenStore = AndroidKeystoreTokenStore(applicationContext)
        if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
            return Result.success()
        }

        val db = AndroidDatabaseFactory.getInstance(applicationContext)
        val dao = db.rawNotificationOutboxDao()
        val batch = dao.getPendingBatch(limit = 50)
        if (batch.isEmpty()) {
            return Result.success()
        }

        val api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
        var succeededCount = 0
        var hadTransientFailure = false
        var hadAuthFailure = false

        try {
            for (row in batch) {
                try {
                    api.ingestNotification(
                        IngestNotificationRequestDto(
                            packageName = row.packageName,
                            channelId = row.channelId,
                            title = row.title,
                            body = row.body,
                            postedAtUtc = row.postedAtUtc,
                            tzIana = row.tzIana,
                        ),
                    )
                    dao.markSent(row.payloadSha256)
                    succeededCount += 1
                } catch (authError: SyncAuthException) {
                    dao.markFailed(row.payloadSha256, authError.message ?: "auth error")
                    hadAuthFailure = true
                    break
                } catch (e: Exception) {
                    dao.markFailed(row.payloadSha256, e.message ?: "ingest error")
                    hadTransientFailure = true
                }
            }

            val pruneBeforeUtc = System.currentTimeMillis() - SENT_RETENTION_MS
            dao.pruneSentBefore(pruneBeforeUtc)

            if (succeededCount > 0) {
                TuduWorkScheduler.enqueueImmediateSync(applicationContext)
            }
        } finally {
            api.close()
        }

        return when {
            hadAuthFailure -> Result.failure()
            hadTransientFailure -> Result.retry()
            else -> Result.success()
        }
    }

    private companion object {
        const val SENT_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    }
}

/**
 * Periodic listener watchdog: requests NotificationListenerService rebind if Android
 * unbound it during memory pressure and flushes any unsent notification outbox rows.
 */
class TuduListenerHealthWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            TuduNotificationListenerService.requestRebind(applicationContext)
            val db = AndroidDatabaseFactory.getInstance(applicationContext)
            if (db.rawNotificationOutboxDao().getPendingBatch(limit = 1).isNotEmpty()) {
                TuduWorkScheduler.enqueueNotificationFlush(applicationContext)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

/**
 * Sunday 8:00 PM local-time weekly spend digest worker.
 * Summarizes the trailing 7 logical days of operating spend and re-schedules itself for next Sunday.
 */
class WeeklySpendDigestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AndroidDatabaseFactory.getInstance(applicationContext)
            val settingsEntity = db.userSettingsDao().getById(UserSettingsDocument.DEFAULT_ID)
            val spendConfig = settingsEntity?.let {
                runCatching {
                    json.decodeFromString(SpendSettingsConfig.serializer(), it.spendSettingsJson)
                }.getOrDefault(SpendSettingsConfig())
            } ?: SpendSettingsConfig()

            if (!spendConfig.weeklySpendDigest) {
                return Result.success()
            }

            val prefs = AndroidPreferencesStore(applicationContext)
            val cutoffHour = prefs.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(System.currentTimeMillis(), TimeZone.getDefault().id, cutoffHour)
            val weekStart = Temporal.addDays(today, -6)

            val recentTxs = db.spendDao().listAllActiveTransactions().filter { tx ->
                tx.logicalDate in weekStart..today &&
                    tx.entryType != "REFUND_CREDIT" &&
                    tx.isExcludedLarge == 0 &&
                    tx.status !in IGNORED_DIGEST_STATUSES
            }
            val totalMinor = recentTxs.sumOf { it.homeAmountMinor }
            val formattedTotal = MoneyFormatter.format(totalMinor, spendConfig.currencyCode, includeCode = true)
            val txLabel = if (recentTxs.size == 1) "1 transaction" else "${recentTxs.size} transactions"

            AndroidSpendAlertsBridge(applicationContext).notifyWeeklySpendDigest(
                title = "Weekly Spend Digest",
                summary = "Last 7 days: $formattedTotal across $txLabel.",
            )

            // Chain next Sunday 8:00 PM local execution
            TuduWorkScheduler.scheduleWeeklySpendDigest(applicationContext, enabled = true)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val IGNORED_DIGEST_STATUSES = setOf(
            "PENDING_INBOX",
            "DISMISSED",
            "MERGED_SECONDARY",
            "PREAUTH_RELEASE",
            "PROVISIONAL_HOLD",
            "TRANSIT_TAP_HOLD",
        )
    }
}

object TuduWorkScheduler {
    private const val PERIODIC_SYNC_NAME = "tudu_periodic_sync"
    private const val IMMEDIATE_SYNC_NAME = "tudu_immediate_sync"
    private const val NIGHTLY_EVICTION_NAME = "tudu_nightly_eviction"
    private const val NOTIFICATION_FLUSH_NAME = "tudu_notification_flush"
    private const val LISTENER_HEALTH_NAME = "tudu_listener_health"
    private const val WEEKLY_SPEND_DIGEST_NAME = "tudu_weekly_spend_digest"

    fun scheduleAll(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)

        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodicSync = PeriodicWorkRequestBuilder<TuduSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(syncConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_SYNC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicSync,
        )

        val evictionConstraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val nightlyEviction = PeriodicWorkRequestBuilder<TuduEvictionWorker>(24, TimeUnit.HOURS)
            .setConstraints(evictionConstraints)
            .build()

        wm.enqueueUniquePeriodicWork(
            NIGHTLY_EVICTION_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            nightlyEviction,
        )

        val listenerHealth = PeriodicWorkRequestBuilder<TuduListenerHealthWorker>(6, TimeUnit.HOURS)
            .build()

        wm.enqueueUniquePeriodicWork(
            LISTENER_HEALTH_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            listenerHealth,
        )
    }

    fun scheduleBackgroundWork(context: Context) {
        scheduleAll(context)
    }

    fun enqueueImmediateSync(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<TuduSyncWorker>()
            .setConstraints(syncConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(IMMEDIATE_SYNC_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun requestImmediateSync(context: Context) {
        enqueueImmediateSync(context)
    }

    fun enqueueNotificationFlush(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val flushConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<TuduNotificationFlushWorker>()
            .setConstraints(flushConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(
            NOTIFICATION_FLUSH_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    fun scheduleWeeklySpendDigest(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(WEEKLY_SPEND_DIGEST_NAME)
            return
        }
        val delayMs = computeDelayToNextSunday8PmMs()
        val request = OneTimeWorkRequestBuilder<WeeklySpendDigestWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniqueWork(
            WEEKLY_SPEND_DIGEST_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    internal fun computeDelayToNextSunday8PmMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 20)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val daysUntilSunday = (Calendar.SUNDAY - get(Calendar.DAY_OF_WEEK) + 7) % 7
            add(Calendar.DAY_OF_YEAR, daysUntilSunday)
            if (timeInMillis <= nowMs + 60_000L) {
                add(Calendar.DAY_OF_YEAR, 7)
            }
        }
        return (cal.timeInMillis - nowMs).coerceAtLeast(60_000L)
    }
}
