package com.hyder.tudu.feature.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.pillPressFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.CategoryBreakdownItem
import com.hyder.tudu.shared.MerchantLeaderboardItem
import com.hyder.tudu.shared.SpendStatsResult
import kotlin.math.abs

/**
 * 5-Card Spend Stats viewport modeled on Stitch's Dark Charcoal & Light Porcelain
 * Spend Stats baselines. Zero Material 3 imports and zero pie/donut charts.
 */
@Composable
fun SpendStatsScreen(
    stats: SpendStatsResult?,
    monthKey: String,
    bankedSavingsYtdMinor: Long,
    includeExcluded: Boolean,
    showLastMonthCurve: Boolean,
    showAllCategories: Boolean,
    isLoading: Boolean,
    lastMonthCumulativeMinor: List<Long> = emptyList(),
    onToggleIncludeExcluded: (Boolean) -> Unit,
    onToggleShowLastMonth: () -> Unit,
    onToggleShowAllCategories: () -> Unit,
    onCategoryClick: (String) -> Unit,
    onMerchantClick: (String) -> Unit,
    onSettleMonthClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val categoryPalette = spendCategoryPalette()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (stats == null) {
            item(key = "stats_placeholder") {
                SpendStatsEmptyOrLoadingCard(
                    isLoading = isLoading,
                    monthKey = monthKey,
                )
            }
            return@LazyColumn
        }

        // Card 1 — Rollover & Banked Savings Hero
        item(key = "stats_card_rollover_hero") {
            RolloverHeroCard(
                stats = stats,
                bankedSavingsYtdMinor = bankedSavingsYtdMinor,
                onSettleMonthClick = onSettleMonthClick,
            )
        }

        // Card 2 — Cumulative Daily Spend Pace
        item(key = "stats_card_daily_pace") {
            DailySpendPaceCard(
                stats = stats,
                showLastMonthCurve = showLastMonthCurve,
                lastMonthCumulativeMinor = lastMonthCumulativeMinor,
                onToggleShowLastMonth = onToggleShowLastMonth,
            )
        }

        // Card 3 — Category Breakdown
        item(key = "stats_card_category_breakdown") {
            CategoryBreakdownCard(
                categories = stats.categoryBreakdown,
                palette = categoryPalette,
                showAllCategories = showAllCategories,
                onToggleShowAllCategories = onToggleShowAllCategories,
                onCategoryClick = onCategoryClick,
            )
        }

        // Card 4 — Top Merchants Leaderboard
        item(key = "stats_card_top_merchants") {
            TopMerchantsCard(
                merchants = stats.topMerchants,
                onMerchantClick = onMerchantClick,
            )
        }

        // Card 5 — 6-Month Comparison
        item(key = "stats_card_six_month") {
            SixMonthComparisonCard(
                stats = stats,
                monthKey = monthKey,
                includeExcluded = includeExcluded,
                onToggleIncludeExcluded = onToggleIncludeExcluded,
            )
        }
    }
}

@Composable
private fun SpendStatsEmptyOrLoadingCard(
    isLoading: Boolean,
    monthKey: String,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        BasicText(
            text = if (isLoading) "Loading ${formatMonthYearLabel(monthKey)} stats…" else "No spend data for ${formatMonthYearLabel(monthKey)}",
            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicText(
            text = if (isLoading) {
                "Computing daily rollover pace, category shares, and 6-month history."
            } else {
                "Log a CAD expense or approve captured notifications in the Pending Inbox to populate stats."
            },
            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
        )
    }
}

