package com.hyder.tudu.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.hyder.tudu.shared.LiveTimerAction
import com.hyder.tudu.shared.LiveTimerSnapshot
import com.hyder.tudu.shared.TaskLifecycleEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Process-local event bus connecting lock-screen notification actions back to [FocusViewModel].
 */
object FocusTimerActionBus {
    private val _actions = MutableSharedFlow<LiveTimerAction>(extraBufferCapacity = 16)
    val actions: SharedFlow<LiveTimerAction> = _actions.asSharedFlow()

    fun emit(action: LiveTimerAction) {
        _actions.tryEmit(action)
    }
}

/**
 * Handles lock-screen / Live Update notification action taps (Take Break, +5m, Keep Going, Pause/Resume)
 * and exact block-end alarm wakes.
 */
class FocusTimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAKE_BREAK -> FocusTimerActionBus.emit(LiveTimerAction.TAKE_BREAK)
            ACTION_EXTEND_5M -> FocusTimerActionBus.emit(LiveTimerAction.EXTEND_5M)
            ACTION_KEEP_GOING -> FocusTimerActionBus.emit(LiveTimerAction.KEEP_GOING)
            ACTION_TOGGLE_PAUSE -> FocusTimerActionBus.emit(LiveTimerAction.TOGGLE_PAUSE)
            ACTION_BLOCK_END_ALARM -> {
                // Only wake the foreground service if it is currently active (prevents ForegroundServiceDidNotStartInTimeException)
                if (!FocusTimerForegroundService.isServiceRunning) return
                val wakeIntent = Intent(context, FocusTimerForegroundService::class.java).apply {
                    action = FocusTimerForegroundService.CMD_ALARM_WAKE
                }
                val _ignored = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(wakeIntent)
                    } else {
                        context.startService(wakeIntent)
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_TAKE_BREAK = "com.hyder.tudu.action.TIMER_TAKE_BREAK"
        const val ACTION_EXTEND_5M = "com.hyder.tudu.action.TIMER_EXTEND_5M"
        const val ACTION_KEEP_GOING = "com.hyder.tudu.action.TIMER_KEEP_GOING"
        const val ACTION_TOGGLE_PAUSE = "com.hyder.tudu.action.TIMER_TOGGLE_PAUSE"
        const val ACTION_BLOCK_END_ALARM = "com.hyder.tudu.action.TIMER_BLOCK_END_ALARM"
    }
}

/**
 * Android `specialUse` Foreground Service driving the monotonic Focus timer while backgrounded or locked.
 * - Uses `SystemClock.elapsedRealtime()` anchor so countdown and overtime count-up never drift.
 * - On Android 16/17 (API 36+), posts a promoted Live Update notification with `Notification.ProgressStyle`,
 *   flips `setChronometerCountDown` from true -> false on overtime, and exposes up to 3 lock-screen actions.
 * - Uses `SCHEDULE_EXACT_ALARM` gated by `canScheduleExactAlarms()` with graceful `setAndAllowWhileIdle()` fallback.
 */
class FocusTimerForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null

    private var currentTitle: String = "Focus Block"
    private var totalSeconds: Long = 1800L
    private var baseElapsedSeconds: Long = 0L
    private var anchorRealtimeMs: Long = 0L
    private var isPaused: Boolean = false
    private var isBreak: Boolean = false
    private var nextBlockLabel: String? = null
    private var hasRunningState: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            CMD_STOP -> {
                cancelBlockEndAlarm()
                tickJob?.cancel()
                hasRunningState = false
                isServiceRunning = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            CMD_ALARM_WAKE -> {
                if (hasRunningState) {
                    postCurrentNotification(forceForeground = true)
                    return START_STICKY
                } else {
                    // Always satisfy startForeground contract before stopping if started via startForegroundService
                    postCurrentNotification(forceForeground = true)
                    isServiceRunning = false
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            CMD_UPDATE, null -> {
                if (intent != null && intent.hasExtra(EXTRA_TITLE)) {
                    currentTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Focus Block"
                    totalSeconds = intent.getLongExtra(EXTRA_TOTAL_SEC, 1800L).coerceAtLeast(1L)
                    baseElapsedSeconds = intent.getLongExtra(EXTRA_ELAPSED_SEC, 0L).coerceAtLeast(0L)
                    isPaused = intent.getBooleanExtra(EXTRA_IS_PAUSED, false)
                    isBreak = intent.getBooleanExtra(EXTRA_IS_BREAK, false)
                    nextBlockLabel = intent.getStringExtra(EXTRA_NEXT_LABEL)
                    anchorRealtimeMs = SystemClock.elapsedRealtime()
                    hasRunningState = true
                    isServiceRunning = true
                }
                if (!hasRunningState) {
                    postCurrentNotification(forceForeground = true)
                    isServiceRunning = false
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                postCurrentNotification(forceForeground = true)
                scheduleOrCancelBlockEndAlarm()
                restartMonotonicTicker()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isServiceRunning = false
        cancelBlockEndAlarm()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun computeCurrentElapsedSec(): Long {
        if (isPaused) return baseElapsedSeconds
        val deltaSec = ((SystemClock.elapsedRealtime() - anchorRealtimeMs).coerceAtLeast(0L)) / 1000L
        return baseElapsedSeconds + deltaSec
    }

    private fun restartMonotonicTicker() {
        tickJob?.cancel()
        if (isPaused) return
        tickJob = serviceScope.launch {
            while (isActive && hasRunningState && !isPaused) {
                delay(15_000L) // System chronometer ticks natively every 1s; refresh ProgressStyle segments every 15s
                postCurrentNotification(forceForeground = false)
            }
        }
    }

    private fun postCurrentNotification(forceForeground: Boolean) {
        val elapsedSec = computeCurrentElapsedSec()
        val isOvertime = elapsedSec >= totalSeconds
        val remainingSec = (totalSeconds - elapsedSec).coerceAtLeast(0L)
        val overtimeSec = (elapsedSec - totalSeconds).coerceAtLeast(0L)
        val notification = buildLiveUpdateNotification(
            elapsedSec = elapsedSec,
            remainingSec = remainingSec,
            overtimeSec = overtimeSec,
            isOvertime = isOvertime,
        )
        if (forceForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildLiveUpdateNotification(
        elapsedSec: Long,
        remainingSec: Long,
        overtimeSec: Long,
        isOvertime: Boolean,
    ): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val statusLabel = when {
            isPaused -> "Paused · ${TaskLifecycleEngine.formatTimerClock(remainingSec)} left"
            isOvertime -> "Overtime · ${nextBlockLabel?.let { "Up next: $it" } ?: "Tap to finish"}"
            isBreak -> "Break · ${nextBlockLabel?.let { "Up next: $it" } ?: "Recharge"}"
            else -> nextBlockLabel?.let { "Up next: $it" } ?: "Focus in progress"
        }

        val nowWallMs = System.currentTimeMillis()
        val chronometerBaseWallMs = if (isOvertime) {
            nowWallMs - overtimeSec * 1000L
        } else {
            nowWallMs + remainingSec * 1000L
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(currentTitle)
            .setContentText(statusLabel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (contentPendingIntent != null) {
            builder.setContentIntent(contentPendingIntent)
        }

        if (!isPaused) {
            builder
                .setWhen(chronometerBaseWallMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(!isOvertime)
        } else {
            builder
                .setShowWhen(false)
                .setUsesChronometer(false)
        }

        val progressPermille = ((elapsedSec.toDouble() / totalSeconds.toDouble()) * 1000.0)
            .toInt()
            .coerceIn(0, 1000)

        // Android 16/17 (API 36+) Live Updates via Notification.ProgressStyle
        if (Build.VERSION.SDK_INT >= 36) {
            val activeColor = if (isOvertime) Color.parseColor("#F2BE71") else Color.parseColor("#D4DAE6")
            val progressStyle = Notification.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(progressPermille)
                .setProgressSegments(
                    listOf(
                        Notification.ProgressStyle.Segment(1000).setColor(activeColor),
                    ),
                )
            val shortChip = when {
                isPaused -> "Paused"
                isOvertime -> TaskLifecycleEngine.formatTimerClock(overtimeSec, isOvertime = true)
                else -> TaskLifecycleEngine.formatTimerClock(remainingSec)
            }
            builder
                .setStyle(progressStyle)
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(shortChip)
        } else {
            builder.setProgress(1000, progressPermille, false)
        }

        // Up to 3 lock-screen actions (SPEC.md §3.2)
        val takeBreakAction = Notification.Action.Builder(
            null,
            if (isBreak) "Next Block" else "Take Break",
            broadcastActionIntent(FocusTimerActionReceiver.ACTION_TAKE_BREAK, 101),
        ).build()

        val extendAction = Notification.Action.Builder(
            null,
            "+5m",
            broadcastActionIntent(FocusTimerActionReceiver.ACTION_EXTEND_5M, 102),
        ).build()

        val thirdAction = if (isOvertime) {
            Notification.Action.Builder(
                null,
                "Keep Going",
                broadcastActionIntent(FocusTimerActionReceiver.ACTION_KEEP_GOING, 103),
            ).build()
        } else {
            Notification.Action.Builder(
                null,
                if (isPaused) "Resume" else "Pause",
                broadcastActionIntent(FocusTimerActionReceiver.ACTION_TOGGLE_PAUSE, 104),
            ).build()
        }

        builder.addAction(takeBreakAction)
        builder.addAction(extendAction)
        builder.addAction(thirdAction)

        return builder.build()
    }

    private fun broadcastActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, FocusTimerActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun scheduleOrCancelBlockEndAlarm() {
        val remainingSec = (totalSeconds - computeCurrentElapsedSec()).coerceAtLeast(0L)
        if (isPaused || remainingSec <= 0L) {
            cancelBlockEndAlarm()
            return
        }
        val alarmManager = getSystemService(AlarmManager::class.java) ?: return
        val triggerAtElapsedMs = SystemClock.elapsedRealtime() + remainingSec * 1000L
        val pending = blockEndAlarmPendingIntent()
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    pending,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    pending,
                )
            }
        }
    }

    private fun cancelBlockEndAlarm() {
        val alarmManager = getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(blockEndAlarmPendingIntent())
    }

    private fun blockEndAlarmPendingIntent(): PendingIntent =
        broadcastActionIntent(FocusTimerActionReceiver.ACTION_BLOCK_END_ALARM, 109)

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        // Channel importance MUST NOT be IMPORTANCE_MIN for Android 16/17 Live Updates
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Focus Live Timer",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Live Focus session countdown, overtime stopwatch, and quick lock-screen controls"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        @Volatile
        var isServiceRunning: Boolean = false
            private set

        const val CHANNEL_ID = "tudu_focus_live_timer"
        const val NOTIFICATION_ID = 4201
        const val CMD_UPDATE = "com.hyder.tudu.cmd.TIMER_UPDATE"
        const val CMD_STOP = "com.hyder.tudu.cmd.TIMER_STOP"
        const val CMD_ALARM_WAKE = "com.hyder.tudu.cmd.TIMER_ALARM_WAKE"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TOTAL_SEC = "extra_total_sec"
        const val EXTRA_ELAPSED_SEC = "extra_elapsed_sec"
        const val EXTRA_IS_PAUSED = "extra_is_paused"
        const val EXTRA_IS_BREAK = "extra_is_break"
        const val EXTRA_NEXT_LABEL = "extra_next_label"

        fun startOrUpdate(context: Context, snapshot: LiveTimerSnapshot) {
            val intent = Intent(context, FocusTimerForegroundService::class.java).apply {
                action = CMD_UPDATE
                putExtra(EXTRA_TITLE, snapshot.blockTitle)
                putExtra(EXTRA_TOTAL_SEC, snapshot.totalSeconds)
                putExtra(EXTRA_ELAPSED_SEC, snapshot.elapsedSeconds)
                putExtra(EXTRA_IS_PAUSED, snapshot.isPaused)
                putExtra(EXTRA_IS_BREAK, snapshot.isBreak)
                putExtra(EXTRA_NEXT_LABEL, snapshot.nextBlockLabel)
            }
            val _ignored = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            isServiceRunning = false
            val intent = Intent(context, FocusTimerForegroundService::class.java)
            val _ignored = runCatching { context.stopService(intent) }
        }
    }
}
