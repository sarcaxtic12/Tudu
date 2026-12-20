package com.hyder.tudu.shared

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Simplified 3-tier task priority:
 * 1 = High (auto-pins to top of Tab 1)
 * 2 = Med
 * 3 = None (default; legacy wire code 4 maps cleanly to NONE)
 */
enum class TaskPriority(val value: Int, val label: String) {
    HIGH(1, "High"),
    MEDIUM(2, "Med"),
    NONE(3, "None"),
    ;

    companion object {
        fun fromWire(code: Int): TaskPriority = when (code) {
            1 -> HIGH
            2 -> MEDIUM
            3, 4 -> NONE
            else -> NONE
        }

        fun fromValue(value: Int): TaskPriority = fromWire(value)
    }
}

enum class ReminderPreset(val wireValue: String, val label: String) {
    OFF("off", "Off"),
    AT_DUE_TIME("at_due_time", "At due time"),
    MINUTES_15_BEFORE("15m_before", "15m before"),
    MINUTES_30_BEFORE("30m_before", "30m before"),
    HOUR_1_BEFORE("1h_before", "1h before"),
    DAY_1_9AM("1d_9am", "1d before · 9 AM"),
    DAYS_2_9AM("2d_9am", "2d before · 9 AM"),
    WEEK_1_BEFORE("1w_before", "1w before"),
    CUSTOM("custom", "Custom"),
    ;

    companion object {
        fun fromWire(raw: String?): ReminderPreset =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: OFF
    }
}

enum class ReminderOffsetUnit(val wireValue: String, val label: String) {
    MIN("min", "min"),
    HR("hr", "hr"),
    DAY("day", "day"),
    ;

    companion object {
        fun fromWire(raw: String?): ReminderOffsetUnit? =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) }
    }
}

/**
 * Pure computation of the reminder trigger timestamp as epoch milliseconds in UTC,
 * respecting the caller's IANA timezone and DST rules.
 * Returns `null` when [preset] is [ReminderPreset.OFF], [dueDate] is missing/invalid,
 * or a [ReminderPreset.CUSTOM] offset is incomplete.
 */
@OptIn(ExperimentalTime::class)
fun computeReminderAtUtcMillis(
    dueDate: String?,
    dueTime: String?,
    timeZoneId: String,
    preset: ReminderPreset,
    customValue: Int? = null,
    customUnit: ReminderOffsetUnit? = null,
): Long? {
    if (preset == ReminderPreset.OFF) return null
    val date = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        runCatching { LocalDate.parse(raw) }.getOrNull()
    } ?: return null

    val tz = runCatching {
        TimeZone.of(timeZoneId.trim().ifEmpty { Temporal.DEFAULT_TZ_IANA })
    }.getOrElse { TimeZone.of(Temporal.DEFAULT_TZ_IANA) }

    val parsedTime = parseLocalTimeOrNull(dueTime) ?: LocalTime(9, 0)
    val anchorInstant: Instant = LocalDateTime(date, parsedTime).toInstant(tz)

    val target: Instant = when (preset) {
        ReminderPreset.OFF -> return null
        ReminderPreset.AT_DUE_TIME -> anchorInstant
        ReminderPreset.MINUTES_15_BEFORE -> anchorInstant - 15.minutes
        ReminderPreset.MINUTES_30_BEFORE -> anchorInstant - 30.minutes
        ReminderPreset.HOUR_1_BEFORE -> anchorInstant - 1.hours
        ReminderPreset.DAY_1_9AM -> {
            LocalDateTime(date.minus(DatePeriod(days = 1)), LocalTime(9, 0)).toInstant(tz)
        }
        ReminderPreset.DAYS_2_9AM -> {
            LocalDateTime(date.minus(DatePeriod(days = 2)), LocalTime(9, 0)).toInstant(tz)
        }
        ReminderPreset.WEEK_1_BEFORE -> {
            LocalDateTime(date.minus(DatePeriod(days = 7)), parsedTime).toInstant(tz)
        }
        ReminderPreset.CUSTOM -> {
            val value = customValue?.takeIf { it > 0 } ?: return null
            val unit = customUnit ?: return null
            when (unit) {
                ReminderOffsetUnit.MIN -> anchorInstant - value.minutes
                ReminderOffsetUnit.HR -> anchorInstant - value.hours
                ReminderOffsetUnit.DAY -> {
                    LocalDateTime(date.minus(DatePeriod(days = value)), parsedTime).toInstant(tz)
                }
            }
        }
    }

    return target.toEpochMilliseconds()
}

/**
 * Pure computation of the reminder trigger timestamp as an ISO-8601 UTC string (e.g. `2026-12-14T22:00:00Z`).
 */
@OptIn(ExperimentalTime::class)
fun computeReminderAtUtc(
    dueDate: String?,
    dueTime: String?,
    timeZoneId: String,
    preset: ReminderPreset,
    customValue: Int? = null,
    customUnit: ReminderOffsetUnit? = null,
): String? = computeReminderAtUtcMillis(
    dueDate = dueDate,
    dueTime = dueTime,
    timeZoneId = timeZoneId,
    preset = preset,
    customValue = customValue,
    customUnit = customUnit,
)?.let { Instant.fromEpochMilliseconds(it).toString() }

