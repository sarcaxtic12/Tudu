package com.hyder.tudu.feature.spend

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.MoneyFormatter
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.TuduRollingNumberText
import com.hyder.tudu.tactile.compose.motion.toComposeSpec

/**
 * Unified sticky Spend Header (`08_spend_overview`):
 * - Row 1: `Spend` (`headlineLg`) on left, compact Month Selector (on Stats) + top-right gear
 *   icon button (`TuduIconGlyph.SETTINGS` -> opens `SpendSettingsScreen`).
 * - Row 2: Horizontal pill segmented bar (`Ledger` | `Pending` [with count badge when pending > 0] | `Stats`).
 */
@Composable
fun SpendTopBar(
    tabMode: SpendSubTab,
    selectedMonthKey: String,
    pendingCount: Int,
    haptics: AppHaptics?,
    onSelectTabMode: (SpendSubTab) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.bgCanvas)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = "Spend",
                    style = AppTheme.typography.headlineLg.copy(color = colors.textPrimary),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (tabMode == SpendSubTab.STATS) {
                        CompactMonthSelectorPill(
                            monthKey = selectedMonthKey,
                            onPreviousMonth = {
                                haptics?.perform(HapticCue.SEGMENT_TICK)
                                onShiftMonth(-1)
                            },
                            onNextMonth = {
                                haptics?.perform(HapticCue.SEGMENT_TICK)
                                onShiftMonth(1)
                            },
                        )
                    }
                    TuduPill(
                        onClick = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onOpenSettings()
                        },
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                        leadingGlyph = TuduIconGlyph.SETTINGS,
                        animationPreset = PillAnimationPreset.POP,
                        contentDescription = "Spend Settings",
                    )
                }
            }

            TuduSegmentedSwitcher(
                options = SpendSubTab.entries,
                selectedOption = tabMode,
                onSelect = { mode ->
                    haptics?.perform(HapticCue.SEGMENT_TICK)
                    onSelectTabMode(mode)
                },
                labelFor = { tab ->
                    if (tab == SpendSubTab.PENDING && pendingCount > 0) {
                        "Pending ($pendingCount)"
                    } else {
                        tab.label
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.borderHairline),
        )
    }
}

@Composable
private fun CompactMonthSelectorPill(
    monthKey: String,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
) {
    val colors = AppTheme.colors
    val prevInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .liquidGlassSurface(
                shape = AppTheme.shapes.pill,
                baseColor = colors.bgSurface2.copy(alpha = 0.74f),
                rimColor = colors.borderGlassRim,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .pillMotionFeedback(prevInteraction)
                .clickable(
                    interactionSource = prevInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onPreviousMonth,
                ),
            contentAlignment = Alignment.Center,
        ) {
            TuduIcon(
                glyph = TuduIconGlyph.CHEVRON_LEFT,
                tint = colors.textSecondary,
                size = 16.dp,
            )
        }
        BasicText(
            text = formatMonthKeyLabel(monthKey),
            style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .pillMotionFeedback(nextInteraction)
                .clickable(
                    interactionSource = nextInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onNextMonth,
                ),
            contentAlignment = Alignment.Center,
        ) {
            TuduIcon(
                glyph = TuduIconGlyph.CHEVRON_RIGHT,
                tint = colors.textSecondary,
                size = 16.dp,
            )
        }
    }
}

/**
 * Tab 3 — Spend Ledger Screen grounded in Stitch `08_spend_overview/code.html` and `DESIGN.md`.
 * - Obsidian Safe-to-Spend Today Hero Card with `borderOutline`, sage rollover pill, tabular `displayLg`,
 *   active-day ordinal subtitle, `sagePositive` progress bar, and optional virtual round-up pill.
 * - Chronological daily-grouped ledger feed preserving separate identical transactions and showing
 *   cleared pre-auth hold badges.
 * - Collapsible Excluded Large Purchases drawer + Month-End Settlement banner + >90d Archive trigger.
 */
