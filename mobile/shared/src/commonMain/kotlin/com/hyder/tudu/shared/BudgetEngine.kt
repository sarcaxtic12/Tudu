package com.hyder.tudu.shared

import kotlin.math.abs

/**
 * Pure integer-cent budget rollover & spend stats engine.
 * Exact parity with SPEC.md §4.1, §4.4 and server/src/domain/budgetEngine.ts.
 * Zero floating-point arithmetic is permitted for currency values.
 */
enum class OverspendHandling(val wireValue: String, val label: String) {
    DEDUCT_NEXT_DAY("deduct_next_day", "Deduct next day"),
    RESET_AT_CUTOFF("reset_at_cutoff", "Reset at cutoff"),
    ;

    companion object {
        fun fromWire(raw: String?): OverspendHandling =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) }
                ?: DEDUCT_NEXT_DAY
    }
}

enum class CurrencyCode(val code: String, val symbol: String, val label: String) {
    CAD("CAD", "$", "CAD ($)"),
    USD("USD", "$", "USD ($)"),
    EUR("EUR", "€", "EUR (€)"),
    GBP("GBP", "£", "GBP (£)"),
    ;

    companion object {
        fun fromWire(raw: String?): CurrencyCode =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: CAD
    }
}

/**
 * Pure integer minor-unit currency formatter (zero floating-point arithmetic).
 */
object MoneyFormatter {
    fun format(
        minor: Long,
        currency: CurrencyCode = CurrencyCode.CAD,
        includeCode: Boolean = false,
        showPlusSign: Boolean = false,
        useThousandsGrouping: Boolean = true,
    ): String {
        val sign = when {
            minor < 0L -> "-"
            showPlusSign && minor > 0L -> "+"
            else -> ""
        }
        val absMinor = abs(minor)
        val majorRaw = (absMinor / 100L).toString()
        val major = if (useThousandsGrouping && majorRaw.length > 3) {
            buildString(majorRaw.length + majorRaw.length / 3) {
                for (i in majorRaw.indices) {
                    if (i > 0 && (majorRaw.length - i) % 3 == 0) append(',')
                    append(majorRaw[i])
                }
            }
        } else {
            majorRaw
        }
        val cents = (absMinor % 100L).toString().padStart(2, '0')
        val suffix = if (includeCode) " ${currency.code}" else ""
        return "$sign${currency.symbol}$major.$cents$suffix"
    }
}

data class BudgetCategorySplitInput(
    val categoryId: String,
    val amountMinor: Long,
)

data class BudgetTransactionInput(
    val id: String,
    val logicalDate: String, // YYYY-MM-DD
    val homeAmountMinor: Long, // positive integer minor units
    val entryType: String = "PURCHASE", // PURCHASE | REFUND_CREDIT | ...
    val isExcludedLarge: Boolean = false,
    val status: String = "APPROVED",
    val category: String = "UNCATEGORIZED",
    val merchantName: String = "Unknown",
    val splits: List<BudgetCategorySplitInput> = emptyList(),
)

data class MonthlyBudgetConfig(
    val monthKey: String, // YYYY-MM
    val initialAssignedMinor: Long,
    val currentAssignedMinor: Long,
    val activeDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    val budgetLocked: Boolean = false,
    val largePurchaseThresholdMinor: Long = 15_000L,
    val rolloverEnabled: Boolean = true,
    val rolloverCeilingMinor: Long? = null,
    val overspendHandling: OverspendHandling = OverspendHandling.DEDUCT_NEXT_DAY,
)

data class DailyBudgetRow(
    val date: String,
    val isActiveDay: Boolean,
    val baseAllowanceMinor: Long,
    val effectiveAllowanceMinor: Long,
    val operatingSpendMinor: Long,
    val offDaySpendMinor: Long,
    val excludedSpendMinor: Long,
    val endOfDayRolloverMinor: Long,
    val cumulativeOperatingSpendMinor: Long,
    val cumulativeIdealSpendMinor: Long,
)

