import { ACTIVE_DAYS_MON_FRI, daysInMonth, isDayActive, previousMonths } from './temporal.js';

/**
 * Pure Integer-Cent CAD Budget Rollover & Spend Stats Engine.
 * Matches SPEC.md §4.1 & §4.4. ZERO floating-point money math. ZERO Express imports.
 */

export interface BudgetCategorySplitInput {
  readonly categoryId: string;
  readonly amountMinor: number;
}

export interface BudgetTransactionInput {
  readonly id: string;
  readonly logicalDate: string; // YYYY-MM-DD
  readonly homeAmountMinor: number; // positive integer CAD cents
  readonly entryType: string; // PURCHASE | REFUND_CREDIT | ...
  readonly isExcludedLarge: boolean;
  readonly status: string;
  readonly category: string;
  readonly merchantName: string;
  readonly splits?: readonly BudgetCategorySplitInput[] | undefined;
}

export type OverspendHandling = 'deduct_next_day' | 'reset_at_cutoff';

export interface MonthlyBudgetConfig {
  readonly monthKey: string; // YYYY-MM
  readonly initialAssignedMinor: number;
  readonly currentAssignedMinor: number;
  readonly activeDaysMask: number; // bitmask (bit 0 = Sun ... bit 6 = Sat)
  readonly budgetLocked?: boolean | undefined;
  readonly largePurchaseThresholdMinor?: number | undefined;
  readonly rolloverEnabled?: boolean | undefined;
  readonly rolloverCeilingMinor?: number | null | undefined;
  readonly overspendHandling?: OverspendHandling | undefined;
}

export interface DailyBudgetRow {
  readonly date: string;
  readonly isActiveDay: boolean;
  readonly baseAllowanceMinor: number;
  readonly effectiveAllowanceMinor: number; // base + incoming rollover (0 on off-days)
  readonly operatingSpendMinor: number;
  readonly offDaySpendMinor: number;
  readonly excludedSpendMinor: number;
  readonly endOfDayRolloverMinor: number;
  readonly cumulativeOperatingSpendMinor: number;
  readonly cumulativeIdealSpendMinor: number;
}

export interface MonthlyRolloverResult {
  readonly monthKey: string;
  readonly activeDaysMask: number;
  readonly totalActiveDays: number;
  readonly initialBudgetMinor: number;
  readonly currentBudgetMinor: number;
  readonly operatingSpendMinor: number;
  readonly offDaySpendMinor: number;
  readonly excludedSpendMinor: number;
  readonly refundCreditMinor: number;
  readonly remainingPoolMinor: number;
  readonly netRolloverMinor: number;
  readonly isOverrun: boolean;
  readonly overrunMinor: number;
  readonly recommendedBudgetMinor: number;
  readonly budgetLocked: boolean;
  readonly daily: DailyBudgetRow[];
}

export interface CategoryBreakdownItem {
  readonly category: string;
  readonly totalMinor: number;
  readonly txCount: number;
  readonly basisPoints: number; // 0..10000 integer share (10000 = 100.00%)
}

export interface MerchantLeaderboardItem {
  readonly merchant: string;
  readonly totalMinor: number;
  readonly visitCount: number;
}

export interface SixMonthColumnItem {
  readonly monthKey: string;
  readonly budgetMinor: number;
  readonly operatingSpendMinor: number;
  readonly excludedSpendMinor: number;
  readonly displayedSpendMinor: number;
}

export interface SpendStatsResult {
  readonly monthKey: string;
  readonly includeExcluded: boolean;
  readonly hero: {
    readonly initialBudgetMinor: number;
    readonly currentBudgetMinor: number;
    readonly operatingSpendMinor: number;
    readonly excludedSpendMinor: number;
    readonly displayedSpendMinor: number;
    readonly refundCreditMinor: number;
    readonly netRolloverMinor: number;
    readonly remainingPoolMinor: number;
    readonly isOverrun: boolean;
    readonly overrunMinor: number;
    readonly recommendedBudgetMinor: number;
    readonly budgetLocked: boolean;
  };
  readonly dailyPace: DailyBudgetRow[];
  readonly categoryBreakdown: CategoryBreakdownItem[];
  readonly topMerchants: MerchantLeaderboardItem[];
  readonly sixMonthComparison: SixMonthColumnItem[];
  readonly virtual_round_up_minor: number;
}

