package com.hyder.tudu.shared

import kotlinx.serialization.Serializable

/**
 * Priority levels matching SPEC.md §2.1:
 * 1 = High/Urgent (auto-pins to top of Tab 1)
 * 2 = Medium
 * 3 = Normal
 * 4 = Low
 */
enum class TaskPriority(val value: Int, val label: String) {
    HIGH(1, "High"),
    MEDIUM(2, "Medium"),
    NORMAL(3, "Normal"),
    LOW(4, "Low"),
    ;

    companion object {
        fun fromValue(value: Int): TaskPriority =
            entries.firstOrNull { it.value == value } ?: NORMAL
    }
}

@Serializable
data class TaskSubtask(
    val id: String,
    val title: String,
    val completed: Boolean = false,
)

enum class RecurrenceFrequency(val wireValue: String, val label: String) {
    NONE("NONE", "None"),
    DAILY("DAILY", "Daily"),
    WEEKLY("WEEKLY", "Weekly"),
}

/**
 * Compact RRULE representation stored in `tasks.recurrence_rule_id` without requiring
 * schema migrations. Supports Daily and Weekly (with optional BYDAY day-of-week set).
 */
data class RecurrenceRule(
    val frequency: RecurrenceFrequency,
    val daysOfWeek: Set<Int> = emptySet(), // 0 = Sun .. 6 = Sat
) {
    fun toWireString(): String? = when (frequency) {
        RecurrenceFrequency.NONE -> null
        RecurrenceFrequency.DAILY -> "RRULE:FREQ=DAILY"
        RecurrenceFrequency.WEEKLY -> {
            if (daysOfWeek.isEmpty()) {
                "RRULE:FREQ=WEEKLY"
            } else {
                val codes = daysOfWeek.sorted().mapNotNull { DAY_TO_CODE[it] }
                if (codes.isEmpty()) "RRULE:FREQ=WEEKLY"
                else "RRULE:FREQ=WEEKLY;BYDAY=${codes.joinToString(",")}"
            }
        }
    }

    fun shortLabel(): String = when (frequency) {
        RecurrenceFrequency.NONE -> ""
        RecurrenceFrequency.DAILY -> "Daily"
        RecurrenceFrequency.WEEKLY -> {
            if (daysOfWeek.isEmpty()) "Weekly"
            else "Weekly (${daysOfWeek.sorted().mapNotNull { DAY_TO_SHORT[it] }.joinToString(",")})"
        }
    }

    /**
     * Computes the next logical due date after [fromIsoDate] (YYYY-MM-DD).
     */
    fun nextDueDate(fromIsoDate: String): String = when (frequency) {
        RecurrenceFrequency.NONE -> fromIsoDate
        RecurrenceFrequency.DAILY -> Temporal.addDays(fromIsoDate, 1)
        RecurrenceFrequency.WEEKLY -> {
            if (daysOfWeek.isEmpty()) {
                Temporal.addDays(fromIsoDate, 7)
            } else {
                var candidate = Temporal.addDays(fromIsoDate, 1)
                for (offset in 1..7) {
                    val c = Temporal.addDays(fromIsoDate, offset)
                    if (Temporal.dayOfWeekIndex(c) in daysOfWeek) {
                        candidate = c
                        break
                    }
                }
                candidate
            }
        }
    }

    companion object {
        private val DAY_TO_CODE = mapOf(
            0 to "SU",
            1 to "MO",
            2 to "TU",
            3 to "WE",
            4 to "TH",
            5 to "FR",
            6 to "SA",
        )
        private val CODE_TO_DAY = DAY_TO_CODE.entries.associate { (k, v) -> v to k }
        private val DAY_TO_SHORT = mapOf(
            0 to "Sun",
            1 to "Mon",
            2 to "Tue",
            3 to "Wed",
            4 to "Thu",
            5 to "Fri",
            6 to "Sat",
        )

        fun parse(raw: String?): RecurrenceRule? {
            val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val normalized = clean.removePrefix("RRULE:").uppercase()
            val parts = normalized.split(";").mapNotNull { token ->
                val idx = token.indexOf('=')
                if (idx <= 0) null else token.substring(0, idx) to token.substring(idx + 1)
            }.toMap()

            val freq = when (parts["FREQ"] ?: normalized) {
                "DAILY" -> RecurrenceFrequency.DAILY
                "WEEKLY" -> RecurrenceFrequency.WEEKLY
                else -> return null
            }

            val days = parts["BYDAY"]
                ?.split(",")
                ?.mapNotNull { CODE_TO_DAY[it.trim()] }
                ?.toSet()
                .orEmpty()

            return RecurrenceRule(frequency = freq, daysOfWeek = days)
        }
    }
}

