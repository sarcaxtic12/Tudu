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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduTopUtilityBar
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.pillPressFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.Temporal

/**
 * Shared Top Utility Bar for the Spend tab (both Ledger and Stats modes).
 * - Left: frosted `Ledger | Stats` segmented switcher.
 * - Right: compact Month Selector pill when in Stats mode, `N Pending` frosted mini-pill
 *   when in Ledger mode (never shoving a giant inbox banner into the ledger feed), plus Settings.
 */
@Composable
fun SpendTopBar(
    tabMode: SpendTabMode,
    selectedMonthKey: String,
    pendingCount: Int,
    haptics: AppHaptics?,
    onSelectTabMode: (SpendTabMode) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    TuduTopUtilityBar(
        title = "Spend",
        onSettingsClick = onOpenSettings,
        modifier = modifier,
        leadingContent = {
            TuduSegmentedSwitcher(
                options = SpendTabMode.entries,
                selectedOption = tabMode,
                onSelect = { mode ->
                    haptics?.perform(HapticCue.SEGMENT_TICK)
                    onSelectTabMode(mode)
                },
                labelFor = { it.label },
                modifier = Modifier.width(138.dp),
            )
        },
        trailingActions = {
            if (tabMode == SpendTabMode.STATS) {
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
            } else {
                PendingInboxMiniPill(
                    pendingCount = pendingCount,
                    onClick = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        onOpenInbox()
                    },
                )
            }
        },
    )
}

@Composable
private fun PendingInboxMiniPill(
    pendingCount: Int,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .liquidGlassSurface(
                shape = AppTheme.shapes.pill,
                baseColor = colors.bgSurface2.copy(alpha = 0.74f),
                rimColor = colors.borderGlassRim,
            )
            .pillPressFeedback(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (pendingCount > 0) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(colors.priorityPin.copy(alpha = 0.9f), CircleShape),
            )
            BasicText(
                text = "$pendingCount Pending",
                style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
            )
        } else {
            TuduIcon(glyph = TuduIconGlyph.INBOX, tint = colors.textSecondary, size = 14.dp)
            BasicText(
                text = "Inbox",
                style = AppTheme.typography.labelMd.copy(color = colors.textSecondary),
            )
        }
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
                .pillPressFeedback(prevInteraction)
                .clickable(
                    interactionSource = prevInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onPreviousMonth,
                ),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "‹",
                style = AppTheme.typography.titleMd.copy(color = colors.textSecondary),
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
                .pillPressFeedback(nextInteraction)
                .clickable(
                    interactionSource = nextInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onNextMonth,
                ),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "›",
                style = AppTheme.typography.titleMd.copy(color = colors.textSecondary),
            )
        }
    }
}

/**
 * Tab 3 — Spend Ledger Screen grounded in Stitch `tudu_spend_ledger/code.html` and `DESIGN.md`.
 * - Calm matte-2D restraint: pending captures stay behind the top-bar mini-pill.
 * - Rollover Hero Card with tabular Safe-to-Spend CAD, Day/Week/Month switcher, pace bar + notch,
 *   and expandable rollover breakdown.
 * - Chronological daily-grouped ledger feed with muted REFUND_CREDIT rows.
 * - Collapsed Excluded Large Purchases drawer + >90d Archive trigger below the fold.
 */
