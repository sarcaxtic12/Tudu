package com.hyder.tudu.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.ActiveTimerMiniBarState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.ConcentricLiquidGlassDock
import com.hyder.tudu.core.designsystem.DockDetent
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduDropdownPill
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTab
import com.hyder.tudu.core.designsystem.TuduTheme
import com.hyder.tudu.core.designsystem.TuduTopUtilityBar
import com.hyder.tudu.core.designsystem.rememberDockScrollCollapseState
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue

private enum class SpendMode(val label: String) {
    LEDGER("Ledger"),
    STATS("Stats"),
}

@Composable
fun TuduApp(
    haptics: AppHaptics? = null,
    initialPolarity: ThemePolarity = ThemePolarity.DARK,
    systemReducedMotion: Boolean = false,
    supportsGlassBlur: Boolean = true,
) {
    var polarity by remember { mutableStateOf(initialPolarity) }
    var highContrast by remember { mutableStateOf(false) }
    var reducedMotion by remember(systemReducedMotion) { mutableStateOf(systemReducedMotion) }
    var reducedTransparency by remember { mutableStateOf(false) }

    var selectedTab by remember { mutableStateOf(TuduTab.TASKS) }
    var spendMode by remember { mutableStateOf(SpendMode.LEDGER) }
    var dockDetent by remember { mutableStateOf(DockDetent.COLLAPSED) }
    var showSettingsTray by remember { mutableStateOf(false) }
    var timerPaused by remember { mutableStateOf(false) }

    val scrollCollapse = rememberDockScrollCollapseState()

    TuduTheme(
        polarity = polarity,
        highContrast = highContrast,
        reducedMotion = reducedMotion,
        reducedTransparency = reducedTransparency,
        supportsGlassBlur = supportsGlassBlur,
    ) {
        val colors = AppTheme.colors
        val activeTimerSample = remember(timerPaused) {
            ActiveTimerMiniBarState(
                blockTitle = "COMP 2804 Assignment",
                formattedTime = "24:16",
                progressFraction = 0.62f,
                isOvertime = false,
                isPaused = timerPaused,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgCanvas)
                .nestedScroll(scrollCollapse.nestedScrollConnection),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                when (selectedTab) {
                    TuduTab.TASKS -> TuduTopUtilityBar(
                        title = "Tasks",
                        subtitle = "Phase 2 Shell · 4/9 complete",
                        onSettingsClick = {
                            haptics?.perform(HapticCue.CONFIRM)
                            showSettingsTray = true
                            dockDetent = DockDetent.HALF
                        },
                        trailingActions = {
                            TuduChip(text = "3 Pinned", style = TuduChipStyle.PRIORITY_PIN)
                        },
                    )
                    TuduTab.FOCUS -> TuduTopUtilityBar(
                        title = "Focus",
                        subtitle = "12:00 – 18:00 (6h)",
                        onSettingsClick = {
                            haptics?.perform(HapticCue.CONFIRM)
                            showSettingsTray = true
                            dockDetent = DockDetent.HALF
                        },
                        trailingActions = {
                            TuduChip(text = "Round-Robin", style = TuduChipStyle.GLASS_PILL)
                        },
                    )
                    TuduTab.SPEND -> TuduTopUtilityBar(
                        title = "Spend",
                        onSettingsClick = {
                            haptics?.perform(HapticCue.CONFIRM)
                            showSettingsTray = true
                            dockDetent = DockDetent.HALF
                        },
                        leadingContent = {
                            TuduSegmentedSwitcher(
                                options = SpendMode.entries,
                                selectedOption = spendMode,
                                onSelect = {
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    spendMode = it
                                },
                                labelFor = { it.label },
                                modifier = Modifier.fillMaxWidth(0.46f),
                            )
                        },
                        trailingActions = {
                            TuduChip(
                                text = "3 Pending",
                                style = TuduChipStyle.GLASS_PILL,
                                dotColor = colors.priorityPin,
                            )
                        },
                    )
                }

                // Lightweight placeholder tab surfaces verifying layout, theming, scroll-collapse, and typography
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = AppTheme.spacing.pageHorizontal,
                        end = AppTheme.spacing.pageHorizontal,
                        top = 12.dp,
                        bottom = 220.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (selectedTab) {
                        TuduTab.TASKS -> {
                            item {
                                TuduMatteCard(accentRailColor = colors.priorityPin) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(
                                            text = "High-Priority Pinned Surface",
                                            style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                                        )
                                        TuduChip(text = "45m", style = TuduChipStyle.PRIORITY_PIN)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    BasicText(
                                        text = "Tab 1 (Tasks) ships in Phase 3. Scroll down to test fast-scroll quick-add collapse above the concentric dock.",
                                        style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                                    )
                                }
                            }
                            items(8) { idx ->
                                TuduMatteCard {
                                    BasicText(
                                        text = "Placeholder Task Row #${idx + 1}",
                                        style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    BasicText(
                                        text = "Est 30m · Offline-first Room 3 + sync_outbox ready",
                                        style = AppTheme.typography.labelMd.copy(color = colors.textMuted),
                                    )
                                }
                            }
                        }
                        TuduTab.FOCUS -> {
                            item {
                                TuduMatteCard(containerColor = colors.bgSurface1) {
                                    BasicText(
                                        text = "24:16",
                                        style = AppTheme.typography.timerHero.tabular().copy(color = colors.textHero),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    BasicText(
                                        text = "WorkSegmenterEngine verified in :shared — full timeline & Live Updates ship in Phase 3.",
                                        style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TuduDropdownPill(
                                            label = "Extend",
                                            options = listOf("+5 min", "+10 min", "+15 min", "Keep Going"),
                                            optionLabel = { it },
                                            onSelect = { haptics?.perform(HapticCue.CONFIRM) },
                                        )
                                        TuduButton(
                                            text = if (timerPaused) "Resume" else "Pause",
                                            style = TuduButtonStyle.PRIMARY_MONOCHROME,
                                            onClick = {
                                                timerPaused = !timerPaused
                                                haptics?.perform(HapticCue.TOGGLE_ON)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        TuduTab.SPEND -> {
                            item {
                                TuduMatteCard(containerColor = colors.bgSurface1) {
                                    BasicText(
                                        text = if (spendMode == SpendMode.LEDGER) "$42.50 CAD" else "+$38.20 Under Budget",
                                        style = AppTheme.typography.displayLg.tabular().copy(color = colors.financeSafe),
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    BasicText(
                                        text = "Integer-cent BudgetEngine & Room 3 90-day cache active. Full Spend Ledger & Stats ship in Phases 3–4.",
                                        style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TuduChip(text = "Safe", dotColor = colors.financeSafe)
                                        TuduChip(text = "Warn", dotColor = colors.financeWarn)
                                        TuduChip(text = "Over", dotColor = colors.financeOver)
                                        TuduChip(text = "Banked", dotColor = colors.financeBanked)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom-anchored unified concentric Liquid Glass dock seated flush into bottom safe area
            ConcentricLiquidGlassDock(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    haptics?.perform(HapticCue.SEGMENT_TICK)
                    selectedTab = tab
                    scrollCollapse.expand()
                    if (dockDetent != DockDetent.COLLAPSED) {
                        dockDetent = DockDetent.COLLAPSED
                        showSettingsTray = false
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
                detent = dockDetent,
                onDetentChange = { next ->
                    dockDetent = next
                    if (next == DockDetent.COLLAPSED) showSettingsTray = false
                },
                scrollCollapseState = scrollCollapse,
                activeTimer = if (selectedTab == TuduTab.TASKS) activeTimerSample else null,
                onToggleTimerPause = {
                    timerPaused = !timerPaused
                    haptics?.perform(if (timerPaused) HapticCue.TOGGLE_OFF else HapticCue.TOGGLE_ON)
                },
                onActiveTimerClick = { selectedTab = TuduTab.FOCUS },
                quickAddPlaceholder = when (selectedTab) {
                    TuduTab.TASKS -> "Add task..."
                    TuduTab.SPEND -> if (spendMode == SpendMode.LEDGER) "Log CAD expense..." else null
                    TuduTab.FOCUS -> null
                },
                onQuickAddClick = {
                    haptics?.perform(HapticCue.GESTURE_THRESHOLD)
                    showSettingsTray = false
                    dockDetent = DockDetent.HALF
                },
                expandedTrayContent = { _ ->
                    if (showSettingsTray) {
                        SettingsAppearanceTray(
                            polarity = polarity,
                            onPolarityChange = { polarity = it },
                            highContrast = highContrast,
                            onHighContrastChange = { highContrast = it },
                            reducedMotion = reducedMotion,
                            onReducedMotionChange = { reducedMotion = it },
                            reducedTransparency = reducedTransparency,
                            onReducedTransparencyChange = { reducedTransparency = it },
                            onClose = {
                                dockDetent = DockDetent.COLLAPSED
                                showSettingsTray = false
                            },
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            BasicText(
                                text = if (selectedTab == TuduTab.TASKS) "Quick Task Tray (Phase 3)" else "Quick CAD Expense Tray (Phase 3)",
                                style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                            )
                            BasicText(
                                text = "Drag the handle up/down for D0/D1/D2 detents or swipe back to test predictive back collapse.",
                                style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                            )
                            TuduButton(
                                text = "Close Tray",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                onClick = { dockDetent = DockDetent.COLLAPSED },
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun SettingsAppearanceTray(
    polarity: ThemePolarity,
    onPolarityChange: (ThemePolarity) -> Unit,
    highContrast: Boolean,
    onHighContrastChange: (Boolean) -> Unit,
    reducedMotion: Boolean,
    onReducedMotionChange: (Boolean) -> Unit,
    reducedTransparency: Boolean,
    onReducedTransparencyChange: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Appearance & Accessibility",
                style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
            )
            TuduButton(
                text = "Done",
                style = TuduButtonStyle.GHOST,
                onClick = onClose,
            )
        }

        TuduSegmentedSwitcher(
            options = ThemePolarity.entries,
            selectedOption = polarity,
            onSelect = onPolarityChange,
            labelFor = {
                when (it) {
                    ThemePolarity.DARK -> "Dark"
                    ThemePolarity.LIGHT -> "Light"
                    ThemePolarity.SYSTEM -> "System"
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        ToggleRow("High Contrast", highContrast, onHighContrastChange)
        ToggleRow("Reduced Motion", reducedMotion, onReducedMotionChange)
        ToggleRow("Reduced Transparency", reducedTransparency, onReducedTransparencyChange)
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.bodyMd.copy(color = AppTheme.colors.textPrimary),
        )
        TuduSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