@Composable
fun SpendLedgerScreen(
    state: SpendUiState,
    haptics: AppHaptics? = null,
    onSelectTabMode: (SpendSubTab) -> Unit,
    onSelectHorizon: (SpendHorizon) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBudgetSheet: () -> Unit,
    onRaiseBudgetToRecommended: () -> Unit,
    onLockBudgetForMonth: () -> Unit,
    onDismissOverrunPrompt: () -> Unit,
    onOpenSettlementSheet: () -> Unit,
    onClearCategoryFilter: () -> Unit,
    onTransactionClick: (SpendTransactionItem) -> Unit,
    onToggleExcludedDrawer: () -> Unit,
    onRestoreExcludedTransaction: (SpendTransactionItem) -> Unit,
    onOpenArchive: () -> Unit,
    onQuickLogClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val currency = state.primaryCurrency
    var rolloverBreakdownExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        SpendTopBar(
            tabMode = state.tabMode,
            selectedMonthKey = state.selectedMonthKey,
            pendingCount = state.pendingCount,
            haptics = haptics,
            onSelectTabMode = onSelectTabMode,
            onShiftMonth = onShiftMonth,
            onOpenSettings = onOpenSettings,
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 12.dp,
                bottom = 240.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Safe-to-Spend Today Obsidian Hero Card
            item(key = "rollover_hero") {
                RolloverHeroCard(
                    state = state,
                    breakdownExpanded = rolloverBreakdownExpanded,
                    onToggleBreakdown = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        rolloverBreakdownExpanded = !rolloverBreakdownExpanded
                    },
                    onSelectHorizon = { horizon ->
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        onSelectHorizon(horizon)
                    },
                    onShiftMonth = { delta ->
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        onShiftMonth(delta)
                    },
                    onEditBudget = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        onOpenBudgetSheet()
                    },
                )
            }

            // 2. Non-Punitive Monthly Overrun Calm Strip
            if (state.showOverrunPrompt) {
                item(key = "overrun_calm_strip") {
                    MonthlyOverrunCalmCard(
                        monthKey = state.selectedMonthKey,
                        overrunMinor = state.overrunMinor,
                        recommendedBudgetMinor = state.recommendedBudgetMinor,
                        currency = currency,
                        onRaiseToRecommended = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onRaiseBudgetToRecommended()
                        },
                        onLockBudget = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onLockBudgetForMonth()
                        },
                        onDismiss = onDismissOverrunPrompt,
                    )
                }
            }

            // 3. Month-End Settlement Calm Prompt Pill
            if (state.showMonthEndSettlementPrompt && state.previousMonthKey != null) {
                item(key = "month_end_settlement_prompt") {
                    MonthEndSettlementPromptPill(
                        previousMonthKey = state.previousMonthKey,
                        netVarianceMinor = state.previousMonthNetVarianceMinor,
                        currency = currency,
                        onClick = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onOpenSettlementSheet()
                        },
                    )
                }
            }

            // 4. Active Category Filter Bar (when drilled down from Stats)
            if (!state.selectedCategoryFilter.isNullOrBlank()) {
                item(key = "active_category_filter") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduPill(
                            onClick = null,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.FILTER,
                            prefixLabel = "Category",
                            label = state.selectedCategoryFilter,
                        )
                        TuduPill(
                            onClick = onClearCategoryFilter,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.OUTLINED,
                            leadingGlyph = TuduIconGlyph.CLOSE,
                            label = "Clear",
                        )
                    }
                }
            }

            // 5. Chronological Daily-Grouped Ledger Feed
            if (state.dailyGroups.isEmpty()) {
                item(key = "empty_ledger") {
                    TuduMatteCard(containerColor = colors.bgSurface1) {
                        BasicText(
                            text = if (state.selectedCategoryFilter != null) {
                                "No ${state.selectedCategoryFilter} expenses in ${formatMonthKeyLabel(state.selectedMonthKey)}"
                            } else {
                                "Quiet ledger for ${formatMonthKeyLabel(state.selectedMonthKey)}"
                            },
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        BasicText(
                            text = if (state.monthlyBudgetMinor == 0L) {
                                "Set a monthly operating budget and tap the + button below to start tracking."
                            } else {
                                "Tap the + button below or approve captures in the Pending tab."
                            },
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TuduButton(
                                text = "Log Expense",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                leadingGlyph = TuduIconGlyph.PLUS,
                                onClick = onQuickLogClick,
                            )
                            if (state.monthlyBudgetMinor == 0L) {
                                TuduButton(
                                    text = "Set Budget",
                                    style = TuduButtonStyle.GHOST,
                                    onClick = onOpenBudgetSheet,
                                )
                            }
                        }
                    }
                }
            } else {
                state.dailyGroups.forEach { group ->
                    item(key = "day_header_${group.logicalDate}") {
                        val headerDate = if (group.displayLabel == "Today" || group.displayLabel == "Yesterday") {
                            "${group.displayLabel} · ${Temporal.formatShortDate(group.logicalDate)}"
                        } else {
                            group.displayLabel
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = headerDate,
                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            )
                            BasicText(
                                text = MoneyFormatter.format(group.operatingTotalMinor, currency),
                                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                            )
                        }
                    }

                    items(group.items, key = { "tx_${it.idHex}" }) { item ->
                        SpendTransactionRowCard(
                            item = item,
                            currency = currency,
                            onClick = {
                                haptics?.perform(HapticCue.SEGMENT_TICK)
                                onTransactionClick(item)
                            },
                        )
                    }
                }
            }

            // 6. Collapsible Excluded Large Purchases Card
            if (state.excludedLargeItems.isNotEmpty()) {
                item(key = "excluded_large_drawer") {
                    ExcludedLargePurchasesSection(
                        items = state.excludedLargeItems,
                        totalMinor = state.excludedLargeTotalMinor,
                        currency = currency,
                        expanded = state.excludedDrawerExpanded,
                        onToggleExpanded = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onToggleExcludedDrawer()
                        },
                        onItemClick = { item ->
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onTransactionClick(item)
                        },
                        onRestore = { item ->
                            haptics?.perform(HapticCue.CONFIRM)
                            onRestoreExcludedTransaction(item)
                        },
                    )
                }
            }

            // 7. Subtle >90d Archive Entry
            item(key = "archive_footer") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TuduButton(
                        text = "View >90d Archive",
                        style = TuduButtonStyle.GHOST,
                        leadingGlyph = TuduIconGlyph.ARCHIVE,
                        onClick = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onOpenArchive()
                        },
                    )
                }
            }
        }
    }
}