data class MonthlyRolloverResult(
    val monthKey: String,
    val activeDaysMask: Int,
    val totalActiveDays: Int,
    val initialBudgetMinor: Long,
    val currentBudgetMinor: Long,
    val operatingSpendMinor: Long,
    val offDaySpendMinor: Long,
    val excludedSpendMinor: Long,
    val refundCreditMinor: Long,
    val remainingPoolMinor: Long,
    val netRolloverMinor: Long,
    val isOverrun: Boolean,
    val overrunMinor: Long,
    val recommendedBudgetMinor: Long,
    val budgetLocked: Boolean,
    val daily: List<DailyBudgetRow>,
)

data class CategoryBreakdownItem(
    val category: String,
    val totalMinor: Long,
    val txCount: Int,
    val basisPoints: Int, // 0..10000 integer share (10000 = 100.00%)
)

data class MerchantLeaderboardItem(
    val merchant: String,
    val totalMinor: Long,
    val visitCount: Int,
)

data class SixMonthColumnItem(
    val monthKey: String,
    val budgetMinor: Long,
    val operatingSpendMinor: Long,
    val excludedSpendMinor: Long,
    val displayedSpendMinor: Long,
)

data class SpendStatsHero(
    val initialBudgetMinor: Long,
    val currentBudgetMinor: Long,
    val operatingSpendMinor: Long,
    val excludedSpendMinor: Long,
    val displayedSpendMinor: Long,
    val refundCreditMinor: Long,
    val netRolloverMinor: Long,
    val remainingPoolMinor: Long,
    val isOverrun: Boolean,
    val overrunMinor: Long,
    val recommendedBudgetMinor: Long,
    val budgetLocked: Boolean,
)

data class SpendStatsResult(
    val monthKey: String,
    val includeExcluded: Boolean,
    val hero: SpendStatsHero,
    val dailyPace: List<DailyBudgetRow>,
    val categoryBreakdown: List<CategoryBreakdownItem>,
    val topMerchants: List<MerchantLeaderboardItem>,
    val sixMonthComparison: List<SixMonthColumnItem>,
    val virtualRoundUpMinor: Long = 0L,
)

data class TodaySafeToSpend(
    val date: String,
    val isActiveDay: Boolean,
    val safeToSpendMinor: Long,
    val rolledInFromPriorDayMinor: Long,
    val spentTodayMinor: Long,
    val remainingMonthlyPoolMinor: Long,
    val isMonthOverrun: Boolean,
)

object BudgetEngine {
    private val ignoredStatuses = setOf(
        "DISMISSED",
        "MERGED_SECONDARY",
        "PREAUTH_RELEASE",
        "PROVISIONAL_HOLD",
        "TRANSIT_TAP_HOLD",
    )

    /**
     * Virtual spare-change round-up to the nearest whole currency unit in exact integer minor units:
     * `(100L - (abs(a) % 100L)) % 100L` per transaction (exact parity with server `budgetEngine.ts`).
     */
    fun computeVirtualRoundUpMinor(amountsMinor: List<Long>): Long =
        amountsMinor.sumOf { amount ->
            (100L - (abs(amount) % 100L)) % 100L
        }

    /**
     * Auto-flags transactions >= thresholdMinor OR > 40% of monthly budget.
     */
    fun shouldAutoExcludeLargePurchase(
        amountMinor: Long,
        monthlyBudgetMinor: Long,
        thresholdMinor: Long = 15_000L,
    ): Boolean {
        val amt = abs(amountMinor)
        if (amt >= thresholdMinor) return true
        if (monthlyBudgetMinor > 0L && amt * 100L > monthlyBudgetMinor * 40L) return true
        return false
    }

