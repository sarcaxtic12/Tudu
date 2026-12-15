package com.hyder.tudu.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.hyder.tudu.app.AndroidPreferencesStore
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.local.AndroidDatabaseFactory
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.shared.TaskReminderAction
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.sync.TuduWorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.TimeZone

object TaskReminderActionBus {
    private val _actions = MutableSharedFlow<TaskReminderAction>(extraBufferCapacity = 16)
    val actions: Flow<TaskReminderAction> = _actions.asSharedFlow()

    fun emit(action: TaskReminderAction) {
        _actions.tryEmit(action)
    }
}

/**
 * Receives scheduled exact/fallback task reminder alarms and quick notification actions
 * (`Mark Done`, `Snooze 15m`), posting persistent high-priority OS notifications for Tab 1 tasks.
 */
class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return
        val notifId = taskId.hashCode()
        val nm = context.getSystemService(NotificationManager::class.java)

        when (intent.action) {
            ACTION_MARK_DONE -> {
                nm.cancel(notifId)
                // Persist directly to Room + sync_outbox via goAsync() so action succeeds even if UI is closed
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val appCtx = context.applicationContext
                        val db = AndroidDatabaseFactory.getInstance(appCtx)
                        val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
                        val store = RoomSyncLocalStore(db, defaultClientId = clientId)
                        val repo = TaskRepository(db, store, reminderBridge = AndroidTaskReminderBridge(appCtx))
                        val cutoff = AndroidPreferencesStore(appCtx).load().logicalDayCutoffHour
                        repo.toggleCompleted(
                            taskId = taskId,
                            nowUtc = System.currentTimeMillis(),
                            tzIana = TimeZone.getDefault().id,
                            cutoffHour = cutoff,
                            forceComplete = true,
                        )
                        TuduWorkScheduler.requestImmediateSync(appCtx)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_SNOOZE_15M -> {
                nm.cancel(notifId)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val appCtx = context.applicationContext
                        val db = AndroidDatabaseFactory.getInstance(appCtx)
                        val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
                        val store = RoomSyncLocalStore(db, defaultClientId = clientId)
                        val repo = TaskRepository(db, store, reminderBridge = AndroidTaskReminderBridge(appCtx))
                        repo.snoozeReminder(taskId, snoozeMinutes = 15, nowUtc = System.currentTimeMillis())
                        TuduWorkScheduler.requestImmediateSync(appCtx)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_FIRE_REMINDER -> {
                val title = intent.getStringExtra(EXTRA_TASK_TITLE) ?: "Task Reminder"
                val isHighPriority = intent.getBooleanExtra(EXTRA_IS_HIGH_PRIORITY, false)
                ensureChannel(nm)

                val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                val openAppIntent = launchIntent?.let {
                    PendingIntent.getActivity(
                        context,
                        notifId,
                        it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                }

                val doneActionIntent = PendingIntent.getBroadcast(
                    context,
                    notifId * 31 + 1,
                    Intent(context, TaskReminderReceiver::class.java).apply {
                        action = ACTION_MARK_DONE
                        putExtra(EXTRA_TASK_ID, taskId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val snoozeActionIntent = PendingIntent.getBroadcast(
                    context,
                    notifId * 31 + 2,
                    Intent(context, TaskReminderReceiver::class.java).apply {
                        action = ACTION_SNOOZE_15M
                        putExtra(EXTRA_TASK_ID, taskId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val builder = Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(if (isHighPriority) "Pinned Priority Reminder" else "Task Reminder")
                    .setContentText(title)
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setOngoing(isHighPriority)
                    .setAutoCancel(!isHighPriority)
                    .addAction(Notification.Action.Builder(null, "Mark Done", doneActionIntent).build())
                    .addAction(Notification.Action.Builder(null, "Snooze 15m", snoozeActionIntent).build())

                if (openAppIntent != null) {
                    builder.setContentIntent(openAppIntent)
                }

                nm.notify(notifId, builder.build())
            }
        }
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "High-Priority Task Reminders",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Persistent OS reminders for due and high-priority Tudu tasks"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "tudu_task_reminders"
        const val ACTION_FIRE_REMINDER = "com.hyder.tudu.action.FIRE_TASK_REMINDER"
        const val ACTION_MARK_DONE = "com.hyder.tudu.action.REMINDER_MARK_DONE"
        const val ACTION_SNOOZE_15M = "com.hyder.tudu.action.REMINDER_SNOOZE_15M"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_IS_HIGH_PRIORITY = "extra_is_high_priority"
    }
}

class AndroidTaskReminderBridge(
    private val context: Context,
) : TaskReminderBridge {

    private val appContext = context.applicationContext

    override val actions: Flow<TaskReminderAction> = TaskReminderActionBus.actions

    override fun canScheduleExactAlarms(): Boolean {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    }

    override fun scheduleReminder(
        taskId: String,
        title: String,
        triggerAtUtcMs: Long,
        isHighPriority: Boolean,
    ) {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pending = buildReminderPendingIntent(taskId, title, isHighPriority)
        val safeTrigger = triggerAtUtcMs.coerceAtLeast(System.currentTimeMillis() + 5_000L)
        runCatching {
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pending)
            }
        }
    }

    override fun cancelReminder(taskId: String) {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        val pending = buildReminderPendingIntent(taskId, "", false)
        alarmManager?.cancel(pending)
        val nm = appContext.getSystemService(NotificationManager::class.java)
        nm?.cancel(taskId.hashCode())
    }

    private fun buildReminderPendingIntent(
        taskId: String,
        title: String,
        isHighPriority: Boolean,
    ): PendingIntent {
        val intent = Intent(appContext, TaskReminderReceiver::class.java).apply {
            action = TaskReminderReceiver.ACTION_FIRE_REMINDER
            putExtra(TaskReminderReceiver.EXTRA_TASK_ID, taskId)
            putExtra(TaskReminderReceiver.EXTRA_TASK_TITLE, title)
            putExtra(TaskReminderReceiver.EXTRA_IS_HIGH_PRIORITY, isHighPriority)
        }
        return PendingIntent.getBroadcast(
            appContext,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