/**
 * Computes total virtual spare-change round-up to the nearest whole dollar ($1.00 = 100 minor units)
 * using strictly integer minor-unit math: (100 - (Math.abs(a) % 100)) % 100.
 */
export function computeVirtualRoundUpMinor(amountsMinor: readonly number[]): number {
  let total = 0;
  for (const a of amountsMinor) {
    const abs = Math.abs(Math.trunc(a));
    total += (100 - (abs % 100)) % 100;
  }
  return total;
}

const IGNORED_STATUSES = new Set<string>([
  'DISMISSED',
  'MERGED_SECONDARY',
  'PREAUTH_RELEASE',
  'PROVISIONAL_HOLD',
  'TRANSIT_TAP_HOLD',
]);

/**
 * Determines whether a transaction should be auto-flagged as an Excluded Large Purchase
 * (>= thresholdMinor OR > 40% of monthly budget).
 */
export function shouldAutoExcludeLargePurchase(
  amountMinor: number,
  monthlyBudgetMinor: number,
  thresholdMinor = 15000,
): boolean {
  const amt = Math.abs(Math.trunc(amountMinor));
  if (amt >= Math.trunc(thresholdMinor)) return true;
  if (monthlyBudgetMinor > 0 && amt * 100 > Math.trunc(monthlyBudgetMinor) * 40) {
    return true;
  }
  return false;
}

/**
 * Computes exact integer-cent daily budget rollover for a single month:
 * - Active days receive exact integer splits of currentAssignedMinor (remainder cents
 *   distributed +1 cent to the earliest active days so sum(baseAllowance) === currentAssignedMinor).
 * - Unspent daily allowance rolls forward to the next active day.
 * - Daily overspend deducts directly from the next active day.
 * - Off-day spend deducts from the overall monthly pool without distorting active-day base allocation.
 * - Excluded large purchases & REFUND_CREDITs stay outside operating daily burn.
 */
