package com.hyder.tudu.shared

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Tri-partite temporal contract matching server/src/domain/temporal.ts.
 * Bitmask convention for active_days_mask:
 *   bit 0 = Sunday (1)
 *   bit 1 = Monday (2)
 *   bit 2 = Tuesday (4)
 *   bit 3 = Wednesday (8)
 *   bit 4 = Thursday (16)
 *   bit 5 = Friday (32)
 *   bit 6 = Saturday (64)
 */
object Temporal {
    const val DEFAULT_TZ_IANA = "America/Toronto"
    const val DEFAULT_CUTOFF_HOUR = 4
    const val ACTIVE_DAYS_MON_FRI = 0b0111110 // 62
    const val ACTIVE_DAYS_ALL = 0b1111111 // 127

    private val monthKeyRegex = Regex("^(\\d{4})-(\\d{2})$")
    private val shortDays = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val shortMonths = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    @OptIn(ExperimentalTime::class)
    fun localMinuteOfDay(
        epochMs: Long,
        tzIana: String = DEFAULT_TZ_IANA,
    ): Int {
        val tz = resolveTimeZone(tzIana)
        val local = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(tz)
        return local.hour * 60 + local.minute
    }

    fun formatShortDate(isoDate: String): String = runCatching {
        val d = LocalDate.parse(isoDate)
        val dow = shortDays[dayOfWeekIndex(isoDate)]
        val month = shortMonths[d.month.ordinal]
        "$dow, $month ${d.day}"
    }.getOrDefault(isoDate)

    @OptIn(ExperimentalTime::class)
    fun computeLogicalDate(
        epochMs: Long,
        tzIana: String = DEFAULT_TZ_IANA,
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR,
    ): String {
        require(cutoffHour in 0..12) { "cutoffHour must be in 0..12, got $cutoffHour" }
        val tz = resolveTimeZone(tzIana)
        val local = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(tz)
        val date = if (local.hour < cutoffHour) {
            local.date.minus(DatePeriod(days = 1))
        } else {
            local.date
        }
        return date.toString()
    }

    fun addDays(isoDate: String, deltaDays: Int): String {
        val parsed = LocalDate.parse(isoDate)
        return parsed.plus(DatePeriod(days = deltaDays)).toString()
    }

    fun daysInMonth(monthKey: String): List<String> {
        val match = monthKeyRegex.matchEntire(monthKey)
            ?: throw IllegalArgumentException("Invalid month key: $monthKey")
        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        require(month in 1..12) { "Invalid month number in key: $monthKey" }
        val start = LocalDate(year, month, 1)
        val nextMonthStart = start.plus(DatePeriod(months = 1))
        val out = mutableListOf<String>()
        var cursor = start
        while (cursor < nextMonthStart) {
            out.add(cursor.toString())
            cursor = cursor.plus(DatePeriod(days = 1))
        }
        return out
    }

    /**
     * Returns 0 = Sunday .. 6 = Saturday (exact parity with JS Date.getUTCDay()).
     */
    fun dayOfWeekIndex(isoDate: String): Int = when (LocalDate.parse(isoDate).dayOfWeek) {
        DayOfWeek.SUNDAY -> 0
        DayOfWeek.MONDAY -> 1
        DayOfWeek.TUESDAY -> 2
        DayOfWeek.WEDNESDAY -> 3
        DayOfWeek.THURSDAY -> 4
        DayOfWeek.FRIDAY -> 5
        DayOfWeek.SATURDAY -> 6
    }

    fun isDayActive(isoDate: String, activeDaysMask: Int): Boolean {
        val bit = 1 shl dayOfWeekIndex(isoDate)
        return (activeDaysMask and bit) != 0
    }

    fun previousMonths(monthKey: String, count: Int): List<String> {
        val match = monthKeyRegex.matchEntire(monthKey)
            ?: throw IllegalArgumentException("Invalid month key: $monthKey")
        var year = match.groupValues[1].toInt()
        var month = match.groupValues[2].toInt()
        val out = ArrayDeque<String>(count)
        repeat(count) {
            out.addFirst("${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}")
            month -= 1
            if (month == 0) {
                month = 12
                year -= 1
            }
        }
        return out.toList()
    }

    private fun resolveTimeZone(tzIana: String): TimeZone {
        val candidate = tzIana.trim().ifEmpty { DEFAULT_TZ_IANA }
        return try {
            TimeZone.of(candidate)
        } catch (_: Exception) {
            TimeZone.of(DEFAULT_TZ_IANA)
        }
    }
}
