package com.hyder.tudu.core.designsystem

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DockGeometryAndPickersTest {

    @Test
    fun resolveIconOnlyTabSizeEnforcesStrictCircleForRestingAndComposerNav() {
        // Resting dock: 56dp height, 4dp internal padding -> 48x48dp strict 1:1 circle
        val restingSize = resolveIconOnlyTabSize(navHeight = 56.dp, internalPadding = 4.dp)
        assertEquals(48.dp, restingSize)
        assertEquals(resolveNavTabHeight(navHeight = 56.dp, internalPadding = 4.dp), restingSize)

        // Composer dock: 48dp height, 4dp internal padding -> 40x40dp strict 1:1 circle
        val composerSize = resolveIconOnlyTabSize(navHeight = 48.dp, internalPadding = 4.dp)
        assertEquals(40.dp, composerSize)
        assertEquals(resolveNavTabHeight(navHeight = 48.dp, internalPadding = 4.dp), composerSize)

        // Blur radius tokens exist on AppSpacing with expected TactileTokens defaults
        val spacing = AppSpacing()
        assertEquals(10.dp, spacing.modalBackdropBlurRadius)
        assertEquals(18.dp, spacing.dockGlassBlurRadius)
    }

    @Test
    fun liquidGlassTintAlphaDegradesCleanlyAcrossModes() {
        assertEquals(
            0.68f,
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.95f,
                isDark = true,
                hasLiveBackdropBlur = true,
                reducedTransparency = false,
                supportsGlassBlur = true,
                blurRequested = true,
            ),
        )
        assertEquals(
            0.82f,
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.95f,
                isDark = false,
                hasLiveBackdropBlur = true,
                reducedTransparency = false,
                supportsGlassBlur = true,
                blurRequested = true,
            ),
        )
        assertEquals(
            0.98f,
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.95f,
                isDark = true,
                hasLiveBackdropBlur = false,
                reducedTransparency = false,
                supportsGlassBlur = false,
                blurRequested = true,
            ),
        )
        assertTrue(
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.85f,
                isDark = true,
                hasLiveBackdropBlur = false,
                reducedTransparency = true,
                supportsGlassBlur = true,
                blurRequested = true,
            ) >= 0.96f,
        )
        // Composer & dimmed sheet shells (blurRequested = false) preserve higher explicit baseAlpha
        // while still enforcing APCA light-mode and reduced-transparency floors.
        assertEquals(
            0.90f,
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.90f,
                isDark = true,
                hasLiveBackdropBlur = false,
                reducedTransparency = false,
                supportsGlassBlur = true,
                blurRequested = false,
            ),
        )
        assertEquals(
            0.82f,
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.70f,
                isDark = false,
                hasLiveBackdropBlur = false,
                reducedTransparency = false,
                supportsGlassBlur = true,
                blurRequested = false,
            ),
        )
        assertEquals(
            0.98f,
            resolveLiquidGlassTintAlpha(
                baseAlpha = 0.90f,
                isDark = true,
                hasLiveBackdropBlur = false,
                reducedTransparency = true,
                supportsGlassBlur = true,
                blurRequested = false,
            ),
        )
    }

    @Test
    fun calendarHelpersHandleLeapYearsMonthLengthsAndWeekdays() {
        assertTrue(isLeapYear(2024))
        assertTrue(isLeapYear(2000))
        assertFalse(isLeapYear(1900))
        assertFalse(isLeapYear(2026))

        assertEquals(29, daysInMonth(2024, 2))
        assertEquals(28, daysInMonth(2026, 2))
        assertEquals(31, daysInMonth(2026, 1))
        assertEquals(30, daysInMonth(2026, 4))
        assertEquals(31, daysInMonth(2026, 12))

        // Dec 1, 2026 is Tuesday (2); Feb 1, 2024 is Thursday (4); Jan 1, 2026 is Thursday (4)
        assertEquals(2, firstDayOfWeekInMonth(2026, 12))
        assertEquals(4, firstDayOfWeekInMonth(2024, 2))
        assertEquals(4, firstDayOfWeekInMonth(2026, 1))
    }

    @Test
    fun isoDateParsingFormattingAndArithmeticRoundTripCleanly() {
        assertEquals(TuduCalendarDate(2024, 2, 29), parseIsoDate("2024-02-29"))
        assertNull(parseIsoDate("2026-02-29")) // non-leap year rejected
        assertNull(parseIsoDate("2026-13-01"))
        assertNull(parseIsoDate("not-a-date"))
        assertNull(parseIsoDate(null))

        assertEquals("2026-12-20", formatIsoDate(2026, 12, 20))
        assertEquals("2026-01-05", formatIsoDate(TuduCalendarDate(2026, 1, 5)))
        assertEquals("Dec 20, 2026", formatHumanDate("2026-12-20"))
        assertEquals("Feb 29, 2024", formatHumanDate("2024-02-29"))
        assertNull(formatHumanDate("2026-02-29"))

        assertEquals("2024-02-29", addDaysToIsoDate("2024-02-28", 1))
        assertEquals("2024-03-01", addDaysToIsoDate("2024-02-29", 1))
        assertEquals("2027-01-01", addDaysToIsoDate("2026-12-31", 1))
        assertEquals("2026-12-27", addDaysToIsoDate("2026-12-20", 7))
    }

    @Test
    fun timeHelpersConvert12hAnd24hDeterministically() {
        assertEquals(TuduClockTime(0, 0), parseTime24h("00:00"))
        assertEquals(TuduClockTime(17, 30), parseTime24h("17:30"))
        assertEquals(TuduClockTime(9, 5), parseTime24h("9:05"))
        assertNull(parseTime24h("24:00"))
        assertNull(parseTime24h("12:60"))
        assertNull(parseTime24h("bad"))
        assertNull(parseTime24h(null))

        assertEquals("00:00", formatTime24h(0, 0))
        assertEquals("17:30", formatTime24h(17, 30))

        assertEquals("12:00 AM", formatTime12h(0, 0))
        assertEquals("12:30 AM", formatTime12h("00:30"))
        assertEquals("9:00 AM", formatTime12h("09:00"))
        assertEquals("12:00 PM", formatTime12h("12:00"))
        assertEquals("5:30 PM", formatTime12h("17:30"))
        assertEquals("11:59 PM", formatTime12h("23:59"))
        assertNull(formatTime12h("25:00"))

        assertEquals(0, toHour24(12, isPm = false))
        assertEquals(1, toHour24(1, isPm = false))
        assertEquals(12, toHour24(12, isPm = true))
        assertEquals(17, toHour24(5, isPm = true))

        assertEquals(12 to false, toHour12AndPm(0))
        assertEquals(12 to true, toHour12AndPm(12))
        assertEquals(5 to true, toHour12AndPm(17))
    }
}