    /**
     * Exact integer-cent daily budget rollover for a single month:
     * - Remainder cents distributed +1 cent to earliest active days so sum(baseAllowance) == currentAssignedMinor.
     * - Unspent daily allowance rolls forward to next active day (respecting [MonthlyBudgetConfig.rolloverEnabled]
     *   and optional [MonthlyBudgetConfig.rolloverCeilingMinor]).
     * - Daily overspend either deducts from next active day ([OverspendHandling.DEDUCT_NEXT_DAY])
     *   or resets to 0 at logical cutoff ([OverspendHandling.RESET_AT_CUTOFF]).
     * - Off-day spend deducts from overall monthly pool without distorting active-day base allocation.
     * - Excluded large purchases & REFUND_CREDITs stay outside operating daily burn.
     */
    fun computeMonthlyRollover(
        config: MonthlyBudgetConfig,
        transactions: List<BudgetTransactionInput>,
    ): MonthlyRolloverResult {
        val dates = Temporal.daysInMonth(config.monthKey)
        val mask = if (config.activeDaysMask == 0) Temporal.ACTIVE_DAYS_MON_FRI else config.activeDaysMask
        val totalActiveDays = dates.count { Temporal.isDayActive(it, mask) }

        val initialBudgetMinor = config.initialAssignedMinor
        val currentBudgetMinor = config.currentAssignedMinor

        val basePerActiveDay = if (totalActiveDays > 0) currentBudgetMinor / totalActiveDays else 0L
        val remainderCents = if (totalActiveDays > 0) currentBudgetMinor - basePerActiveDay * totalActiveDays else 0L

        val operatingByDate = HashMap<String, Long>()
        val excludedByDate = HashMap<String, Long>()
        var refundCreditMinor = 0L

        for (tx in transactions) {
            if (tx.status in ignoredStatuses) continue
            if (!tx.logicalDate.startsWith(config.monthKey)) continue
            val amt = tx.homeAmountMinor
            if (tx.entryType == "REFUND_CREDIT") {
                refundCreditMinor += amt
                continue
            }
            if (tx.isExcludedLarge) {
                excludedByDate[tx.logicalDate] = (excludedByDate[tx.logicalDate] ?: 0L) + amt
            } else {
                operatingByDate[tx.logicalDate] = (operatingByDate[tx.logicalDate] ?: 0L) + amt
            }
        }

        val daily = ArrayList<DailyBudgetRow>(dates.size)
        var runningRolloverMinor = 0L
        var activeDayIdx = 0
        var totalOperatingSpendMinor = 0L
        var totalOffDaySpendMinor = 0L
        var totalExcludedSpendMinor = 0L
        var cumulativeIdealMinor = 0L
        val ceilingMinor = config.rolloverCeilingMinor?.coerceAtLeast(0L)

        for (date in dates) {
            val active = Temporal.isDayActive(date, mask)
            val daySpend = operatingByDate[date] ?: 0L
            val dayExcluded = excludedByDate[date] ?: 0L
            totalExcludedSpendMinor += dayExcluded

            if (active) {
                val baseAllowance = basePerActiveDay + if (activeDayIdx < remainderCents) 1L else 0L
                activeDayIdx += 1
                cumulativeIdealMinor += baseAllowance

                val effectiveAllowance = baseAllowance + runningRolloverMinor
                val rawEndOfDay = effectiveAllowance - daySpend
                runningRolloverMinor = when {
                    rawEndOfDay > 0L -> {
                        if (!config.rolloverEnabled) {
                            0L
                        } else if (ceilingMinor != null) {
                            minOf(rawEndOfDay, ceilingMinor)
                        } else {
                            rawEndOfDay
                        }
                    }
                    rawEndOfDay < 0L -> {
                        when (config.overspendHandling) {
                            OverspendHandling.DEDUCT_NEXT_DAY -> rawEndOfDay
                            OverspendHandling.RESET_AT_CUTOFF -> 0L
                        }
                    }
                    else -> 0L
                }
                totalOperatingSpendMinor += daySpend

                daily.add(
                    DailyBudgetRow(
                        date = date,
                        isActiveDay = true,
                        baseAllowanceMinor = baseAllowance,
                        effectiveAllowanceMinor = effectiveAllowance,
                        operatingSpendMinor = daySpend,
                        offDaySpendMinor = 0L,
                        excludedSpendMinor = dayExcluded,
                        endOfDayRolloverMinor = runningRolloverMinor,
                        cumulativeOperatingSpendMinor = totalOperatingSpendMinor + totalOffDaySpendMinor,
                        cumulativeIdealSpendMinor = cumulativeIdealMinor,
                    ),
                )
            } else {
                totalOffDaySpendMinor += daySpend
                daily.add(
                    DailyBudgetRow(
                        date = date,
                        isActiveDay = false,
                        baseAllowanceMinor = 0L,
                        effectiveAllowanceMinor = 0L,
                        operatingSpendMinor = 0L,
                        offDaySpendMinor = daySpend,
                        excludedSpendMinor = dayExcluded,
                        endOfDayRolloverMinor = runningRolloverMinor,
                        cumulativeOperatingSpendMinor = totalOperatingSpendMinor + totalOffDaySpendMinor,
                        cumulativeIdealSpendMinor = cumulativeIdealMinor,
                    ),
                )
            }
        }

        val totalCombinedOperating = totalOperatingSpendMinor + totalOffDaySpendMinor
        val remainingPoolMinor = currentBudgetMinor - totalCombinedOperating
        val isOverrun = remainingPoolMinor < 0L
        val overrunMinor = if (isOverrun) abs(remainingPoolMinor) else 0L
        val recommendedBudgetMinor = if (isOverrun) currentBudgetMinor + overrunMinor else currentBudgetMinor

        return MonthlyRolloverResult(
            monthKey = config.monthKey,
            activeDaysMask = mask,
            totalActiveDays = totalActiveDays,
            initialBudgetMinor = initialBudgetMinor,
            currentBudgetMinor = currentBudgetMinor,
            operatingSpendMinor = totalCombinedOperating,
            offDaySpendMinor = totalOffDaySpendMinor,
            excludedSpendMinor = totalExcludedSpendMinor,
            refundCreditMinor = refundCreditMinor,
            remainingPoolMinor = remainingPoolMinor,
            netRolloverMinor = runningRolloverMinor,
            isOverrun = isOverrun,
            overrunMinor = overrunMinor,
            recommendedBudgetMinor = recommendedBudgetMinor,
            budgetLocked = config.budgetLocked,
            daily = daily,
        )
    }

