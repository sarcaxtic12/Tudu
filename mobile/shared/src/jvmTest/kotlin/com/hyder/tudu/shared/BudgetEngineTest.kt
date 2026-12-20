package com.hyder.tudu.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BudgetEngineTest {

    @Test
    fun computesExactIntegerCentRolloverOffDayDeductionAndExcludedPile() {
        // December 2026 has 23 Mon-Fri active days. Budget = $230.05 (23005 cents):
        // First 5 active days get 1001 cents, remaining 18 get 1000 cents -> sum == 23005 exactly.
        val txs = listOf(
            BudgetTransactionInput(id = "1", logicalDate = "2026-12-01", homeAmountMinor = 601L, category = "COFFEE", merchantName = "Tim Hortons"),
            BudgetTransactionInput(id = "2", logicalDate = "2026-12-02", homeAmountMinor = 1801L, category = "DINING", merchantName = "Bistro"),
            BudgetTransactionInput(id = "3", logicalDate = "2026-12-05", homeAmountMinor = 1500L, category = "GROCERIES", merchantName = "Loblaws"), // Sat off-day
            BudgetTransactionInput(id = "4", logicalDate = "2026-12-06", homeAmountMinor = 20000L, isExcludedLarge = true, category = "SHOPPING", merchantName = "Amazon"),
            BudgetTransactionInput(id = "5", logicalDate = "2026-12-07", homeAmountMinor = 1000L, entryType = "REFUND_CREDIT", category = "SHOPPING", merchantName = "Amazon"),
        )

        val res = BudgetEngine.computeMonthlyRollover(
            config = MonthlyBudgetConfig(
                monthKey = "2026-12",
                initialAssignedMinor = 23_005L,
                currentAssignedMinor = 23_005L,
                activeDaysMask = Temporal.ACTIVE_DAYS_MON_FRI,
            ),
            transactions = txs,
        )

        assertEquals(23, res.totalActiveDays)
        assertEquals(23_005L, res.daily.sumOf { it.baseAllowanceMinor })
        assertEquals(3_902L, res.operatingSpendMinor) // 601 + 1801 + 1500
        assertEquals(1_500L, res.offDaySpendMinor)
        assertEquals(20_000L, res.excludedSpendMinor)
        assertEquals(1_000L, res.refundCreditMinor)
        assertEquals(23_005L - 3_902L, res.remainingPoolMinor)
        assertFalse(res.isOverrun)

        val dec1 = res.daily.first { it.date == "2026-12-01" }
        val dec2 = res.daily.first { it.date == "2026-12-02" }
        val dec5 = res.daily.first { it.date == "2026-12-05" }
        assertEquals(1001L, dec1.baseAllowanceMinor)
        assertEquals(400L, dec1.endOfDayRolloverMinor)
        assertEquals(1401L, dec2.effectiveAllowanceMinor)
        assertEquals(-400L, dec2.endOfDayRolloverMinor)
        assertFalse(dec5.isActiveDay)
        assertEquals(1500L, dec5.offDaySpendMinor)

        val today = BudgetEngine.computeTodaySafeToSpend(res, "2026-12-02")
        assertEquals(400L, today.rolledInFromPriorDayMinor)
        assertEquals(-400L, today.safeToSpendMinor)
    }

    @Test
    fun detectsMonthlyOverrunAndComputesAdjustmentVsLockMathAndSplitStats() {
        val txs = listOf(
            BudgetTransactionInput(
                id = "t1",
                logicalDate = "2026-12-10",
                homeAmountMinor = 12_500L,
                category = "UNCATEGORIZED",
                merchantName = "Costco",
                splits = listOf(
                    BudgetCategorySplitInput("GROCERIES", 8_000L),
                    BudgetCategorySplitInput("SHOPPING", 4_500L),
                ),
            ),
        )
        val config = MonthlyBudgetConfig(
            monthKey = "2026-12",
            initialAssignedMinor = 10_000L,
            currentAssignedMinor = 10_000L,
            activeDaysMask = Temporal.ACTIVE_DAYS_ALL,
            budgetLocked = true,
        )

        val rollover = BudgetEngine.computeMonthlyRollover(config, txs)
        assertTrue(rollover.isOverrun)
        assertEquals(2_500L, rollover.overrunMinor)
        assertEquals(12_500L, rollover.recommendedBudgetMinor)
        assertTrue(rollover.budgetLocked)
        assertTrue(BudgetEngine.recommendedBudgetToRestoreNormalSplits(rollover, "2026-12-10") > 12_500L)
        assertEquals(0L, BudgetEngine.computeTodaySafeToSpend(rollover, "2026-12-11").safeToSpendMinor)

        assertTrue(BudgetEngine.shouldAutoExcludeLargePurchase(15_000L, 100_000L, 15_000L))
        assertTrue(BudgetEngine.shouldAutoExcludeLargePurchase(4_100L, 10_000L, 15_000L))
        assertFalse(BudgetEngine.shouldAutoExcludeLargePurchase(3_900L, 10_000L, 15_000L))

        val stats = BudgetEngine.computeMonthlyStats(
            monthKey = "2026-12",
            budget = config,
            monthTransactions = txs,
            sixMonthBudgets = mapOf("2026-12" to 10_000L),
            sixMonthTransactions = txs,
            includeExcluded = false,
        )
        assertEquals(2, stats.categoryBreakdown.size)
        assertEquals("GROCERIES", stats.categoryBreakdown[0].category)
        assertEquals(8_000L, stats.categoryBreakdown[0].totalMinor)
        assertEquals(6400, stats.categoryBreakdown[0].basisPoints)
        assertEquals("SHOPPING", stats.categoryBreakdown[1].category)
        assertEquals(4_500L, stats.categoryBreakdown[1].totalMinor)
        assertEquals(6, stats.sixMonthComparison.size)
    }

    @Test
    fun enforcesRolloverCeilingOverspendResetVirtualRoundUpAndMultiCurrencyFormatting() {
        // 1. Multi-currency integer formatting
        assertEquals("$1,234.56", MoneyFormatter.format(123_456L, CurrencyCode.CAD))
        assertEquals("$45.00 USD", MoneyFormatter.format(4_500L, CurrencyCode.USD, includeCode = true))
        assertEquals("-€12.50", MoneyFormatter.format(-1_250L, CurrencyCode.EUR))
        assertEquals("+£9.99", MoneyFormatter.format(999L, CurrencyCode.GBP, showPlusSign = true))

        // 2. Virtual spare-change round-up: (100 - (abs(a) % 100)) % 100
        assertEquals(
            25L + 0L + 99L + 1L,
            BudgetEngine.computeVirtualRoundUpMinor(listOf(475L, 500L, 1L, 199L)),
        )
        assertEquals(0L, BudgetEngine.computeVirtualRoundUpMinor(listOf(0L, 100L, 2500L)))

        // 3. Rollover ceiling caps positive carry-over into next active day while preserving today's safe-to-spend
        val ceilingRollover = BudgetEngine.computeMonthlyRollover(
            config = MonthlyBudgetConfig(
                monthKey = "2026-12",
                initialAssignedMinor = 23_000L, // $10.00 / active day across 23 Mon-Fri days
                currentAssignedMinor = 23_000L,
                activeDaysMask = Temporal.ACTIVE_DAYS_MON_FRI,
                rolloverCeilingMinor = 500L,
            ),
            transactions = listOf(
                BudgetTransactionInput(id = "r1", logicalDate = "2026-12-01", homeAmountMinor = 200L), // $8 unspent -> capped to $5
            ),
        )
        val dec1 = ceilingRollover.daily.first { it.date == "2026-12-01" }
        val dec2 = ceilingRollover.daily.first { it.date == "2026-12-02" }
        assertEquals(500L, dec1.endOfDayRolloverMinor)
        assertEquals(1_500L, dec2.effectiveAllowanceMinor)
        assertEquals(800L, BudgetEngine.computeTodaySafeToSpend(ceilingRollover, "2026-12-01").safeToSpendMinor)
        assertEquals(500L, BudgetEngine.computeTodaySafeToSpend(ceilingRollover, "2026-12-02").rolledInFromPriorDayMinor)

        // 4. OverspendHandling.RESET_AT_CUTOFF resets daily deficit at cutoff instead of deducting from tomorrow
        val resetRollover = BudgetEngine.computeMonthlyRollover(
            config = MonthlyBudgetConfig(
                monthKey = "2026-12",
                initialAssignedMinor = 23_000L,
                currentAssignedMinor = 23_000L,
                activeDaysMask = Temporal.ACTIVE_DAYS_MON_FRI,
                overspendHandling = OverspendHandling.RESET_AT_CUTOFF,
            ),
            transactions = listOf(
                BudgetTransactionInput(id = "o1", logicalDate = "2026-12-01", homeAmountMinor = 1_600L), // -$6 deficit
            ),
        )
        val resetDec1 = resetRollover.daily.first { it.date == "2026-12-01" }
        val resetDec2 = resetRollover.daily.first { it.date == "2026-12-02" }
        assertEquals(0L, resetDec1.endOfDayRolloverMinor)
        assertEquals(1_000L, resetDec2.effectiveAllowanceMinor)
        assertEquals(-600L, BudgetEngine.computeTodaySafeToSpend(resetRollover, "2026-12-01").safeToSpendMinor)
        assertEquals(0L, BudgetEngine.computeTodaySafeToSpend(resetRollover, "2026-12-02").rolledInFromPriorDayMinor)

        // 5. Stats result carries exact virtualRoundUpMinor
        val stats = BudgetEngine.computeMonthlyStats(
            monthKey = "2026-12",
            budget = MonthlyBudgetConfig(
                monthKey = "2026-12",
                initialAssignedMinor = 23_000L,
                currentAssignedMinor = 23_000L,
            ),
            monthTransactions = listOf(
                BudgetTransactionInput(id = "u1", logicalDate = "2026-12-01", homeAmountMinor = 475L),
                BudgetTransactionInput(id = "u2", logicalDate = "2026-12-02", homeAmountMinor = 1230L),
            ),
            sixMonthBudgets = emptyMap(),
            sixMonthTransactions = emptyList(),
            includeExcluded = false,
        )
        assertEquals(95L, stats.virtualRoundUpMinor) // 25c + 70c
    }
}