/**
 * Inline Pending sub-tab rendered directly inside Spend when `SpendSubTab.PENDING` is selected (`08_spend_overview`).
 */
@Composable
fun SpendPendingScreen(
    state: SpendUiState,
    haptics: AppHaptics? = null,
    onSelectTabMode: (SpendSubTab) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onApproveAll: () -> Unit,
    onRefresh: () -> Unit,
    onMergePair: (String) -> Unit,
    onKeepBothPair: (String) -> Unit,
    onDismissPair: (String) -> Unit,
    onApproveItem: (txIdBytes: ByteArray, category: String?, isExcludedLarge: Boolean?, saveMerchantRule: Boolean) -> Unit,
    onDismissItem: (txIdBytes: ByteArray) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val currency = state.primaryCurrency

    Column(modifier = modifier.fillMaxSize()) {
        SpendTopBar(
            tabMode = state.tabMode,
            selectedMonthKey = state.selectedMonthKey,
            pendingCount = state.pendingCount,
            haptics = haptics,
            onSelectTabMode = onSelectTabMode,
            onShiftMonth = onShiftMonth,
            onOpenSettings = onOpenSettings,
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 12.dp,
                bottom = 220.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header: Pending Captures (N) + Approve All primary pill
            item(key = "pending_header") {
                var previousPendingCount by remember { mutableIntStateOf(state.pendingCount) }
                val pendingRollDirection = state.pendingCount.compareTo(previousPendingCount)
                SideEffect { previousPendingCount = state.pendingCount }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "Pending Captures (",
                            style = AppTheme.typography.headlineMd.tabular().copy(color = colors.textPrimary),
                        )
                        TuduRollingNumberText(
                            value = state.pendingCount.toString(),
                            numericDirection = pendingRollDirection,
                            style = AppTheme.typography.headlineMd,
                            color = colors.textPrimary,
                        )
                        BasicText(
                            text = ")",
                            style = AppTheme.typography.headlineMd.tabular().copy(color = colors.textPrimary),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduPill(
                            onClick = {
                                haptics?.perform(HapticCue.SEGMENT_TICK)
                                onRefresh()
                            },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.SYNC,
                            contentDescription = "Refresh pending captures",
                        )
                        TuduPill(
                            onClick = {
                                haptics?.perform(HapticCue.CONFIRM)
                                onApproveAll()
                            },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.PRIMARY,
                            label = "Approve All",
                            enabled = state.pendingItems.isNotEmpty(),
                            animationPreset = PillAnimationPreset.POP,
                        )
                    }
                }
            }

            if (state.reviewPairs.isEmpty() && state.pendingItems.isEmpty()) {
                item(key = "pending_empty") {
                    TuduMatteCard(containerColor = colors.bgSurface1) {
                        BasicText(
                            text = "All caught up",
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = "Captured CIBC, Google Wallet, and CSV imports will appear here for 1-tap approval or duplicate resolution.",
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        )
                    }
                }
            }

            if (state.reviewPairs.isNotEmpty()) {
                items(state.reviewPairs, key = { "inline_pair_${it.pairId}" }) { pair ->
                    ReviewPairDiffCard(
                        pair = pair,
                        currency = currency,
                        onMerge = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onMergePair(pair.pairId)
                        },
                        onKeepBoth = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onKeepBothPair(pair.pairId)
                        },
                        onDismiss = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onDismissPair(pair.pairId)
                        },
                    )
                }
            }

            if (state.pendingItems.isNotEmpty()) {
                items(state.pendingItems, key = { "inline_pending_${it.idHex}" }) { item ->
                    PendingCaptureCard(
                        item = item,
                        currency = currency,
                        onApprove = { cat, exclude, saveRule ->
                            haptics?.perform(HapticCue.CONFIRM)
                            onApproveItem(item.idBytes, cat, exclude, saveRule)
                        },
                        onDismiss = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onDismissItem(item.idBytes)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RolloverHeroCard(
    state: SpendUiState,
    breakdownExpanded: Boolean,
    onToggleBreakdown: () -> Unit,
    onSelectHorizon: (SpendHorizon) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onEditBudget: () -> Unit,
) {
    val colors = AppTheme.colors
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current
    val currency = state.primaryCurrency
    val chevronRotationState = animateFloatAsState(
        targetValue = if (breakdownExpanded) 180f else 0f,
        animationSpec = animationEngine.numeric.rollSpatialSpring.toComposeSpec(reducedMotion),
        label = "rolloverBreakdownChevron",
    )

    val safeColor = when {
        state.safeToSpendMinor < 0L || (state.isOverrun && state.monthlyBudgetMinor > 0L) -> colors.alertAccent
        else -> colors.textPrimary
    }

    val heroTitle = when (state.horizon) {
        SpendHorizon.DAY -> "Safe-to-Spend Today"
        SpendHorizon.WEEK -> "Safe-to-Spend This Week"
        SpendHorizon.MONTH -> "Remaining · ${formatMonthKeyLabel(state.selectedMonthKey)}"
    }

    val activeDaysText = formatActiveDaysSummary(state.activeDaysMask)
    val lockedSuffix = if (state.budgetLocked) " · Locked" else ""
    val subtitle = if (state.monthlyBudgetMinor > 0L) {
        val spentStr = MoneyFormatter.format(state.monthOperatingSpentMinor, currency)
        val capStr = MoneyFormatter.format(state.monthlyBudgetMinor, currency)
        "$activeDaysText active · Day ${state.activeDayOrdinal} of ${state.totalActiveDaysInMonth} · $spentStr / $capStr mo$lockedSuffix"
    } else {
        "$activeDaysText active · Set a monthly cap in Budget or Spend Settings"
    }

    val barFillColor = when {
        state.isOverrun && state.monthlyBudgetMinor > 0L -> colors.alertAccent
        state.spentPaceFraction > state.expectedPaceFraction + 0.08f -> colors.priorityAccent
        else -> colors.sagePositive
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppTheme.shapes.card)
            .background(colors.bgSurface1, AppTheme.shapes.card)
            .border(1.dp, colors.borderOutline, AppTheme.shapes.card)
            .padding(AppTheme.spacing.cardPaddingLarge),
    ) {
        // Header Row: "Safe-to-Spend Today" + "+$XX.XX rollover" sage pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = heroTitle,
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (state.priorRolloverMinor != 0L && state.horizon != SpendHorizon.MONTH) {
                val isPositive = state.priorRolloverMinor > 0L
                val pillBg = if (isPositive) colors.sageContainer else colors.alertContainer
                val pillFg = if (isPositive) colors.sagePositive else colors.alertAccent
                val pillText = "${MoneyFormatter.format(state.priorRolloverMinor, currency, showPlusSign = true)} rollover"
                Box(
                    modifier = Modifier
                        .clip(AppTheme.shapes.pill)
                        .background(pillBg, AppTheme.shapes.pill)
                        .border(1.dp, pillFg.copy(alpha = 0.30f), AppTheme.shapes.pill)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    BasicText(
                        text = pillText,
                        style = AppTheme.typography.labelSm.tabular().copy(color = pillFg),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Hero Amount (displayLg, tnum, directional rolling transitions)
        var previousSafeMinor by remember { mutableLongStateOf(state.safeToSpendMinor) }
        val safeRollDirection = state.safeToSpendMinor.compareTo(previousSafeMinor)
        SideEffect { previousSafeMinor = state.safeToSpendMinor }
        TuduRollingNumberText(
            value = MoneyFormatter.format(state.safeToSpendMinor, currency),
            numericDirection = safeRollDirection,
            style = AppTheme.typography.displayLg,
            color = safeColor,
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Subtitle: Mon–Fri active · Day X of Y · $A / $B mo
        BasicText(
            text = subtitle,
            style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Progress Bar with expected-pace notch
        PaceBarWithNotch(
            spentFraction = state.spentPaceFraction,
            expectedFraction = state.expectedPaceFraction,
            trackColor = colors.bgSurface2,
            fillColor = barFillColor,
            notchColor = colors.textPrimary,
            modifier = Modifier.fillMaxWidth().height(14.dp),
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom utility row: Breakdown toggle + optional Round-up pill + Edit Budget pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val toggleInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clickable(
                        interactionSource = toggleInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onToggleBreakdown,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicText(
                    text = if (breakdownExpanded) "Hide math" else "Breakdown",
                    style = AppTheme.typography.labelMd.copy(color = colors.textSecondary),
                )
                TuduIcon(
                    glyph = TuduIconGlyph.CHEVRON_DOWN,
                    tint = colors.textMuted,
                    size = 14.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotationState.value },
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.spendSettings.roundUpSpareChange && state.virtualRoundUpMinor > 0L) {
                    Box(
                        modifier = Modifier
                            .clip(AppTheme.shapes.pill)
                            .background(colors.sageContainer, AppTheme.shapes.pill)
                            .border(1.dp, colors.sagePositive.copy(alpha = 0.28f), AppTheme.shapes.pill)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            text = "Round-up +${MoneyFormatter.format(state.virtualRoundUpMinor, currency)}",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.sagePositive),
                            maxLines = 1,
                        )
                    }
                }
                TuduPill(
                    onClick = onEditBudget,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.TONAL,
                    label = "Edit Budget",
                )
            }
        }

        // Expandable Rollover Math Breakdown + Day/Week/Month switcher
        AnimatedVisibility(
            visible = breakdownExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(AppTheme.shapes.subCard)
                    .background(colors.bgSurface2, AppTheme.shapes.subCard)
                    .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TuduSegmentedSwitcher(
                    options = SpendHorizon.entries,
                    selectedOption = state.horizon,
                    onSelect = onSelectHorizon,
                    labelFor = { it.label },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "ROLLOVER MATH · ${formatMonthKeyLabel(state.selectedMonthKey).uppercase()}",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TuduPill(onClick = { onShiftMonth(-1) }, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "‹ Prev")
                        TuduPill(onClick = { onShiftMonth(1) }, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "Next ›")
                    }
                }
                BreakdownMathRow(
                    label = when (state.horizon) {
                        SpendHorizon.DAY -> "Base daily allocation"
                        SpendHorizon.WEEK -> "Base weekly allocation"
                        SpendHorizon.MONTH -> "Monthly budget pool"
                    },
                    value = MoneyFormatter.format(state.baseAllocationMinor, currency),
                    valueColor = colors.textPrimary,
                )
                if (state.horizon != SpendHorizon.MONTH) {
                    BreakdownMathRow(
                        label = if (state.priorRolloverMinor >= 0L) "Prior surplus rolled in" else "Prior deficit carried",
                        value = MoneyFormatter.format(state.priorRolloverMinor, currency, showPlusSign = true),
                        valueColor = if (state.priorRolloverMinor >= 0L) colors.sagePositive else colors.alertAccent,
                    )
                }
                BreakdownMathRow(
                    label = when (state.horizon) {
                        SpendHorizon.DAY -> "Spent today"
                        SpendHorizon.WEEK -> "Spent this week"
                        SpendHorizon.MONTH -> "Operating spend"
                    },
                    value = if (state.todaySpentMinor > 0L) "-${MoneyFormatter.format(state.todaySpentMinor, currency)}" else MoneyFormatter.format(0L, currency),
                    valueColor = colors.textSecondary,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.borderHairline),
                )
                BreakdownMathRow(
                    label = "Safe to spend",
                    value = MoneyFormatter.format(state.safeToSpendMinor, currency, includeCode = true),
                    valueColor = safeColor,
                )
            }
        }
    }
}

@Composable
private fun BreakdownMathRow(
    label: String,
    value: String,
    valueColor: Color,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
        )
        BasicText(
            text = value,
            style = AppTheme.typography.labelMd.tabular().copy(color = valueColor),
        )
    }
}