export function computeMonthlyRollover(
  config: MonthlyBudgetConfig,
  transactions: readonly BudgetTransactionInput[],
): MonthlyRolloverResult {
  const dates = daysInMonth(config.monthKey);
  const mask = config.activeDaysMask || ACTIVE_DAYS_MON_FRI;
  const activeDates = dates.filter((d) => isDayActive(d, mask));
  const totalActiveDays = activeDates.length;

  const initialBudgetMinor = Math.trunc(config.initialAssignedMinor);
  const currentBudgetMinor = Math.trunc(config.currentAssignedMinor);
  const rolloverEnabled = config.rolloverEnabled ?? true;
  const rolloverCeilingMinor =
    config.rolloverCeilingMinor !== undefined && config.rolloverCeilingMinor !== null
      ? Math.max(0, Math.trunc(config.rolloverCeilingMinor))
      : null;
  const overspendHandling: OverspendHandling = config.overspendHandling ?? 'deduct_next_day';

  const basePerActiveDay = totalActiveDays > 0 ? Math.trunc(currentBudgetMinor / totalActiveDays) : 0;
  const remainderCents = totalActiveDays > 0 ? currentBudgetMinor - basePerActiveDay * totalActiveDays : 0;

  // Group transactions by logical date
  const operatingByDate = new Map<string, number>();
  const excludedByDate = new Map<string, number>();
  let refundCreditMinor = 0;

  for (const tx of transactions) {
    if (IGNORED_STATUSES.has(tx.status)) continue;
    if (!tx.logicalDate.startsWith(config.monthKey)) continue;
    const amt = Math.trunc(tx.homeAmountMinor);
    if (tx.entryType === 'REFUND_CREDIT') {
      refundCreditMinor += amt;
      continue;
    }
    if (tx.isExcludedLarge) {
      excludedByDate.set(tx.logicalDate, (excludedByDate.get(tx.logicalDate) ?? 0) + amt);
    } else {
      operatingByDate.set(tx.logicalDate, (operatingByDate.get(tx.logicalDate) ?? 0) + amt);
    }
  }

  const daily: DailyBudgetRow[] = [];
  let runningRolloverMinor = 0;
  let activeDayIdx = 0;
  let totalOperatingSpendMinor = 0;
  let totalOffDaySpendMinor = 0;
  let totalExcludedSpendMinor = 0;
  let cumulativeIdealMinor = 0;

  for (const date of dates) {
    const active = isDayActive(date, mask);
    const daySpend = operatingByDate.get(date) ?? 0;
    const dayExcluded = excludedByDate.get(date) ?? 0;
    totalExcludedSpendMinor += dayExcluded;

    if (active) {
      const baseAllowance = basePerActiveDay + (activeDayIdx < remainderCents ? 1 : 0);
      activeDayIdx += 1;
      cumulativeIdealMinor += baseAllowance;

      const effectiveAllowance = baseAllowance + runningRolloverMinor;
      let nextRollover = effectiveAllowance - daySpend;
      if (nextRollover > 0) {
        if (!rolloverEnabled) {
          nextRollover = 0;
        } else if (rolloverCeilingMinor !== null) {
          nextRollover = Math.min(nextRollover, rolloverCeilingMinor);
        }
      } else if (nextRollover < 0 && overspendHandling === 'reset_at_cutoff') {
        nextRollover = 0;
      }
      runningRolloverMinor = nextRollover;
      totalOperatingSpendMinor += daySpend;

      daily.push({
        date,
        isActiveDay: true,
        baseAllowanceMinor: baseAllowance,
        effectiveAllowanceMinor: effectiveAllowance,
        operatingSpendMinor: daySpend,
        offDaySpendMinor: 0,
        excludedSpendMinor: dayExcluded,
        endOfDayRolloverMinor: runningRolloverMinor,
        cumulativeOperatingSpendMinor: totalOperatingSpendMinor + totalOffDaySpendMinor,
        cumulativeIdealSpendMinor: cumulativeIdealMinor,
      });
    } else {
      // Off-day spend deducts from overall monthly pool without distorting active-day base allocation
      totalOffDaySpendMinor += daySpend;
      daily.push({
        date,
        isActiveDay: false,
        baseAllowanceMinor: 0,
        effectiveAllowanceMinor: 0,
        operatingSpendMinor: 0,
        offDaySpendMinor: daySpend,
        excludedSpendMinor: dayExcluded,
        endOfDayRolloverMinor: runningRolloverMinor,
        cumulativeOperatingSpendMinor: totalOperatingSpendMinor + totalOffDaySpendMinor,
        cumulativeIdealSpendMinor: cumulativeIdealMinor,
      });
    }
  }

  const totalCombinedOperating = totalOperatingSpendMinor + totalOffDaySpendMinor;
  const remainingPoolMinor = currentBudgetMinor - totalCombinedOperating;
  const isOverrun = remainingPoolMinor < 0;
  const overrunMinor = isOverrun ? Math.abs(remainingPoolMinor) : 0;
  const recommendedBudgetMinor = isOverrun
    ? currentBudgetMinor + overrunMinor
    : currentBudgetMinor;

  return {
    monthKey: config.monthKey,
    activeDaysMask: mask,
    totalActiveDays,
    initialBudgetMinor,
    currentBudgetMinor,
    operatingSpendMinor: totalCombinedOperating,
    offDaySpendMinor: totalOffDaySpendMinor,
    excludedSpendMinor: totalExcludedSpendMinor,
    refundCreditMinor,
    remainingPoolMinor,
    netRolloverMinor: runningRolloverMinor,
    isOverrun,
    overrunMinor,
    recommendedBudgetMinor,
    budgetLocked: Boolean(config.budgetLocked),
    daily,
  };
}

