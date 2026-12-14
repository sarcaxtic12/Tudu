package com.hyder.tudu.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class TuduDomainContractsTest {
    @Test
    fun formatsCadIntegerMinorUnitsWithoutFloatingPointDrift() {
        val coffee = MoneyCad(450)
        val lunch = MoneyCad(1495)
        val total = coffee + lunch

        assertEquals(1945L, total.amountMinor)
        assertEquals("$19.45 CAD", total.formatDisplay(includeCurrencyCode = true))
        assertEquals("-$4.50", MoneyCad(-450).formatDisplay())
    }

    @Test
    fun resolvesLogicalDateBeforeAndAfterDefaultFourAmCutoff() {
        // 01:15 AM on Dec 14 belongs to logical day Dec 13.
        assertEquals(
            "2026-12-13",
            LogicalDateCalculator.resolveLogicalDate(2026, 12, 14, localHour = 1),
        )
        // 04:00 AM on Dec 14 starts logical day Dec 14.
        assertEquals(
            "2026-12-14",
            LogicalDateCalculator.resolveLogicalDate(2026, 12, 14, localHour = 4),
        )
        // 02:00 AM on March 1 of a leap year rolls back to Feb 29.
        assertEquals(
            "2028-02-29",
            LogicalDateCalculator.resolveLogicalDate(2028, 3, 1, localHour = 2),
        )
    }
}