@Composable
private fun RolloverHeroCard(
    stats: SpendStatsResult,
    bankedSavingsYtdMinor: Long,
    onSettleMonthClick: (() -> Unit)?,
) {
    val colors = AppTheme.colors
    val hero = stats.hero
    val isOverrun = hero.isOverrun
    val statusColor = if (isOverrun) colors.financeOver else colors.financeSafe
    val trendGlyph = if (isOverrun) TuduIconGlyph.TREND_UP else TuduIconGlyph.TREND_DOWN

    val expectedPaceMinor = remember(stats.dailyPace, hero.currentBudgetMinor) {
        val lastSpendIdx = stats.dailyPace.indexOfLast {
            it.operatingSpendMinor > 0L || it.offDaySpendMinor > 0L
        }
        when {
            lastSpendIdx >= 0 -> stats.dailyPace[lastSpendIdx].cumulativeIdealSpendMinor
            stats.dailyPace.isNotEmpty() -> 0L
            else -> hero.currentBudgetMinor
        }
    }

    val varianceHeadline = if (isOverrun) {
        "${formatCadGrouped(abs(hero.overrunMinor))} Over Budget"
    } else {
        val underMinor = hero.remainingPoolMinor.coerceAtLeast(0L)
        "${formatCadGrouped(underMinor, showPlus = true)} Under Budget"
    }

    TuduMatteCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "Monthly Pace",
                    style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
                    modifier = Modifier.semantics { heading() },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        TuduIcon(
                            glyph = trendGlyph,
                            tint = statusColor,
                            contentDescription = if (isOverrun) "Over budget" else "Under budget",
                            size = 13.dp,
                        )
                    }
                    BasicText(
                        text = varianceHeadline,
                        style = AppTheme.typography.headlineSm.tabular().copy(color = colors.textHero),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Top-right Banked YTD savings pill
            Row(
                modifier = Modifier
                    .clip(AppTheme.shapes.pill)
                    .background(colors.financeBanked.copy(alpha = 0.14f), AppTheme.shapes.pill)
                    .border(1.dp, colors.financeBanked.copy(alpha = 0.30f), AppTheme.shapes.pill)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                TuduIcon(
                    glyph = TuduIconGlyph.SAVINGS,
                    tint = colors.financeBanked,
                    size = 12.dp,
                )
                BasicText(
                    text = "Banked YTD: ${formatCadGrouped(bankedSavingsYtdMinor)}",
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.financeBanked),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        RolloverBulletBarChart(
            actualSpendMinor = hero.displayedSpendMinor,
            budgetMinor = hero.currentBudgetMinor,
            expectedPaceMinor = expectedPaceMinor,
            isOverrun = isOverrun,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "${formatCadGrouped(hero.displayedSpendMinor)} spent",
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
            )
            BasicText(
                text = "Target: ${formatCadGrouped(hero.currentBudgetMinor)}",
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
            )
        }

        if (hero.excludedSpendMinor > 0L || hero.budgetLocked || onSettleMonthClick != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    if (hero.budgetLocked) {
                        TuduChip(
                            text = "Locked",
                            style = TuduChipStyle.PRIORITY_PIN,
                        )
                    }
                    if (hero.excludedSpendMinor > 0L) {
                        BasicText(
                            text = "Excluded: ${formatCadGrouped(hero.excludedSpendMinor)}",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onSettleMonthClick != null) {
                    TuduChip(
                        text = "Settle Month",
                        style = TuduChipStyle.GLASS_PILL,
                        leadingGlyph = TuduIconGlyph.SAVINGS,
                        onClick = onSettleMonthClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun DailySpendPaceCard(
    stats: SpendStatsResult,
    showLastMonthCurve: Boolean,
    lastMonthCumulativeMinor: List<Long>,
    onToggleShowLastMonth: () -> Unit,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Daily Spend Pace",
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            Spacer(modifier = Modifier.width(8.dp))
            TuduChip(
                text = "Last Mo",
                style = if (showLastMonthCurve) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                dotColor = if (showLastMonthCurve) colors.accentPrimary else colors.textMuted,
                onClick = onToggleShowLastMonth,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        CumulativeSpendPaceChart(
            dailyPace = stats.dailyPace,
            budgetCapMinor = stats.hero.currentBudgetMinor,
            showLastMonthCurve = showLastMonthCurve,
            lastMonthCumulativeMinor = lastMonthCumulativeMinor,
        )
    }
}

@Composable
private fun CategoryBreakdownCard(
    categories: List<CategoryBreakdownItem>,
    palette: List<Color>,
    showAllCategories: Boolean,
    onToggleShowAllCategories: () -> Unit,
    onCategoryClick: (String) -> Unit,
) {
    val colors = AppTheme.colors
    val totalMinor = remember(categories) { categories.sumOf { it.totalMinor.coerceAtLeast(0L) } }
    val visibleCategories = remember(categories, showAllCategories) {
        if (showAllCategories) categories else categories.take(5)
    }

    TuduMatteCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Category Breakdown",
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = if (totalMinor > 0L) "${formatCadGrouped(totalMinor)} CAD" else "CAD",
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                maxLines = 1,
                softWrap = false,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (categories.isEmpty()) {
            BasicText(
                text = "No categorized spend yet for this month.",
                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
            )
            return@TuduMatteCard
        }

        CategorySegmentedStrip(
            items = categories,
            palette = palette,
        )

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleCategories.forEachIndexed { idx, item ->
                val swatchColor = palette[idx % palette.size]
                CategoryBreakdownRow(
                    item = item,
                    swatchColor = swatchColor,
                    onClick = { onCategoryClick(item.category) },
                )
            }
        }

        if (categories.size > 5) {
            Spacer(modifier = Modifier.height(8.dp))
            TuduButton(
                text = if (showAllCategories) "Show Top 5" else "Show All (${categories.size})",
                onClick = onToggleShowAllCategories,
                style = TuduButtonStyle.GHOST,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CategoryBreakdownRow(
    item: CategoryBreakdownItem,
    swatchColor: Color,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember(item.category) { MutableInteractionSource() }
    val displayName = formatCategoryLabel(item.category)
    val amountText = formatCadGrouped(item.totalMinor)
    val percentText = formatBasisPointsPercent(item.basisPoints)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(AppTheme.shapes.subCard)
            .pillPressFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "$displayName, $amountText, $percentText. Tap to filter ledger."
            }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(swatchColor, CircleShape),
                )
                BasicText(
                    text = displayName,
                    style = AppTheme.typography.bodySm.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = amountText,
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                    maxLines = 1,
                    softWrap = false,
                )
                BasicText(
                    text = percentText,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        ProportionalHorizontalBar(
            fraction = (item.basisPoints.toFloat() / 10_000f).coerceIn(0f, 1f),
            fillColor = swatchColor,
        )
    }
}

@Composable
private fun TopMerchantsCard(
    merchants: List<MerchantLeaderboardItem>,
    onMerchantClick: (String) -> Unit,
) {
    val colors = AppTheme.colors
    val rankedMerchants = remember(merchants) { merchants.take(5) }
    val maxTotalMinor = remember(rankedMerchants) {
        rankedMerchants.maxOfOrNull { it.totalMinor.coerceAtLeast(0L) }?.coerceAtLeast(1L) ?: 1L
    }

    TuduMatteCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Top Merchants",
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = "By visits",
                style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (rankedMerchants.isEmpty()) {
            BasicText(
                text = "No merchant activity yet for this month.",
                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
            )
            return@TuduMatteCard
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rankedMerchants.forEachIndexed { idx, merchant ->
                val barAlpha = (0.85f - idx * 0.10f).coerceAtLeast(0.40f)
                MerchantLeaderboardRow(
                    merchant = merchant,
                    fraction = (merchant.totalMinor.coerceAtLeast(0L).toFloat() / maxTotalMinor.toFloat())
                        .coerceIn(0f, 1f),
                    barColor = colors.accentPrimary.copy(alpha = barAlpha),
                    onClick = { onMerchantClick(merchant.merchant) },
                )
            }
        }
    }
}

@Composable
private fun MerchantLeaderboardRow(
    merchant: MerchantLeaderboardItem,
    fraction: Float,
    barColor: Color,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember(merchant.merchant) { MutableInteractionSource() }
    val visitsLabel = "${merchant.visitCount}x"
    val totalLabel = formatCadGrouped(merchant.totalMinor)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(AppTheme.shapes.subCard)
            .pillPressFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "${merchant.merchant}, ${merchant.visitCount} visits, $totalLabel. Tap to edit category rule."
            }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = merchant.merchant,
                style = AppTheme.typography.bodySm.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(AppTheme.shapes.pill)
                        .background(colors.bgSurface2, AppTheme.shapes.pill)
                        .border(1.dp, colors.borderHairline, AppTheme.shapes.pill)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    BasicText(
                        text = visitsLabel,
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                BasicText(
                    text = totalLabel,
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        ProportionalHorizontalBar(
            fraction = fraction,
            fillColor = barColor,
        )
    }
}

@Composable
private fun SixMonthComparisonCard(
    stats: SpendStatsResult,
    monthKey: String,
    includeExcluded: Boolean,
    onToggleIncludeExcluded: (Boolean) -> Unit,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "6-Month Comparison",
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            Spacer(modifier = Modifier.width(8.dp))
            TuduChip(
                text = if (includeExcluded) "Hide Excluded" else "Show Excluded",
                style = if (includeExcluded) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                dotColor = if (includeExcluded) colors.financeOver else colors.textMuted,
                onClick = { onToggleIncludeExcluded(!includeExcluded) },
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        SixMonthComparisonChart(
            columns = stats.sixMonthComparison,
            includeExcluded = includeExcluded,
            currentMonthKey = monthKey,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SolidLegendItem(label = "Under Cap", swatchColor = colors.financeSafe)
            SolidLegendItem(label = "Over Cap", swatchColor = colors.financeOver)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                HatchedLegendSwatch()
                BasicText(
                    text = "Excluded Large",
                    style = AppTheme.typography.labelSm.copy(
                        color = if (includeExcluded) colors.textPrimary else colors.textMuted,
                    ),
                )
            }
        }
    }
}

@Composable
private fun SolidLegendItem(
    label: String,
    swatchColor: Color,
) {
    val colors = AppTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 10.dp, height = 8.dp)
                .clip(AppTheme.shapes.segment)
                .background(swatchColor, AppTheme.shapes.segment),
        )
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
        )
    }
}
