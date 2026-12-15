package com.hyder.tudu.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.service.FocusTimerActionBus
import com.hyder.tudu.service.FocusTimerForegroundService
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.LiveTimerAction
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.LiveTimerSnapshot
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.sync.SyncOrchestrator
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import com.hyder.tudu.sync.TuduWorkScheduler
import kotlinx.coroutines.flow.Flow
import java.util.TimeZone

/**
 * Android 17 (API 29-37) tactile haptics wired directly to View.performHapticFeedback.
 */
class AndroidPlatformHaptics(
    private val hostViewProvider: () -> View?,
) : AppHaptics {
    override fun perform(cue: HapticCue) {
        val view = hostViewProvider() ?: return
        val constant = when (cue) {
            HapticCue.CONFIRM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.REJECT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            HapticCue.SEGMENT_TICK -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            HapticCue.GESTURE_THRESHOLD -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.TOGGLE_ON -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.TOGGLE_OFF -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }
}

class AndroidLiveTimerBridge(
    context: Context,
) : LiveTimerBridge {
    private val appContext = context.applicationContext

    override val actions: Flow<LiveTimerAction> = FocusTimerActionBus.actions

    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) {
        startOrUpdate(
            LiveTimerSnapshot(
                blockTitle = blockTitle,
                totalSeconds = remainingSeconds.coerceAtLeast(1L),
                elapsedSeconds = if (isOvertime) remainingSeconds else 0L,
                remainingSeconds = if (isOvertime) 0L else remainingSeconds,
                isOvertime = isOvertime,
                overtimeSeconds = if (isOvertime) remainingSeconds else 0L,
            ),
        )
    }

    override fun startOrUpdate(snapshot: LiveTimerSnapshot) {
        FocusTimerForegroundService.startOrUpdate(appContext, snapshot)
    }

    override fun stop() {
        FocusTimerForegroundService.stop(appContext)
    }
}

class AndroidTransactionIngestSource : TransactionIngestSource {
    override fun isCaptureEnabled(): Boolean = false
}

class AndroidPreferencesStore(
    context: Context,
) : AppPreferencesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): UserPreferencesSnapshot {
        val reducedMotionOverride = if (prefs.contains(KEY_REDUCED_MOTION)) {
            prefs.getBoolean(KEY_REDUCED_MOTION, false)
        } else {
            null
        }
        val orderRaw = prefs.getString(KEY_TASK_ORDER, null).orEmpty()
        val orderIds = if (orderRaw.isBlank()) emptyList() else orderRaw.split(",").filter { it.isNotBlank() }

        return UserPreferencesSnapshot(
            themePolarityWire = prefs.getString(KEY_POLARITY, "DARK") ?: "DARK",
            highContrast = prefs.getBoolean(KEY_HIGH_CONTRAST, false),
            reducedMotionOverride = reducedMotionOverride,
            reducedTransparency = prefs.getBoolean(KEY_REDUCED_TRANSPARENCY, false),
            logicalDayCutoffHour = prefs.getInt(KEY_CUTOFF_HOUR, Temporal.DEFAULT_CUTOFF_HOUR),
            lateStartSilentThresholdMinutes = prefs.getInt(KEY_LATE_START_THRESHOLD, 5),
            lateStartDefaultAction = LateStartDefaultAction.fromWire(prefs.getString(KEY_LATE_START_ACTION, null)),
            defaultBreakMinutes = prefs.getInt(KEY_DEFAULT_BREAK, 10),
            workWindowStartMinute = prefs.getInt(KEY_WINDOW_START, 9 * 60),
            workWindowEndMinute = prefs.getInt(KEY_WINDOW_END, 17 * 60 + 30),
            taskOrderIds = orderIds,
        )
    }

    override fun save(snapshot: UserPreferencesSnapshot) {
        prefs.edit().apply {
            putString(KEY_POLARITY, snapshot.themePolarityWire)
            putBoolean(KEY_HIGH_CONTRAST, snapshot.highContrast)
            val reducedMotionOverride = snapshot.reducedMotionOverride
            if (reducedMotionOverride != null) {
                putBoolean(KEY_REDUCED_MOTION, reducedMotionOverride)
            } else {
                remove(KEY_REDUCED_MOTION)
            }
            putBoolean(KEY_REDUCED_TRANSPARENCY, snapshot.reducedTransparency)
            putInt(KEY_CUTOFF_HOUR, snapshot.logicalDayCutoffHour)
            putInt(KEY_LATE_START_THRESHOLD, snapshot.lateStartSilentThresholdMinutes)
            putString(KEY_LATE_START_ACTION, snapshot.lateStartDefaultAction.wireValue)
            putInt(KEY_DEFAULT_BREAK, snapshot.defaultBreakMinutes)
            putInt(KEY_WINDOW_START, snapshot.workWindowStartMinute)
            putInt(KEY_WINDOW_END, snapshot.workWindowEndMinute)
            putString(KEY_TASK_ORDER, snapshot.taskOrderIds.joinToString(","))
            apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "tudu_app_prefs"
        const val KEY_POLARITY = "theme_polarity"
        const val KEY_HIGH_CONTRAST = "high_contrast"
        const val KEY_REDUCED_MOTION = "reduced_motion"
        const val KEY_REDUCED_TRANSPARENCY = "reduced_transparency"
        const val KEY_CUTOFF_HOUR = "logical_day_cutoff_hour"
        const val KEY_LATE_START_THRESHOLD = "late_start_threshold_min"
        const val KEY_LATE_START_ACTION = "late_start_default_action"
        const val KEY_DEFAULT_BREAK = "default_break_min"
        const val KEY_WINDOW_START = "work_window_start_min"
        const val KEY_WINDOW_END = "work_window_end_min"
        const val KEY_TASK_ORDER = "task_order_ids"
    }
}

