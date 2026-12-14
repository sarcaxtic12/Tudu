package com.hyder.tudu.shared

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

interface LiveTimerBridge {
    fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean)
    fun stop()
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
}

interface SecureTokenStore {
    fun getApiToken(): String?
    fun setApiToken(token: String)
    fun clearApiToken()
}