@Composable
private fun PaceBarWithNotch(
    spentFraction: Float,
    expectedFraction: Float,
    trackColor: Color,
    fillColor: Color,
    notchColor: Color,
    modifier: Modifier = Modifier,
) {
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current
    val animatedSpentState = animateFloatAsState(
        targetValue = spentFraction.coerceIn(0f, 1f),
        animationSpec = animationEngine.lists.placementSpring.toComposeSpec(reducedMotion),
        label = "paceBarFill",
    )
    val animatedExpectedState = animateFloatAsState(
        targetValue = expectedFraction.coerceIn(0f, 1f),
        animationSpec = animationEngine.lists.placementSpring.toComposeSpec(reducedMotion),
        label = "paceBarNotch",
    )

    Box(
        modifier = modifier.drawWithCache {
            val barH = 8.dp.toPx()
            val notchH = 14.dp.toPx()
            val notchW = 2.dp.toPx()
            val radius = CornerRadius(barH / 2f, barH / 2f)
            val notchRadius = CornerRadius(notchW / 2f, notchW / 2f)
            val topY = (size.height - barH) / 2f
            val notchTopY = (size.height - notchH) / 2f
            onDrawBehind {
                val animatedSpent = animatedSpentState.value
                val animatedExpected = animatedExpectedState.value
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, barH),
                    cornerRadius = radius,
                )
                val fillW = (size.width * animatedSpent).coerceIn(0f, size.width)
                if (fillW > 0.5f) {
                    drawRoundRect(
                        color = fillColor,
                        topLeft = Offset(0f, topY),
                        size = Size(fillW, barH),
                        cornerRadius = radius,
                    )
                }
                if (animatedExpected > 0.01f) {
                    val notchX = (size.width * animatedExpected).coerceIn(notchW, size.width - notchW) - notchW / 2f
                    drawRoundRect(
                        color = notchColor,
                        topLeft = Offset(notchX, notchTopY),
                        size = Size(notchW, notchH),
                        cornerRadius = notchRadius,
                    )
                }
            }
        },
    )
}