export function computeMonthlyStats(params: {
  monthKey: string;
  budget: MonthlyBudgetConfig;
  monthTransactions: readonly BudgetTransactionInput[];
  sixMonthBudgets: ReadonlyMap<string, number>;
  sixMonthTransactions: readonly BudgetTransactionInput[];
  includeExcluded: boolean;
}): SpendStatsResult {
  const rollover = computeMonthlyRollover(params.budget, params.monthTransactions);

  const catTotals = new Map<string, { totalMinor: number; txCount: number }>();
  const merchTotals = new Map<string, { totalMinor: number; visitCount: number }>();
  const roundUpAmounts: number[] = [];
  let totalForBreakdown = 0;

  for (const tx of params.monthTransactions) {
    if (IGNORED_STATUSES.has(tx.status)) continue;
    if (tx.entryType === 'REFUND_CREDIT') continue;
    if (tx.isExcludedLarge && !params.includeExcluded) continue;

    const amt = Math.trunc(tx.homeAmountMinor);
    roundUpAmounts.push(amt);
    totalForBreakdown += amt;

    if (tx.splits && tx.splits.length > 0) {
      for (const split of tx.splits) {
        const splitCat = split.categoryId || 'UNCATEGORIZED';
        const splitAmt = Math.trunc(split.amountMinor);
        const prevCat = catTotals.get(splitCat) ?? { totalMinor: 0, txCount: 0 };
        catTotals.set(splitCat, {
          totalMinor: prevCat.totalMinor + splitAmt,
          txCount: prevCat.txCount + 1,
        });
      }
    } else {
      const cat = tx.category || 'UNCATEGORIZED';
      const prevCat = catTotals.get(cat) ?? { totalMinor: 0, txCount: 0 };
      catTotals.set(cat, { totalMinor: prevCat.totalMinor + amt, txCount: prevCat.txCount + 1 });
    }

    const merch = tx.merchantName || 'Unknown';
    const prevMerch = merchTotals.get(merch) ?? { totalMinor: 0, visitCount: 0 };
    merchTotals.set(merch, {
      totalMinor: prevMerch.totalMinor + amt,
      visitCount: prevMerch.visitCount + 1,
    });
  }

  const categoryBreakdown: CategoryBreakdownItem[] = Array.from(catTotals.entries())
    .map(([category, v]) => ({
      category,
      totalMinor: v.totalMinor,
      txCount: v.txCount,
      basisPoints:
        totalForBreakdown > 0 ? Math.round((v.totalMinor * 10000) / totalForBreakdown) : 0,
    }))
    .sort((a, b) => b.totalMinor - a.totalMinor || a.category.localeCompare(b.category));

  const topMerchants: MerchantLeaderboardItem[] = Array.from(merchTotals.entries())
    .map(([merchant, v]) => ({
      merchant,
      totalMinor: v.totalMinor,
      visitCount: v.visitCount,
    }))
    .sort((a, b) => b.totalMinor - a.totalMinor || a.merchant.localeCompare(b.merchant))
    .slice(0, 5);

  const months = previousMonths(params.monthKey, 6);
  const sixMonthComparison: SixMonthColumnItem[] = months.map((mk) => {
    let operatingSpendMinor = 0;
    let excludedSpendMinor = 0;
    for (const tx of params.sixMonthTransactions) {
      if (IGNORED_STATUSES.has(tx.status)) continue;
      if (tx.entryType === 'REFUND_CREDIT') continue;
      if (!tx.logicalDate.startsWith(mk)) continue;
      const amt = Math.trunc(tx.homeAmountMinor);
      if (tx.isExcludedLarge) excludedSpendMinor += amt;
      else operatingSpendMinor += amt;
    }
    const displayedSpendMinor = params.includeExcluded
      ? operatingSpendMinor + excludedSpendMinor
      : operatingSpendMinor;
    return {
      monthKey: mk,
      budgetMinor: Math.trunc(params.sixMonthBudgets.get(mk) ?? 0),
      operatingSpendMinor,
      excludedSpendMinor,
      displayedSpendMinor,
    };
  });

  const displayedSpendMinor = params.includeExcluded
    ? rollover.operatingSpendMinor + rollover.excludedSpendMinor
    : rollover.operatingSpendMinor;

  return {
    monthKey: params.monthKey,
    includeExcluded: params.includeExcluded,
    hero: {
      initialBudgetMinor: rollover.initialBudgetMinor,
      currentBudgetMinor: rollover.currentBudgetMinor,
      operatingSpendMinor: rollover.operatingSpendMinor,
      excludedSpendMinor: rollover.excludedSpendMinor,
      displayedSpendMinor,
      refundCreditMinor: rollover.refundCreditMinor,
      netRolloverMinor: rollover.netRolloverMinor,
      remainingPoolMinor: rollover.remainingPoolMinor,
      isOverrun: rollover.isOverrun,
      overrunMinor: rollover.overrunMinor,
      recommendedBudgetMinor: rollover.recommendedBudgetMinor,
      budgetLocked: rollover.budgetLocked,
    },
    dailyPace: rollover.daily,
    categoryBreakdown,
    topMerchants,
    sixMonthComparison,
    virtual_round_up_minor: computeVirtualRoundUpMinor(roundUpAmounts),
  };
}