private fun parseLocalTimeOrNull(raw: String?): LocalTime? {
    val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parts = clean.split(":")
    if (parts.size !in 2..3) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    val second = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
    if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
    return LocalTime(hour, minute, second)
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
    WEEKDAYS("WEEKDAYS", "Weekdays"),
    WEEKLY("WEEKLY", "Weekly"),
    MONTHLY("MONTHLY", "Monthly"),
    YEARLY("YEARLY", "Yearly"),
}

enum class RecurrenceEndMode(val wireValue: String, val label: String) {
    FOREVER("FOREVER", "Forever"),
    UNTIL_DATE("UNTIL_DATE", "Until date"),
}

/**
 * Compact RRULE representation stored in `tasks.recurrence_rule_id`.
 * Supports Daily, Weekdays, Weekly (with optional BYDAY day-of-week set),
 * Monthly (with month-end clamping), Yearly (with leap-day clamping),
 * optional start date (`DTSTART`), and optional end date cutoff (`UNTIL`).
 */
data class RecurrenceRule(
    val frequency: RecurrenceFrequency,
    val daysOfWeek: Set<Int> = emptySet(), // 0 = Sun .. 6 = Sat
    val startDate: String? = null, // YYYY-MM-DD
    val endDate: String? = null, // YYYY-MM-DD
    val endMode: RecurrenceEndMode = if (endDate != null) RecurrenceEndMode.UNTIL_DATE else RecurrenceEndMode.FOREVER,
) {
    val effectiveEndDate: String?
        get() = if (endMode == RecurrenceEndMode.UNTIL_DATE) endDate?.trim()?.takeIf { it.isNotEmpty() } else null

    fun toWireString(): String? {
        if (frequency == RecurrenceFrequency.NONE) return null
        val tokens = mutableListOf<String>()
        when (frequency) {
            RecurrenceFrequency.NONE -> return null
            RecurrenceFrequency.DAILY -> tokens.add("FREQ=DAILY")
            RecurrenceFrequency.WEEKDAYS -> tokens.add("FREQ=WEEKDAYS")
            RecurrenceFrequency.WEEKLY -> {
                tokens.add("FREQ=WEEKLY")
                if (daysOfWeek.isNotEmpty()) {
                    val codes = daysOfWeek.sorted().mapNotNull { DAY_TO_CODE[it] }
                    if (codes.isNotEmpty()) {
                        tokens.add("BYDAY=${codes.joinToString(",")}")
                    }
                }
            }
            RecurrenceFrequency.MONTHLY -> tokens.add("FREQ=MONTHLY")
            RecurrenceFrequency.YEARLY -> tokens.add("FREQ=YEARLY")
        }

        startDate?.trim()?.takeIf { it.isNotEmpty() }?.let { start ->
            tokens.add("DTSTART=${start.replace("-", "")}")
        }
        effectiveEndDate?.let { until ->
            tokens.add("UNTIL=${until.replace("-", "")}")
        }

        return "RRULE:${tokens.joinToString(";")}"
    }

    fun shortLabel(): String {
        val base = when (frequency) {
            RecurrenceFrequency.NONE -> return ""
            RecurrenceFrequency.DAILY -> "Daily"
            RecurrenceFrequency.WEEKDAYS -> "Weekdays"
            RecurrenceFrequency.WEEKLY -> {
                if (daysOfWeek.isEmpty()) {
                    "Weekly"
                } else {
                    "Weekly (${daysOfWeek.sorted().mapNotNull { DAY_TO_SHORT[it] }.joinToString(",")})"
                }
            }
            RecurrenceFrequency.MONTHLY -> "Monthly"
            RecurrenceFrequency.YEARLY -> "Yearly"
        }
        val until = effectiveEndDate
        return if (until != null) "$base · until $until" else base
    }

    /**
     * Computes the next logical due date after [fromIsoDate] (YYYY-MM-DD),
     * or returns `null` when the recurrence has reached [effectiveEndDate] or is [RecurrenceFrequency.NONE].
     */
    fun nextDueDateOrNull(fromIsoDate: String): String? {
        if (frequency == RecurrenceFrequency.NONE) return null
        val candidate = computeRawNextDate(fromIsoDate)
        val cutoff = effectiveEndDate
        if (cutoff != null && candidate > cutoff) return null
        return candidate
    }

    /**
     * Computes the next logical due date after [fromIsoDate] (YYYY-MM-DD) unconditionally.
     */
    fun nextDueDate(fromIsoDate: String): String = when (frequency) {
        RecurrenceFrequency.NONE -> fromIsoDate
        else -> computeRawNextDate(fromIsoDate)
    }

    private fun computeRawNextDate(fromIsoDate: String): String = when (frequency) {
        RecurrenceFrequency.NONE -> fromIsoDate
        RecurrenceFrequency.DAILY -> Temporal.addDays(fromIsoDate, 1)
        RecurrenceFrequency.WEEKDAYS -> {
            var candidate = Temporal.addDays(fromIsoDate, 1)
            for (offset in 1..7) {
                val c = Temporal.addDays(fromIsoDate, offset)
                if (Temporal.dayOfWeekIndex(c) in 1..5) {
                    candidate = c
                    break
                }
            }
            candidate
        }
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
        RecurrenceFrequency.MONTHLY -> {
            val from = LocalDate.parse(fromIsoDate)
            val anchorDay = startDate?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { LocalDate.parse(it).day }.getOrNull() }
                ?: from.day
            var nextYear = from.year
            var nextMonth = from.month.ordinal + 2 // 1-based month + 1
            if (nextMonth > 12) {
                nextMonth = 1
                nextYear += 1
            }
            val clampedDay = minOf(anchorDay, daysInCalendarMonth(nextYear, nextMonth))
            LocalDate(nextYear, nextMonth, clampedDay).toString()
        }
        RecurrenceFrequency.YEARLY -> {
            val from = LocalDate.parse(fromIsoDate)
            val anchorDate = startDate?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: from
            val nextYear = from.year + 1
            val targetMonth = anchorDate.month.ordinal + 1
            val clampedDay = minOf(anchorDate.day, daysInCalendarMonth(nextYear, targetMonth))
            LocalDate(nextYear, targetMonth, clampedDay).toString()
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

        private fun daysInCalendarMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
            else -> 30
        }

        private fun parseRruleDate(raw: String?): String? {
            val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            // Accept YYYY-MM-DD directly
            if (clean.length == 10 && clean[4] == '-' && clean[7] == '-') {
                return runCatching { LocalDate.parse(clean).toString() }.getOrNull()
            }
            // Accept RFC 5545 YYYYMMDD (and optional T...Z suffix)
            val digits = clean.substringBefore('T')
            if (digits.length == 8 && digits.all { it.isDigit() }) {
                val iso = "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}"
                return runCatching { LocalDate.parse(iso).toString() }.getOrNull()
            }
            return null
        }

        fun parse(raw: String?): RecurrenceRule? {
            val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val normalized = clean.removePrefix("RRULE:").uppercase()
            val parts = normalized.split(";").mapNotNull { token ->
                val idx = token.indexOf('=')
                if (idx <= 0) null else token.substring(0, idx) to token.substring(idx + 1)
            }.toMap()

            val freq = when (parts["FREQ"] ?: normalized) {
                "DAILY" -> RecurrenceFrequency.DAILY
                "WEEKDAYS" -> RecurrenceFrequency.WEEKDAYS
                "WEEKLY" -> RecurrenceFrequency.WEEKLY
                "MONTHLY" -> RecurrenceFrequency.MONTHLY
                "YEARLY" -> RecurrenceFrequency.YEARLY
                else -> return null
            }

            val days = parts["BYDAY"]
                ?.split(",")
                ?.mapNotNull { CODE_TO_DAY[it.trim()] }
                ?.toSet()
                .orEmpty()

            val startDate = parseRruleDate(parts["DTSTART"])
            val endDate = parseRruleDate(parts["UNTIL"])
            val endMode = if (endDate != null) RecurrenceEndMode.UNTIL_DATE else RecurrenceEndMode.FOREVER

            return RecurrenceRule(
                frequency = freq,
                daysOfWeek = days,
                startDate = startDate,
                endDate = endDate,
                endMode = endMode,
            )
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
     * Computes the next due date when completing a recurring task, or `null` if the
     * recurrence has ended (past [RecurrenceRule.effectiveEndDate]) or is `NONE`.
     * - If the task was missed/overdue (`currentDueLocalDate < todayLogicalDate`),
     *   schedules the next occurrence relative to [todayLogicalDate] so it catches up cleanly.
     * - Respects `MONTHLY`/`YEARLY` month-end clamping and `UNTIL_DATE` cutoff.
     */
    fun computeNextRecurrenceDate(
        rule: RecurrenceRule,
        currentDueLocalDate: String?,
        todayLogicalDate: String,
    ): String? {
        if (rule.frequency == RecurrenceFrequency.NONE) return null
        val anchor = when {
            currentDueLocalDate == null -> todayLogicalDate
            currentDueLocalDate < todayLogicalDate -> todayLogicalDate
            else -> currentDueLocalDate
        }
        val effectiveAnchor = if (rule.startDate != null && anchor < rule.startDate) {
            rule.startDate
        } else {
            anchor
        }
        return rule.nextDueDateOrNull(effectiveAnchor)
    }

    /**
     * Alias retained for existing callers; delegates to [computeNextRecurrenceDate].
     */
    fun computeNextRecurrenceDueDate(
        rule: RecurrenceRule,
        currentDueLocalDate: String?,
        todayLogicalDate: String,
    ): String? = computeNextRecurrenceDate(
        rule = rule,
        currentDueLocalDate = currentDueLocalDate,
        todayLogicalDate = todayLogicalDate,
    )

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
