package com.hyder.tudu.feature.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.pillPressFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.Temporal

private enum class BudgetModeOption(val wire: String, val label: String) {
    WEEKLY("WEEKLY", "Weekly"),
    MONTHLY("MONTHLY", "Monthly"),
}

private val DAY_PILL_LABELS = listOf("S", "M", "T", "W", "T", "F", "S")

/**
 * Bottom-anchored Liquid Glass sheet for customizing the operating budget & independent
 * per-month Active Days mask (`bit 0 = Sun .. bit 6 = Sat`).
 */
@Composable
fun BudgetCustomizationSheet(
    monthKey: String,
    currentBudgetMinor: Long,
    currentActiveDaysMask: Int,
    currentModeWire: String,
    isOverrun: Boolean,
    overrunMinor: Long,
    recommendedBudgetMinor: Long,
    budgetLocked: Boolean,
    onSave: (budgetMinor: Long, activeDaysMask: Int, modeWire: String) -> Unit,
    onRaiseToRecommended: () -> Unit,
    onLockBudget: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    var selectedMode by remember(monthKey, currentModeWire) {
        mutableStateOf(
            if (currentModeWire.equals("WEEKLY", ignoreCase = true)) {
                BudgetModeOption.WEEKLY
            } else {
                BudgetModeOption.MONTHLY
            },
        )
    }
    var budgetInput by remember(monthKey, currentBudgetMinor) {
        mutableStateOf(if (currentBudgetMinor > 0L) formatMinorAsInputString(currentBudgetMinor) else "")
    }
    var activeDaysMask by remember(monthKey, currentActiveDaysMask) {
        mutableStateOf(if (currentActiveDaysMask == 0) Temporal.ACTIVE_DAYS_MON_FRI else currentActiveDaysMask)
    }

    val parsedBudgetMinor = remember(budgetInput) { parseCadToMinor(budgetInput) }
    val monthDays = remember(monthKey) { Temporal.daysInMonth(monthKey) }
    val activeDayCount = remember(monthDays, activeDaysMask) {
        monthDays.count { Temporal.isDayActive(it, activeDaysMask) }.coerceAtLeast(1)
    }
    val previewDailyBaseMinor = (parsedBudgetMinor ?: 0L) / activeDayCount.toLong()
    val canSave = parsedBudgetMinor != null && parsedBudgetMinor >= 0L && activeDaysMask != 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetTop,
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.4f), CircleShape),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Budget · ${formatMonthKeyLabel(monthKey)}",
                        style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Rollover pace & active days apply to $monthKey only",
                        style = AppTheme.typography.labelMd.copy(color = colors.textMuted),
                    )
                }
                TuduButton(
                    text = "Close",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Weekly | Monthly Segmented Switcher
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "CADENCE MODE",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduSegmentedSwitcher(
                        options = BudgetModeOption.entries,
                        selectedOption = selectedMode,
                        onSelect = { selectedMode = it },
                        labelFor = { it.label },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // CAD Amount Input + Exact Daily Split Preview
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "MONTHLY OPERATING BUDGET (CAD)",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduTextField(
                        value = budgetInput,
                        onValueChange = { next ->
                            if (next.length <= 12 && next.all { it.isDigit() || it == '.' || it == ',' || it == '$' }) {
                                budgetInput = next
                            }
                        },
                        placeholder = "e.g. 600.00",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        trailingContent = {
                            BasicText(
                                text = "CAD",
                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            )
                        },
                    )
                    if (parsedBudgetMinor != null && parsedBudgetMinor > 0L) {
                        BasicText(
                            text = "Base daily split: ${formatCadMinor(previewDailyBaseMinor)} / day across $activeDayCount active days in ${formatMonthKeyLabel(monthKey)}",
                            style = AppTheme.typography.labelMd.tabular().copy(color = colors.financeSafe),
                        )
                    }
                }

                // Independent Per-Month Active Days Selector (bit 0 = Sun .. bit 6 = Sat)
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "Active Spending Days",
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        BasicText(
                            text = formatActiveDaysSummary(activeDaysMask),
                            style = AppTheme.typography.labelSm.copy(color = colors.accentPrimary),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    BasicText(
                        text = "Applies to $monthKey only — other months keep their own active days.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DAY_PILL_LABELS.forEachIndexed { bitIndex, label ->
                            val bit = 1 shl bitIndex
                            val isActive = (activeDaysMask and bit) != 0
                            val interaction = remember(bitIndex) { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) colors.primaryAction else colors.bgSurface2,
                                        CircleShape,
                                    )
                                    .border(
                                        1.dp,
                                        if (isActive) colors.primaryAction else colors.borderHairline,
                                        CircleShape,
                                    )
                                    .pillPressFeedback(interaction)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        role = Role.Checkbox,
                                        onClick = {
                                            val candidate = activeDaysMask xor bit
                                            if (candidate != 0) {
                                                activeDaysMask = candidate
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = label,
                                    style = AppTheme.typography.labelMd.copy(
                                        color = if (isActive) colors.onPrimaryAction else colors.textSecondary,
                                    ),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TuduChip(
                            text = "Mon–Fri",
                            style = if (activeDaysMask == Temporal.ACTIVE_DAYS_MON_FRI) {
                                TuduChipStyle.GLASS_PILL
                            } else {
                                TuduChipStyle.NEUTRAL
                            },
                            onClick = { activeDaysMask = Temporal.ACTIVE_DAYS_MON_FRI },
                        )
                        TuduChip(
                            text = "Every Day",
                            style = if (activeDaysMask == Temporal.ACTIVE_DAYS_ALL) {
                                TuduChipStyle.GLASS_PILL
                            } else {
                                TuduChipStyle.NEUTRAL
                            },
                            onClick = { activeDaysMask = Temporal.ACTIVE_DAYS_ALL },
                        )
                    }
                }

                // Calm Overrun Actions (only when month is in overrun)
                if (isOverrun && currentBudgetMinor > 0L) {
                    TuduMatteCard(
                        containerColor = colors.bgSurfaceLow,
                        accentRailColor = colors.financeWarn,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TuduIcon(glyph = TuduIconGlyph.INFO, tint = colors.financeWarn, size = 16.dp)
                            BasicText(
                                text = if (budgetLocked) {
                                    "Budget locked · Over by ${formatCadMinor(overrunMinor)}"
                                } else {
                                    "Overrun by ${formatCadMinor(overrunMinor)}"
                                },
                                style = AppTheme.typography.titleMd.tabular().copy(color = colors.textPrimary),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = "Raise to ${formatCadMinor(recommendedBudgetMinor)} to restore normal daily splits for the rest of ${formatMonthKeyLabel(monthKey)}, or keep the cap locked.",
                            style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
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
                            if (!budgetLocked) {
                                TuduButton(
                                    text = "Lock Budget",
                                    style = TuduButtonStyle.GHOST,
                                    onClick = onLockBudget,
                                )
                            }
                        }
                    }
                }
            }

            TuduButton(
                text = "Save ${formatMonthKeyLabel(monthKey)} Budget",
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                enabled = canSave,
                onClick = {
                    val minor = parsedBudgetMinor
                    if (minor != null) {
                        onSave(minor, activeDaysMask, selectedMode.wire)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Bottom-anchored Liquid Glass sheet for Month-End Settlement:
 * lets the user calmly split a month-end surplus between Next Month Rollover and Annual Banked Savings (YTD),
 * or handle a month-end deficit cleanly.
 */
@Composable
fun MonthEndSettlementSheet(
    monthKey: String,
    budgetMinor: Long,
    operatingSpendMinor: Long,
    netVarianceMinor: Long,
    currentBankedYtdMinor: Long,
    onConfirmSettle: (rolloverMinor: Long, bankedMinor: Long) -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    val isSurplus = netVarianceMinor >= 0L
    var bankedInput by remember(monthKey, netVarianceMinor) {
        mutableStateOf(
            if (isSurplus && netVarianceMinor > 0L) formatMinorAsInputString(netVarianceMinor) else "0.00",
        )
    }
    var carryDeficitForward by remember(monthKey, netVarianceMinor) { mutableStateOf(false) }

    val clampedBankedMinor = if (isSurplus) {
        (parseCadToMinor(bankedInput) ?: 0L).coerceIn(0L, netVarianceMinor)
    } else {
        0L
    }
    val rolloverMinor = if (isSurplus) {
        netVarianceMinor - clampedBankedMinor
    } else {
        if (carryDeficitForward) netVarianceMinor else 0L
    }
    val projectedBankedYtd = currentBankedYtdMinor + clampedBankedMinor

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetTop,
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.4f), CircleShape),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Settle ${formatMonthKeyLabel(monthKey)}",
                        style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Choose how to close out last month's variance",
                        style = AppTheme.typography.labelMd.copy(color = colors.textMuted),
                    )
                }
                TuduButton(
                    text = "Later",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Summary Card
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = if (isSurplus) "MONTH-END SURPLUS" else "MONTH-END DEFICIT",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        TuduIcon(
                            glyph = TuduIconGlyph.SAVINGS,
                            tint = if (isSurplus) colors.financeBanked else colors.financeWarn,
                            size = 18.dp,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    BasicText(
                        text = formatCadMinor(netVarianceMinor, includeCurrencyCode = true, showPlusSign = true),
                        style = AppTheme.typography.displayLg.tabular().copy(
                            color = if (isSurplus) colors.financeBanked else colors.financeOver,
                        ),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    BasicText(
                        text = "Spent ${formatCadMinor(operatingSpendMinor)} of ${formatCadMinor(budgetMinor)} operating budget",
                        style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                    )
                }

                if (isSurplus) {
                    // Surplus Split Controls
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(
                            text = "ALLOCATE SURPLUS",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TuduChip(
                                text = "100% Bank",
                                style = if (clampedBankedMinor == netVarianceMinor) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { bankedInput = formatMinorAsInputString(netVarianceMinor) },
                            )
                            TuduChip(
                                text = "50 / 50",
                                style = if (netVarianceMinor > 0L && clampedBankedMinor == netVarianceMinor / 2L) {
                                    TuduChipStyle.GLASS_PILL
                                } else {
                                    TuduChipStyle.NEUTRAL
                                },
                                onClick = { bankedInput = formatMinorAsInputString(netVarianceMinor / 2L) },
                            )
                            TuduChip(
                                text = "100% Rollover",
                                style = if (clampedBankedMinor == 0L) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { bankedInput = "0.00" },
                            )
                        }

                        TuduTextField(
                            value = bankedInput,
                            onValueChange = { next ->
                                if (next.length <= 12 && next.all { it.isDigit() || it == '.' || it == ',' }) {
                                    bankedInput = next
                                }
                            },
                            placeholder = "Bank to Annual Savings (CAD)",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            trailingContent = {
                                BasicText(
                                    text = "BANK",
                                    style = AppTheme.typography.labelSm.copy(color = colors.financeBanked),
                                )
                            },
                        )
                    }
                } else {
                    // Deficit Handling Controls
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(
                            text = "DEFICIT OPTION",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TuduChip(
                                text = "Start Fresh ($0.00)",
                                style = if (!carryDeficitForward) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { carryDeficitForward = false },
                            )
                            TuduChip(
                                text = "Carry ${formatCadMinor(netVarianceMinor)}",
                                style = if (carryDeficitForward) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { carryDeficitForward = true },
                            )
                        }
                    }
                }

                // Live Tabular Preview Card
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    SettlementPreviewRow(
                        label = "Roll into next month",
                        value = formatCadMinor(rolloverMinor, includeCurrencyCode = true, showPlusSign = true),
                        valueColor = if (rolloverMinor >= 0L) colors.financeSafe else colors.financeOver,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SettlementPreviewRow(
                        label = "Bank to Annual Savings",
                        value = formatCadMinor(clampedBankedMinor, includeCurrencyCode = true, showPlusSign = true),
                        valueColor = colors.financeBanked,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettlementPreviewRow(
                        label = "Projected Banked YTD",
                        value = formatCadMinor(projectedBankedYtd, includeCurrencyCode = true),
                        valueColor = colors.textPrimary,
                    )
                }
            }

            TuduButton(
                text = "Settle ${formatMonthKeyLabel(monthKey)}",
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                leadingGlyph = TuduIconGlyph.CHECK,
                onClick = { onConfirmSettle(rolloverMinor, clampedBankedMinor) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SettlementPreviewRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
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
            style = AppTheme.typography.labelLg.tabular().copy(color = valueColor),
        )
    }
}