/**
 * Pure domain helpers for Task lifecycle invariants (SPEC.md §2.1):
 * - Logical-day midnight auto-archive (default 04:00 local cutoff).
 * - Recurring task overdue rollover without losing recurrence linkage.
 * - Formatting durations cleanly with tabular-ready strings.
 */
object TaskLifecycleEngine {
    const val STATUS_OPEN = "open"
    const val STATUS_COMPLETED = "completed"
    const val STATUS_ARCHIVED = "archived"

    /**
     * Returns true when a completed task belongs to a previous logical day
     * and must auto-archive into the collapsed Archive pill.
     */
    fun shouldAutoArchive(
        status: String,
        completedLogicalDate: String?,
        todayLogicalDate: String,
    ): Boolean = status == STATUS_COMPLETED &&
        completedLogicalDate != null &&
        completedLogicalDate < todayLogicalDate

    /**
     * Returns true when an open task is overdue relative to [todayLogicalDate].
     * Missed recurring tasks remain open and roll over into today's view marked Overdue.
     */
    fun isOverdue(
        status: String,
        dueLocalDate: String?,
        todayLogicalDate: String,
    ): Boolean = status == STATUS_OPEN &&
        dueLocalDate != null &&
        dueLocalDate < todayLogicalDate

    /**
     * Returns true when a completed task should stay visible & crossed out in Today
     * until the logical day cutoff (default 04:00 local).
     */
    fun isCompletedToday(
        status: String,
        completedLogicalDate: String?,
        todayLogicalDate: String,
    ): Boolean = status == STATUS_COMPLETED &&
        completedLogicalDate == todayLogicalDate

    /**
     * Computes the next due date when completing a recurring task.
     * If the task was missed/overdue (dueLocalDate < todayLogicalDate),
     * schedules the next occurrence relative to [todayLogicalDate] so it catches up cleanly.
     */
    fun computeNextRecurrenceDueDate(
        rule: RecurrenceRule,
        currentDueLocalDate: String?,
        todayLogicalDate: String,
    ): String {
        val anchor = when {
            currentDueLocalDate == null -> todayLogicalDate
            currentDueLocalDate < todayLogicalDate -> todayLogicalDate
            else -> currentDueLocalDate
        }
        return rule.nextDueDate(anchor)
    }

    /**
     * Formats seconds into compact duration label (e.g. "15m", "1h 30m", "45s").
     */
    fun formatDurationCompact(seconds: Long): String {
        val clamped = seconds.coerceAtLeast(0L)
        if (clamped < 60L) return "${clamped}s"
        val totalMinutes = ((clamped + 30L) / 60L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "${mins}m"
        }
    }

    /**
     * Formats a countdown or overtime duration as MM:SS (or +MM:SS in overtime).
     */
    fun formatTimerClock(seconds: Long, isOvertime: Boolean = false): String {
        val clamped = seconds.coerceAtLeast(0L)
        val hours = clamped / 3600L
        val mins = (clamped % 3600L) / 60L
        val secs = clamped % 60L
        val prefix = if (isOvertime) "+" else ""
        return if (hours > 0L) {
            "$prefix${hours}:${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        } else {
            "$prefix${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        }
    }

    /**
     * Formats minute-of-day (0..1439, wrapping gracefully above 1440) as 24h HH:MM.
     */
    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val normalized = ((minuteOfDay % 1440) + 1440) % 1440
        val h = normalized / 60
        val m = normalized % 60
        return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"
    }
}