class AndroidPermissionsBridge(
    context: Context,
) : PlatformPermissionsBridge {
    private val appContext = context.applicationContext

    override fun getStatus(): OsPermissionsStatus {
        val nm = appContext.getSystemService(NotificationManager::class.java)
        val notificationsGranted = nm?.areNotificationsEnabled() ?: false
        val promotedAllowed = if (Build.VERSION.SDK_INT >= 36) {
            runCatching { nm?.canPostPromotedNotifications() ?: false }.getOrDefault(false)
        } else {
            notificationsGranted
        }

        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        val exactAlarmsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (alarmManager?.canScheduleExactAlarms() ?: false)

        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val batteryIgnored = powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false

        val enabledListeners = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        val listenerEnabled = enabledListeners.contains(appContext.packageName)

        return OsPermissionsStatus(
            notificationsGranted = notificationsGranted,
            exactAlarmsGranted = exactAlarmsGranted,
            batteryOptimizationIgnored = batteryIgnored,
            promotedLiveUpdatesAllowed = promotedAllowed,
            notificationListenerEnabled = listenerEnabled,
        )
    }

    override fun requestOrOpenNotifications() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openExactAlarmSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openNotificationAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }
}

class AndroidSyncTrigger(
    context: Context,
    private val localStore: RoomSyncLocalStore,
    private val tokenStore: AndroidKeystoreTokenStore,
    private val preferencesStore: AndroidPreferencesStore,
) : SyncTrigger {
    private val appContext = context.applicationContext

    override fun requestImmediateSync() {
        TuduWorkScheduler.requestImmediateSync(appContext)
    }

    override suspend fun runSyncNow(): Result<String> {
        if (tokenStore.getBaseUrl().isNullOrBlank()) {
            return Result.failure(IllegalStateException("Configure Server URL first"))
        }
        if (tokenStore.getApiToken().isNullOrBlank()) {
            return Result.failure(IllegalStateException("Configure Bearer API Token first"))
        }
        val api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
        return try {
            val orchestrator = SyncOrchestrator(api = api, store = localStore)
            val nowUtc = System.currentTimeMillis()
            val cutoff = preferencesStore.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(nowUtc, TimeZone.getDefault().id, cutoff)
            val summary = orchestrator.syncNow(todayLogicalDate = today, nowUtc = nowUtc)
            Result.success(
                "Synced · pushed ${summary.pushedCount}, pulled ${summary.pulledCount}" +
                    if (summary.didBootstrap) " (bootstrapped)" else "",
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            api.close()
        }
    }
}
