package com.hyder.tudu.feature.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduChipFlowRow
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.ScheduleMode

private val DEFAULT_REMINDER_CYCLE = listOf(
    ReminderPreset.OFF,
    ReminderPreset.MINUTES_30_BEFORE,
    ReminderPreset.HOUR_1_BEFORE,
    ReminderPreset.DAY_1_9AM,
)

private val CUTOFF_HOUR_CYCLE = listOf(0, 1, 2, 3, 4, 5, 6)
private val WORK_BLOCK_CYCLE = listOf(25, 30, 45, 60)
private val BREAK_INTERVAL_CYCLE = listOf(5, 10, 15)
private val LATE_START_GRACE_CYCLE = listOf(0, 5, 10, 15)

private fun lateStartPlainLabel(action: LateStartDefaultAction): String = when (action) {
    LateStartDefaultAction.ASK -> "Ask me each time"
    LateStartDefaultAction.SHIFT_WINDOW -> "Push end time back"
    LateStartDefaultAction.TRIM_BREAKS -> "Shorten breaks"
    LateStartDefaultAction.SCALE_BLOCKS -> "Shorten focus blocks"
}

/**
 * Menu Preferences Screen (17_menu_preferences):
 * - Tasks card: Default reminder preset, Auto-order by priority, Archive yesterday at midnight,
 *   Day resets at cutoff hour, Base tags inline manager.
 * - Focus card: Default segmentation, Work block duration, Default break interval,
 *   Late-start grace window & default action.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuPreferencesScreen(
    state: MenuUiState,
    onSelectReminderPreset: (ReminderPreset) -> Unit,
    onToggleAutoOrderByPriority: (Boolean) -> Unit,
    onToggleArchiveYesterday: (Boolean) -> Unit,
    onSelectCutoffHour: (Int) -> Unit,
    onAddBaseTag: (String) -> Unit,
    onRemoveBaseTag: (String) -> Unit,
    onSelectScheduleMode: (ScheduleMode) -> Unit,
    onSelectWorkBlockMinutes: (Int) -> Unit,
    onSelectBreakIntervalMinutes: (Int) -> Unit,
    onSelectLateStartGraceMinutes: (Int) -> Unit,
    onSelectLateStartDefaultAction: (LateStartDefaultAction) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var newTagDraft by remember { mutableStateOf("") }

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onBack,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        MenuSubScreenHeader(
            title = "Preferences",
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 16.dp,
                bottom = 124.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // 1. Tasks Defaults
            item(key = "pref_tasks") {
                TuduGroupedCard(sectionTitle = "Tasks") {
                    TuduSettingsRow(
                        title = "Default reminder",
                        subtitle = "Applied to new dated tasks",
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = DEFAULT_REMINDER_CYCLE.indexOf(state.defaultReminderPreset)
                                    val next = DEFAULT_REMINDER_CYCLE[(idx + 1) % DEFAULT_REMINDER_CYCLE.size]
                                    onSelectReminderPreset(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = state.defaultReminderPreset.label,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Auto-order by priority",
                        subtitle = "High, Medium, then unprioritized",
                        showTopDivider = true,
                        trailing = {
                            TuduSwitch(
                                checked = state.autoOrderByPriority,
                                onCheckedChange = onToggleAutoOrderByPriority,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Archive yesterday at midnight",
                        subtitle = "Move completed items to archive",
                        showTopDivider = true,
                        trailing = {
                            TuduSwitch(
                                checked = state.archiveYesterdayAtMidnight,
                                onCheckedChange = onToggleArchiveYesterday,
                            )
                        },
                    )

                    val cutoffLabel = "${state.logicalDayCutoffHour.coerceIn(0, 12).toString().padStart(2, '0')}:00"
                    TuduSettingsRow(
                        title = "Day resets at",
                        subtitle = "Logical day boundary for tasks and focus",
                        showTopDivider = true,
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = CUTOFF_HOUR_CYCLE.indexOf(state.logicalDayCutoffHour)
                                    val next = CUTOFF_HOUR_CYCLE[(idx + 1) % CUTOFF_HOUR_CYCLE.size]
                                    onSelectCutoffHour(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = cutoffLabel,
                            )
                        },
                    )

                    // Base tags inline manager
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "Base tags",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            BasicText(
                                text = "${state.baseTags.size} active",
                                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                            )
                        }

                        if (state.baseTags.isNotEmpty()) {
                            TuduChipFlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalSpacing = 8.dp,
                                verticalSpacing = 8.dp,
                            ) {
                                state.baseTags.forEach { tag ->
                                    TuduPill(
                                        onClick = { onRemoveBaseTag(tag) },
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.TONAL,
                                        trailingGlyph = TuduIconGlyph.CLOSE,
                                        label = tag,
                                        compactVerticalApron = true,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TuduTextField(
                                value = newTagDraft,
                                onValueChange = { newTagDraft = it },
                                placeholder = "Add base tag...",
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TuduPill(
                                onClick = {
                                    onAddBaseTag(newTagDraft)
                                    newTagDraft = ""
                                },
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.GLASS,
                                label = "Add",
                                enabled = newTagDraft.trim().isNotEmpty(),
                            )
                        }
                    }
                }
            }

            // 2. Focus Defaults
            item(key = "pref_focus") {
                TuduGroupedCard(sectionTitle = "Focus") {
                    val segLabel = if (state.defaultScheduleMode == ScheduleMode.FOCUS) {
                        "Consecutive"
                    } else {
                        "Round-Robin"
                    }
                    TuduSettingsRow(
                        title = "Default segmentation",
                        subtitle = "How queued tasks interleave",
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val next = if (state.defaultScheduleMode == ScheduleMode.ROUND_ROBIN) {
                                        ScheduleMode.FOCUS
                                    } else {
                                        ScheduleMode.ROUND_ROBIN
                                    }
                                    onSelectScheduleMode(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = segLabel,
                            )
                        },
                    )

                    val workBlockLabel = if (state.defaultWorkBlockMinutes == 60) {
                        "1h"
                    } else {
                        "${state.defaultWorkBlockMinutes}m"
                    }
                    TuduSettingsRow(
                        title = "Work block duration",
                        subtitle = "Standard focus segment length",
                        showTopDivider = true,
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = WORK_BLOCK_CYCLE.indexOf(state.defaultWorkBlockMinutes)
                                    val next = WORK_BLOCK_CYCLE[(idx + 1) % WORK_BLOCK_CYCLE.size]
                                    onSelectWorkBlockMinutes(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = workBlockLabel,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Default break interval",
                        subtitle = "Inserted between focus blocks",
                        showTopDivider = true,
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = BREAK_INTERVAL_CYCLE.indexOf(state.defaultBreakMinutes)
                                    val next = BREAK_INTERVAL_CYCLE[(idx + 1) % BREAK_INTERVAL_CYCLE.size]
                                    onSelectBreakIntervalMinutes(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = "${state.defaultBreakMinutes}m",
                            )
                        },
                    )

                    val graceLabel = if (state.lateStartSilentThresholdMinutes == 0) {
                        "Always ask"
                    } else {
                        "${state.lateStartSilentThresholdMinutes}m"
                    }
                    TuduSettingsRow(
                        title = "Late-start grace window",
                        subtitle = "Wait before prompting to adjust the timeline",
                        showTopDivider = true,
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = LATE_START_GRACE_CYCLE.indexOf(state.lateStartSilentThresholdMinutes)
                                    val next = LATE_START_GRACE_CYCLE[(idx + 1) % LATE_START_GRACE_CYCLE.size]
                                    onSelectLateStartGraceMinutes(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = graceLabel,
                            )
                        },
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicText(
                            text = "When a block starts late",
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        TuduDropdown(
                            selected = state.lateStartDefaultAction,
                            options = LateStartDefaultAction.entries,
                            optionLabel = ::lateStartPlainLabel,
                            onSelect = { chosen ->
                                if (chosen != null) onSelectLateStartDefaultAction(chosen)
                            },
                            fillWidth = true,
                        )
                    }
                }
            }
        }
    }
}