    /**
     * Recommended monthly budget to restore normal daily splits for all remaining active days
     * after an overrun (exact integer cents).
     */
    fun recommendedBudgetToRestoreNormalSplits(
        rollover: MonthlyRolloverResult,
        asOfLogicalDate: String,
    ): Long {
        if (!rollover.isOverrun || rollover.totalActiveDays <= 0) return rollover.currentBudgetMinor
        val remainingActiveDays = rollover.daily.count { it.isActiveDay && it.date > asOfLogicalDate }
        val normalDailyBase = rollover.initialBudgetMinor / rollover.totalActiveDays
        val neededForRemaining = normalDailyBase * remainingActiveDays
        return rollover.operatingSpendMinor + neededForRemaining
    }

    fun computeTodaySafeToSpend(
        rollover: MonthlyRolloverResult,
        todayLogicalDate: String,
    ): TodaySafeToSpend {
        val idx = rollover.daily.indexOfFirst { it.date == todayLogicalDate }
        if (idx < 0) {
            return TodaySafeToSpend(
                date = todayLogicalDate,
                isActiveDay = false,
                safeToSpendMinor = 0L,
                rolledInFromPriorDayMinor = 0L,
                spentTodayMinor = 0L,
                remainingMonthlyPoolMinor = rollover.remainingPoolMinor,
                isMonthOverrun = rollover.isOverrun,
            )
        }
        val row = rollover.daily[idx]
        val rolledIn = if (idx > 0) rollover.daily[idx - 1].endOfDayRolloverMinor else 0L
        val spentToday = if (row.isActiveDay) row.operatingSpendMinor else row.offDaySpendMinor
        val safeToSpend = if (rollover.budgetLocked && rollover.isOverrun) {
            0L
        } else if (row.isActiveDay) {
            row.effectiveAllowanceMinor - row.operatingSpendMinor
        } else {
            0L
        }
        return TodaySafeToSpend(
            date = todayLogicalDate,
            isActiveDay = row.isActiveDay,
            safeToSpendMinor = safeToSpend,
            rolledInFromPriorDayMinor = rolledIn,
            spentTodayMinor = spentToday,
            remainingMonthlyPoolMinor = rollover.remainingPoolMinor,
            isMonthOverrun = rollover.isOverrun,
        )
    }