@Composable
fun SpendLedgerScreen(
    state: SpendUiState,
    haptics: AppHaptics? = null,
    onSelectTabMode: (SpendTabMode) -> Unit,
    onSelectHorizon: (SpendHorizon) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onOpenInbox: () -> Unit,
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
    var rolloverBreakdownExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        SpendTopBar(
            tabMode = state.tabMode,
            selectedMonthKey = state.selectedMonthKey,
            pendingCount = state.pendingCount,
            haptics = haptics,
            onSelectTabMode = onSelectTabMode,
            onShiftMonth = onShiftMonth,
            onOpenInbox = onOpenInbox,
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
            // 1. Rollover Balance Hero Card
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
                        TuduChip(
                            text = "Category: ${state.selectedCategoryFilter}",
                            style = TuduChipStyle.GLASS_PILL,
                            leadingGlyph = TuduIconGlyph.FILTER,
                        )
                        TuduChip(
                            text = "Clear ×",
                            style = TuduChipStyle.NEUTRAL,
                            onClick = {
                                haptics?.perform(HapticCue.SEGMENT_TICK)
                                onClearCategoryFilter()
                            },
                        )
                    }
                }
            }

            // 5. Chronological Daily-Grouped Ledger Feed
            if (state.dailyGroups.isEmpty()) {
                item(key = "empty_ledger") {
                    TuduMatteCard(containerColor = colors.bgSurfaceLow) {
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
                                "Set a monthly operating budget and tap + Log CAD expense... in the dock below to start tracking."
                            } else {
                                "Tap + Log CAD expense... below or approve captures from your top-bar Inbox."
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "${group.displayLabel} · ${formatCadMinor(group.operatingTotalMinor, includeCurrencyCode = true)}",
                                style = AppTheme.typography.labelLg.tabular().copy(color = colors.textSecondary),
                            )
                        }
                    }

                    items(group.items, key = { "tx_${it.idHex}" }) { item ->
                        SpendTransactionRowCard(
                            item = item,
                            onClick = {
                                haptics?.perform(HapticCue.SEGMENT_TICK)
                                onTransactionClick(item)
                            },
                        )
                    }
                }
            }

            // 6. Collapsed Excluded Large Purchases Drawer Pill
            if (state.excludedLargeItems.isNotEmpty()) {
                item(key = "excluded_large_drawer") {
                    ExcludedLargePurchasesSection(
                        items = state.excludedLargeItems,
                        totalMinor = state.excludedLargeTotalMinor,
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

            // 7. Subtle >90d Archive Button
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
    val motion = AppTheme.motion
    val chevronRotation by animateFloatAsState(
        targetValue = if (breakdownExpanded) 180f else 0f,
        animationSpec = motion.resolve(motion.standardFast),
        label = "rolloverBreakdownChevron",
    )

    val safeColor = when {
        state.safeToSpendMinor < 0L || (state.isOverrun && state.monthlyBudgetMinor > 0L) -> colors.financeOver
        else -> colors.textPrimary
    }

    val activeDaysText = formatActiveDaysSummary(state.activeDaysMask)
    val lockedSuffix = if (state.budgetLocked) " · Locked" else ""
    val subtitle = when (state.horizon) {
        SpendHorizon.DAY -> {
            if (!state.isTodayActiveDay && state.monthlyBudgetMinor > 0L) {
                "Off-day · $activeDaysText$lockedSuffix"
            } else {
                "Safe to spend today · $activeDaysText$lockedSuffix"
            }
        }
        SpendHorizon.WEEK -> "Safe to spend this week · $activeDaysText$lockedSuffix"
        SpendHorizon.MONTH -> "Remaining in ${formatMonthKeyLabel(state.selectedMonthKey)}$lockedSuffix"
    }

    val barFillColor = when {
        state.isOverrun && state.monthlyBudgetMinor > 0L -> colors.financeOver
        state.spentPaceFraction > state.expectedPaceFraction + 0.08f -> colors.financeWarn
        else -> colors.financeSafe
    }

    TuduMatteCard(
        containerColor = colors.bgSurfaceLow,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        // Top Hero Row: Safe-to-Spend CAD + Day|Week|Month micro-pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(
                        text = formatCadMinor(state.safeToSpendMinor),
                        style = AppTheme.typography.displayLg.tabular().copy(color = safeColor),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicText(
                        text = "CAD",
                        style = AppTheme.typography.headlineSm.copy(color = colors.textSecondary),
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                BasicText(
                    text = subtitle,
                    style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            HorizonMicroSwitcher(
                selected = state.horizon,
                onSelect = onSelectHorizon,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Horizontal desaturated pace bar with vertical expected-pace notch (drawWithCache)
        PaceBarWithNotch(
            spentFraction = state.spentPaceFraction,
            expectedFraction = state.expectedPaceFraction,
            trackColor = colors.bgSurface2,
            fillColor = barFillColor,
            notchColor = colors.textPrimary,
            modifier = Modifier.fillMaxWidth().height(16.dp),
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Rollover caption row + Edit Budget chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val captionText = when {
                state.monthlyBudgetMinor <= 0L -> "Set a monthly budget to enable rollover"
                state.horizon == SpendHorizon.MONTH -> {
                    "${formatCadMinor(state.monthOperatingSpentMinor)} of ${formatCadMinor(state.monthlyBudgetMinor)} spent"
                }
                state.priorRolloverMinor > 0L -> "${formatCadMinor(state.priorRolloverMinor, showPlusSign = true)} rolled in from prior"
                state.priorRolloverMinor < 0L -> "${formatCadMinor(state.priorRolloverMinor)} carried over from prior"
                else -> "Base ${formatCadMinor(state.baseAllocationMinor)} · On pace"
            }

            val toggleInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(1f)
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
                    text = captionText,
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TuduIcon(
                    glyph = TuduIconGlyph.CHEVRON_DOWN,
                    tint = colors.textMuted,
                    size = 14.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            TuduChip(
                text = "Edit Budget",
                style = TuduChipStyle.NEUTRAL,
                onClick = onEditBudget,
            )
        }

        // Expandable Rollover Math Breakdown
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
                    .background(colors.bgSurface1, AppTheme.shapes.subCard)
                    .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "ROLLOVER MATH · ${formatMonthKeyLabel(state.selectedMonthKey).uppercase()}",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TuduChip(text = "‹ Prev", style = TuduChipStyle.NEUTRAL, onClick = { onShiftMonth(-1) })
                        TuduChip(text = "Next ›", style = TuduChipStyle.NEUTRAL, onClick = { onShiftMonth(1) })
                    }
                }
                BreakdownMathRow(
                    label = when (state.horizon) {
                        SpendHorizon.DAY -> "Base daily allocation"
                        SpendHorizon.WEEK -> "Base weekly allocation"
                        SpendHorizon.MONTH -> "Monthly budget pool"
                    },
                    value = formatCadMinor(state.baseAllocationMinor),
                    valueColor = colors.textPrimary,
                )
                if (state.horizon != SpendHorizon.MONTH) {
                    BreakdownMathRow(
                        label = if (state.priorRolloverMinor >= 0L) "Prior surplus rolled in" else "Prior deficit carried",
                        value = formatCadMinor(state.priorRolloverMinor, showPlusSign = true),
                        valueColor = if (state.priorRolloverMinor >= 0L) colors.financeSafe else colors.financeOver,
                    )
                }
                BreakdownMathRow(
                    label = when (state.horizon) {
                        SpendHorizon.DAY -> "Spent today"
                        SpendHorizon.WEEK -> "Spent this week"
                        SpendHorizon.MONTH -> "Operating spend"
                    },
                    value = if (state.todaySpentMinor > 0L) "-${formatCadMinor(state.todaySpentMinor)}" else "$0.00",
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
                    value = formatCadMinor(state.safeToSpendMinor, includeCurrencyCode = true),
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
private fun HorizonMicroSwitcher(
    selected: SpendHorizon,
    onSelect: (SpendHorizon) -> Unit,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .clip(AppTheme.shapes.pill)
            .background(colors.bgSurface1, AppTheme.shapes.pill)
            .border(1.dp, colors.borderHairline, AppTheme.shapes.pill)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpendHorizon.entries.forEach { horizon ->
            val isSelected = horizon == selected
            val interaction = remember(horizon) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .clip(AppTheme.shapes.pill)
                    .background(if (isSelected) colors.bgSurface3 else Color.Transparent, AppTheme.shapes.pill)
                    .pillPressFeedback(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(horizon) },
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = horizon.label,
                    style = AppTheme.typography.labelSm.copy(
                        color = if (isSelected) colors.textPrimary else colors.textSecondary,
                    ),
                )
            }
        }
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
    val motion = AppTheme.motion
    val animatedSpent by animateFloatAsState(
        targetValue = spentFraction.coerceIn(0f, 1f),
        animationSpec = motion.resolve(motion.standardDefault),
        label = "paceBarFill",
    )
    val animatedExpected by animateFloatAsState(
        targetValue = expectedFraction.coerceIn(0f, 1f),
        animationSpec = motion.resolve(motion.standardDefault),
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
                // Background track
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, barH),
                    cornerRadius = radius,
                )
                // Spent fill
                val fillW = (size.width * animatedSpent).coerceIn(0f, size.width)
                if (fillW > 0.5f) {
                    drawRoundRect(
                        color = fillColor,
                        topLeft = Offset(0f, topY),
                        size = Size(fillW, barH),
                        cornerRadius = radius,
                    )
                }
                // Crisp vertical expected-pace notch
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
    onRaiseToRecommended: () -> Unit,
    onLockBudget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        containerColor = colors.bgSurface1,
        accentRailColor = colors.financeWarn,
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
                TuduIcon(glyph = TuduIconGlyph.INFO, tint = colors.financeWarn, size = 16.dp)
                BasicText(
                    text = "Pace over budget by ${formatCadMinor(overrunMinor)}",
                    style = AppTheme.typography.titleMd.tabular().copy(color = colors.textPrimary),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                TuduIcon(glyph = TuduIconGlyph.CLOSE, tint = colors.textMuted, size = 14.dp)
            }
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
                text = "Raise to ${formatCadMinor(recommendedBudgetMinor)}",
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
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val varianceColor = if (netVarianceMinor >= 0L) colors.financeBanked else colors.financeWarn
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .liquidGlassSurface(
                shape = AppTheme.shapes.pill,
                baseColor = colors.bgSurface2.copy(alpha = 0.72f),
                rimColor = colors.borderGlassRim,
            )
            .pillPressFeedback(interaction)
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
                text = "Settle ${formatMonthKeyLabel(previousMonthKey)} · ${formatCadMinor(netVarianceMinor, showPlusSign = true)}",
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
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isRefund = item.isRefundCredit

    TuduMatteCard(
        containerColor = if (isRefund) colors.bgSurfaceLow.copy(alpha = 0.78f) else colors.bgSurfaceLow,
        contentPadding = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isRefund) 0.68f else 1f }
            .pillPressFeedback(interaction, pressedScale = 0.985f)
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
                        tint = if (isRefund) colors.financeSafe else colors.textSecondary,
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
                            if (item.hasSplits) append(" · Split (${item.splits.size})")
                            if (item.isMerged) append(" · Merged")
                        }
                    }
                    BasicText(
                        text = subtitle,
                        style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            val amountText = if (isRefund) {
                "+${formatCadMinor(item.homeAmountMinor)}"
            } else {
                "-${formatCadMinor(item.homeAmountMinor)}"
            }
            val amountColor = if (isRefund) colors.financeSafe else colors.textPrimary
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
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onItemClick: (SpendTransactionItem) -> Unit,
    onRestore: (SpendTransactionItem) -> Unit,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val pillInteraction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.resolve(motion.standardFast),
        label = "excludedDrawerChevron",
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .clip(AppTheme.shapes.pill)
                .background(colors.bgSurfaceLow, AppTheme.shapes.pill)
                .border(1.dp, colors.borderHairline, AppTheme.shapes.pill)
                .pillPressFeedback(pillInteraction, pressedScale = 0.985f)
                .clickable(
                    interactionSource = pillInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggleExpanded,
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Excluded Large Purchases · ${formatCadMinor(totalMinor, includeCurrencyCode = true)} (${items.size})",
                style = AppTheme.typography.labelMd.tabular().copy(color = colors.textSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TuduIcon(
                glyph = TuduIconGlyph.CHEVRON_DOWN,
                tint = colors.textMuted,
                size = 16.dp,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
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
                                    text = "-${formatCadMinor(item.homeAmountMinor)}",
                                    style = AppTheme.typography.labelLg.tabular().copy(color = colors.textSecondary),
                                )
                                TuduChip(
                                    text = "Restore",
                                    style = TuduChipStyle.GLASS_PILL,
                                    onClick = { onRestore(item) },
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
