package com.hyder.tudu.shared

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.abs

/**
 * Exact ISO 4217 integer minor-unit money value (CAD cents by default).
 * Zero floating-point arithmetic is permitted in Tudu financial math.
 */
data class MoneyCad(
    val amountMinor: Long,
    val currencyCode: String = "CAD",
) {
    operator fun plus(other: MoneyCad): MoneyCad {
        require(currencyCode == other.currencyCode) {
            "Currency mismatch: $currencyCode vs ${other.currencyCode}"
        }
        return copy(amountMinor = amountMinor + other.amountMinor)
    }

    operator fun minus(other: MoneyCad): MoneyCad {
        require(currencyCode == other.currencyCode) {
            "Currency mismatch: $currencyCode vs ${other.currencyCode}"
        }
        return copy(amountMinor = amountMinor - other.amountMinor)
    }

    fun formatDisplay(includeCurrencyCode: Boolean = false): String {
        val sign = if (amountMinor < 0) "-" else ""
        val absMinor = abs(amountMinor)
        val dollars = absMinor / 100
        val cents = (absMinor % 100).toString().padStart(2, '0')
        val suffix = if (includeCurrencyCode) " $currencyCode" else ""
        return "$sign\$$dollars.$cents$suffix"
    }
}

/**
 * Computes the logical calendar date given a local (year, month, day, hour)
 * and the user's logical day cutoff hour (default 04:00 local time).
 */
object LogicalDateCalculator {
    const val DEFAULT_CUTOFF_HOUR = 4

    fun resolveLogicalDate(
        year: Int,
        month: Int,
        day: Int,
        localHour: Int,
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR,
    ): String {
        require(localHour in 0..23) { "localHour must be in 0..23" }
        require(cutoffHour in 0..12) { "cutoffHour must be in 0..12" }

        var y = year
        var m = month
        var d = day

        if (localHour < cutoffHour) {
            d -= 1
            if (d < 1) {
                m -= 1
                if (m < 1) {
                    m = 12
                    y -= 1
                }
                d = daysInMonth(y, m)
            }
        }

        val ys = y.toString().padStart(4, '0')
        val ms = m.toString().padStart(2, '0')
        val ds = d.toString().padStart(2, '0')
        return "$ys-$ms-$ds"
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
        else -> throw IllegalArgumentException("Invalid month: $month")
    }
}

// --- Platform Bridge Interfaces (implemented in androidMain; stubbed in iosMain) ---

enum class HapticCue {
    CONFIRM,
    REJECT,
    SEGMENT_TICK,
    GESTURE_THRESHOLD,
    TOGGLE_ON,
    TOGGLE_OFF,
    LONG_PRESS,
}

interface AppHaptics {
    fun perform(cue: HapticCue)
}

enum class LiveTimerAction {
    TAKE_BREAK,
    EXTEND_5M,
    KEEP_GOING,
    TOGGLE_PAUSE,
}

data class LiveTimerSnapshot(
    val blockTitle: String,
    val totalSeconds: Long,
    val elapsedSeconds: Long,
    val remainingSeconds: Long,
    val isOvertime: Boolean,
    val overtimeSeconds: Long = 0L,
    val isPaused: Boolean = false,
    val isBreak: Boolean = false,
    val nextBlockLabel: String? = null,
)

interface LiveTimerBridge {
    fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean)

    fun startOrUpdate(snapshot: LiveTimerSnapshot) {
        startOrUpdate(
            blockTitle = snapshot.blockTitle,
            remainingSeconds = if (snapshot.isOvertime) snapshot.overtimeSeconds else snapshot.remainingSeconds,
            isOvertime = snapshot.isOvertime,
        )
    }

    fun stop()

    val actions: Flow<LiveTimerAction>
        get() = emptyFlow()
}

sealed class TaskReminderAction {
    data class MarkDone(val taskId: String) : TaskReminderAction()
    data class Snooze15m(val taskId: String) : TaskReminderAction()
}

interface TaskReminderBridge {
    fun scheduleReminder(
        taskId: String,
        title: String,
        triggerAtUtcMs: Long,
        isHighPriority: Boolean,
    )

    fun cancelReminder(taskId: String)

    fun canScheduleExactAlarms(): Boolean = true

    val actions: Flow<TaskReminderAction>
        get() = emptyFlow()
}

data class OsPermissionsStatus(
    val notificationsGranted: Boolean = true,
    val exactAlarmsGranted: Boolean = true,
    val batteryOptimizationIgnored: Boolean = false,
    val promotedLiveUpdatesAllowed: Boolean = true,
    val notificationListenerEnabled: Boolean = false,
)

interface PlatformPermissionsBridge {
    fun getStatus(): OsPermissionsStatus
    fun requestOrOpenNotifications()
    fun openExactAlarmSettings()
    fun openBatteryOptimizationSettings()
    fun openNotificationAccessSettings()
    fun openAppInfoSettings() {}
}

enum class LateStartDefaultAction(val wireValue: String, val label: String) {
    ASK("ASK", "Always Ask"),
    SHIFT_WINDOW("SHIFT_WINDOW", "Push End Time"),
    TRIM_BREAKS("TRIM_BREAKS", "Cut Breaks"),
    SCALE_BLOCKS("SCALE_BLOCKS", "Trim Tasks"),
    ;

    companion object {
        fun fromWire(raw: String?): LateStartDefaultAction =
            entries.firstOrNull { it.wireValue == raw } ?: ASK
    }
}

data class UserPreferencesSnapshot(
    val themePolarityWire: String = "DARK", // SYSTEM | LIGHT | DARK
    val highContrast: Boolean = false,
    val reducedMotionOverride: Boolean? = null,
    val reducedTransparency: Boolean = false,
    val logicalDayCutoffHour: Int = Temporal.DEFAULT_CUTOFF_HOUR,
    val lateStartSilentThresholdMinutes: Int = 5,
    val lateStartDefaultAction: LateStartDefaultAction = LateStartDefaultAction.ASK,
    val defaultBreakMinutes: Int = 10,
    val workWindowStartMinute: Int = 9 * 60,
    val workWindowEndMinute: Int = 17 * 60 + 30,
    val taskOrderIds: List<String> = emptyList(),
    val defaultActiveDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    val defaultBudgetModeWire: String = "MONTHLY", // WEEKLY | MONTHLY
    val largePurchaseThresholdMinor: Long = 15_000L,
    val ignoreKeywords: List<String> = emptyList(),
    val paymentInstrumentsJson: String = "[]",
    val lockedBudgetMonths: Set<String> = emptySet(),
    val bankedSavingsYtdMinor: Long = 0L,
    val settledMonths: Set<String> = emptySet(),
    val redactedNotificationCount: Int = 0,
)

interface AppPreferencesStore {
    fun load(): UserPreferencesSnapshot
    fun save(snapshot: UserPreferencesSnapshot)
}

interface SyncTrigger {
    fun requestImmediateSync()
    suspend fun runSyncNow(): Result<String>
}

data class RawCapturedNotification(
    val sourcePackage: String,
    val channelId: String?,
    val title: String,
    val body: String,
    val postedAtUtcMs: Long,
)

interface TransactionIngestSource {
    fun isCaptureEnabled(): Boolean
    fun getRedactedCount(): Int = 0
    fun resetRedactedCount() {}
    fun triggerFlush() {}
    fun requestListenerRebind() {}
}

interface CsvFilePickerBridge {
    suspend fun pickCsvText(): Result<String>?
}

interface SecureTokenStore {
    fun getApiToken(): String?
    fun setApiToken(token: String)
    fun clearApiToken()
}