    fun computeMonthlyStats(
        monthKey: String,
        budget: MonthlyBudgetConfig,
        monthTransactions: List<BudgetTransactionInput>,
        sixMonthBudgets: Map<String, Long>,
        sixMonthTransactions: List<BudgetTransactionInput>,
        includeExcluded: Boolean,
    ): SpendStatsResult {
        val rollover = computeMonthlyRollover(budget, monthTransactions)

        val catTotals = HashMap<String, Pair<Long, Int>>()
        val merchTotals = HashMap<String, Pair<Long, Int>>()
        val roundUpAmounts = ArrayList<Long>()
        var totalForBreakdown = 0L

        for (tx in monthTransactions) {
            if (tx.status in ignoredStatuses) continue
            if (tx.entryType == "REFUND_CREDIT") continue
            if (tx.isExcludedLarge && !includeExcluded) continue

            val amt = tx.homeAmountMinor
            totalForBreakdown += amt
            roundUpAmounts.add(amt)

            if (tx.splits.isNotEmpty()) {
                for (split in tx.splits) {
                    val cat = split.categoryId.ifBlank { "UNCATEGORIZED" }
                    val prev = catTotals[cat] ?: (0L to 0)
                    catTotals[cat] = (prev.first + split.amountMinor) to (prev.second + 1)
                }
            } else {
                val cat = tx.category.ifBlank { "UNCATEGORIZED" }
                val prev = catTotals[cat] ?: (0L to 0)
                catTotals[cat] = (prev.first + amt) to (prev.second + 1)
            }

            val merch = tx.merchantName.ifBlank { "Unknown" }
            val prevM = merchTotals[merch] ?: (0L to 0)
            merchTotals[merch] = (prevM.first + amt) to (prevM.second + 1)
        }

        val categoryBreakdown = catTotals.entries
            .map { (category, pair) ->
                val bps = if (totalForBreakdown > 0L) {
                    ((pair.first * 10_000L + totalForBreakdown / 2L) / totalForBreakdown).toInt()
                } else {
                    0
                }
                CategoryBreakdownItem(
                    category = category,
                    totalMinor = pair.first,
                    txCount = pair.second,
                    basisPoints = bps,
                )
            }
            .sortedWith(compareByDescending<CategoryBreakdownItem> { it.totalMinor }.thenBy { it.category })

        val topMerchants = merchTotals.entries
            .map { (merchant, pair) ->
                MerchantLeaderboardItem(
                    merchant = merchant,
                    totalMinor = pair.first,
                    visitCount = pair.second,
                )
            }
            .sortedWith(compareByDescending<MerchantLeaderboardItem> { it.totalMinor }.thenBy { it.merchant })
            .take(5)

        val months = Temporal.previousMonths(monthKey, 6)
        val sixMonthComparison = months.map { mk ->
            var operatingSpend = 0L
            var excludedSpend = 0L
            for (tx in sixMonthTransactions) {
                if (tx.status in ignoredStatuses) continue
                if (tx.entryType == "REFUND_CREDIT") continue
                if (!tx.logicalDate.startsWith(mk)) continue
                if (tx.isExcludedLarge) excludedSpend += tx.homeAmountMinor
                else operatingSpend += tx.homeAmountMinor
            }
            val displayed = if (includeExcluded) operatingSpend + excludedSpend else operatingSpend
            SixMonthColumnItem(
                monthKey = mk,
                budgetMinor = sixMonthBudgets[mk] ?: 0L,
                operatingSpendMinor = operatingSpend,
                excludedSpendMinor = excludedSpend,
                displayedSpendMinor = displayed,
            )
        }

        val displayedSpendMinor = if (includeExcluded) {
            rollover.operatingSpendMinor + rollover.excludedSpendMinor
        } else {
            rollover.operatingSpendMinor
        }

        return SpendStatsResult(
            monthKey = monthKey,
            includeExcluded = includeExcluded,
            hero = SpendStatsHero(
                initialBudgetMinor = rollover.initialBudgetMinor,
                currentBudgetMinor = rollover.currentBudgetMinor,
                operatingSpendMinor = rollover.operatingSpendMinor,
                excludedSpendMinor = rollover.excludedSpendMinor,
                displayedSpendMinor = displayedSpendMinor,
                refundCreditMinor = rollover.refundCreditMinor,
                netRolloverMinor = rollover.netRolloverMinor,
                remainingPoolMinor = rollover.remainingPoolMinor,
                isOverrun = rollover.isOverrun,
                overrunMinor = rollover.overrunMinor,
                recommendedBudgetMinor = rollover.recommendedBudgetMinor,
                budgetLocked = rollover.budgetLocked,
            ),
            dailyPace = rollover.daily,
            categoryBreakdown = categoryBreakdown,
            topMerchants = topMerchants,
            sixMonthComparison = sixMonthComparison,
            virtualRoundUpMinor = computeVirtualRoundUpMinor(roundUpAmounts),
        )
    }
}