@Composable
private fun MonthlyOverrunCalmCard(
    monthKey: String,
    overrunMinor: Long,
    recommendedBudgetMinor: Long,
    currency: CurrencyCode,
    onRaiseToRecommended: () -> Unit,
    onLockBudget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        containerColor = colors.bgSurface1,
        accentRailColor = colors.priorityAccent,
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
                TuduIcon(glyph = TuduIconGlyph.INFO, tint = colors.priorityAccent, size = 16.dp)
                BasicText(
                    text = "Pace over budget by ${MoneyFormatter.format(overrunMinor, currency)}",
                    style = AppTheme.typography.titleMd.tabular().copy(color = colors.textPrimary),
                )
            }
            TuduPill(
                onClick = onDismiss,
                size = TuduPillSize.SM,
                variant = TuduPillVariant.GHOST,
                leadingGlyph = TuduIconGlyph.CLOSE,
                contentDescription = "Dismiss overrun notice",
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        BasicText(
            text = "Raise ${formatMonthKeyLabel(monthKey)} to restore normal daily splits, or lock your current cap.",
            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TuduButton(
                text = "Raise to ${MoneyFormatter.format(recommendedBudgetMinor, currency)}",
                style = TuduButtonStyle.SECONDARY_GLASS,
                onClick = onRaiseToRecommended,
                modifier = Modifier.weight(1f),
            )
            TuduButton(
                text = "Lock Budget",
                style = TuduButtonStyle.GHOST,
                onClick = onLockBudget,
            )
        }
    }
}

@Composable
private fun MonthEndSettlementPromptPill(
    previousMonthKey: String,
    netVarianceMinor: Long,
    currency: CurrencyCode,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val varianceColor = if (netVarianceMinor >= 0L) colors.sagePositive else colors.priorityAccent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .liquidGlassSurface(
                shape = AppTheme.shapes.pill,
                baseColor = colors.bgSurface2.copy(alpha = 0.72f),
                rimColor = colors.borderGlassRim,
            )
            .pillMotionFeedback(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            TuduIcon(glyph = TuduIconGlyph.SAVINGS, tint = varianceColor, size = 16.dp)
            BasicText(
                text = "Settle ${formatMonthKeyLabel(previousMonthKey)} · ${MoneyFormatter.format(netVarianceMinor, currency, showPlusSign = true)}",
                style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TuduIcon(glyph = TuduIconGlyph.ARROW_RIGHT, tint = colors.textSecondary, size = 16.dp)
    }
}

@Composable
private fun SpendTransactionRowCard(
    item: SpendTransactionItem,
    currency: CurrencyCode,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isRefund = item.isRefundCredit
    val txCurrency = CurrencyCode.fromWire(item.currencyCode.ifBlank { currency.code })

    TuduMatteCard(
        containerColor = if (isRefund) colors.bgSurface1.copy(alpha = 0.78f) else colors.bgSurface1,
        contentPadding = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isRefund) 0.68f else 1f }
            .pillMotionFeedback(interaction, preset = PillAnimationPreset.SETTLE)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.bgSurface2, CircleShape)
                        .border(1.dp, colors.borderHairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    TuduIcon(
                        glyph = categoryGlyphFor(item.category, isRefund = isRefund),
                        tint = if (isRefund) colors.sagePositive else colors.textSecondary,
                        size = 18.dp,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    BasicText(
                        text = item.merchantName,
                        style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = if (isRefund) {
                        "Refund · Excluded"
                    } else {
                        buildString {
                            append(item.category)
                            append(" · ")
                            append(item.sourceLabel)
                            if (item.holdWarning) append(" · hold cleared")
                            if (item.hasSplits) append(" · Split (${item.splits.size})")
                            if (item.isMerged) append(" · Merged")
                        }
                    }
                    BasicText(
                        text = subtitle,
                        style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            val amountText = if (isRefund) {
                "+${MoneyFormatter.format(item.homeAmountMinor, txCurrency)}"
            } else {
                MoneyFormatter.format(item.homeAmountMinor, txCurrency)
            }
            val amountColor = if (isRefund) colors.sagePositive else colors.textPrimary
            BasicText(
                text = amountText,
                style = AppTheme.typography.titleMd.tabular().copy(color = amountColor),
            )
        }
    }
}

@Composable
private fun ExcludedLargePurchasesSection(
    items: List<SpendTransactionItem>,
    totalMinor: Long,
    currency: CurrencyCode,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onItemClick: (SpendTransactionItem) -> Unit,
    onRestore: (SpendTransactionItem) -> Unit,
) {
    val colors = AppTheme.colors
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current
    val pillInteraction = remember { MutableInteractionSource() }
    val chevronRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = animationEngine.numeric.rollSpatialSpring.toComposeSpec(reducedMotion),
        label = "excludedDrawerChevron",
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TuduMatteCard(
            containerColor = colors.bgSurface1,
            contentPadding = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .pillMotionFeedback(pillInteraction, preset = PillAnimationPreset.SETTLE)
                .clickable(
                    interactionSource = pillInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggleExpanded,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        text = "Excluded Large Purchases",
                        style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    )
                    val firstLabel = items.firstOrNull()?.let {
                        "${it.merchantName} (${MoneyFormatter.format(it.homeAmountMinor, currency)})"
                    }.orEmpty()
                    val summaryText = if (items.size == 1) {
                        "1 item · $firstLabel excluded"
                    } else {
                        "${items.size} items · ${MoneyFormatter.format(totalMinor, currency, includeCode = true)} excluded"
                    }
                    BasicText(
                        text = summaryText,
                        style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TuduIcon(
                    glyph = TuduIconGlyph.CHEVRON_DOWN,
                    tint = colors.textMuted,
                    size = 18.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotationState.value },
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    val rowInteraction = remember(item.idHex) { MutableInteractionSource() }
                    TuduMatteCard(
                        containerColor = colors.bgSurface1,
                        contentPadding = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = rowInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = { onItemClick(item) },
                            ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText(
                                    text = item.merchantName,
                                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                BasicText(
                                    text = "${Temporal.formatShortDate(item.logicalDate)} · ${item.category}",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BasicText(
                                    text = MoneyFormatter.format(item.homeAmountMinor, currency),
                                    style = AppTheme.typography.labelLg.tabular().copy(color = colors.textSecondary),
                                )
                                TuduPill(
                                    onClick = { onRestore(item) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.GLASS,
                                    label = "Restore",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun categoryGlyphFor(category: String, isRefund: Boolean = false): TuduIconGlyph {
    if (isRefund) return TuduIconGlyph.UNMERGE
    return when (category.lowercase()) {
        "groceries", "dining & coffee" -> TuduIconGlyph.RECEIPT
        "transit & auto", "travel" -> TuduIconGlyph.ARROW_RIGHT
        "utilities & bills", "subscriptions" -> TuduIconGlyph.REPEAT
        "health & pharmacy" -> TuduIconGlyph.SHIELD
        "shopping" -> TuduIconGlyph.WALLET
        else -> TuduIconGlyph.SPEND
    }
}
