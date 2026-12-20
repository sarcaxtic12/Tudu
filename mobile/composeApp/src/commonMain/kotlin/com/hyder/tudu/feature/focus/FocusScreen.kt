package com.hyder.tudu.feature.focus

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.app.SharedDropdownState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduModeTogglePill
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduTopUtilityBar
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.DailySessionSummary
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.BlockStatus
import com.hyder.tudu.shared.BreakOverride
import com.hyder.tudu.shared.EarlyCompletionResolution
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LateStartResolution
import com.hyder.tudu.shared.LongPauseResolution
import com.hyder.tudu.shared.OverflowResolution
import com.hyder.tudu.shared.ScheduleMode
import com.hyder.tudu.shared.ScheduledBlock
import com.hyder.tudu.shared.SegmentKind
import com.hyder.tudu.shared.SegmenterPrompt
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.WorkSegmenterEngine
import kotlin.math.abs

private val FOCUS_BLOCK_DURATION_OPTIONS: List<Int> = listOf(15, 25, 30, 45, 60, 90)

private enum class BreakOverrideChoice(val label: String, val override: BreakOverride) {
    MIN_5("5 min", BreakOverride.Minutes(5)),
    MIN_10("10 min", BreakOverride.Minutes(10)),
    MIN_15("15 min", BreakOverride.Minutes(15)),
    SKIP("Skip break", BreakOverride.Skip),
}

/**
 * Tab 2 — Focus / Work Segmenter Screen modeled on Stitch's `tudu_focus/code.html`.
 */
@Composable
fun FocusScreen(
    state: FocusUiState,
    openTasksFromTab1: List<TaskItem>,
    haptics: AppHaptics?,
    onOpenSettings: () -> Unit,
    onToggleMode: () -> Unit,
    onOpenWindowEditor: () -> Unit,
    onCloseWindowEditor: () -> Unit,
    onSaveWindow: (Int, Int, Int) -> Unit,
    onStartSession: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onDoneEarly: () -> Unit,
    onCompleteOvertimeBlock: () -> Unit,
    onResolveOverflow: (OverflowResolution) -> Unit,
    onResolveLateStart: (LateStartResolution) -> Unit,
    onResolveLongPause: (LongPauseResolution) -> Unit,
    onResolveEarlyCompletion: (EarlyCompletionResolution) -> Unit,
    onEditBreak: (String?) -> Unit,
    onOverrideBreak: (String, BreakOverride) -> Unit,
    onEditWorkBlock: (String?) -> Unit,
    onResizeWorkBlock: (String, Int) -> Unit,
    onMoveWorkBlock: (String, Int) -> Unit,
    onOpenPullTasks: () -> Unit,
    onClosePullTasks: () -> Unit,
    onPullTask: (TaskItem) -> Unit,
    onPullAllPinned: (List<TaskItem>) -> Unit,
    onConfirmCompleteLinkedTask: () -> Unit,
    onDismissLinkedTaskOffer: () -> Unit,
    onOpenDailySummary: () -> Unit,
    onDismissDailySummary: () -> Unit,
    modifier: Modifier = Modifier,
    sharedDropdownState: SharedDropdownState = SharedDropdownState(),
    onSelectSharedDuration: (Int?) -> Unit = {},
) {
    val colors = AppTheme.colors
    val window = state.session.config.window
    val windowLabel = "${TaskLifecycleEngine.formatMinuteOfDay(window.startMinuteOfDay)} – ${TaskLifecycleEngine.formatMinuteOfDay(window.endMinuteOfDay)} (${TaskLifecycleEngine.formatDurationCompact(window.durationMinutes * 60L)})"
    val modeLabel = if (state.session.config.mode == ScheduleMode.ROUND_ROBIN) "Round-Robin" else "Focus Mode"
    val pinnedCandidates = remember(openTasksFromTab1) { openTasksFromTab1.filter { it.isPinned } }
    val upcomingWorkIds = remember(state.session.blocks) {
        state.session.blocks.filter { it.kind == SegmentKind.WORK && it.status == BlockStatus.UPCOMING }.map { it.id }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Utility Bar matching tudu_focus/code.html
            TuduTopUtilityBar(
                title = "Focus",
                onSettingsClick = onOpenSettings,
                leadingContent = {
                    Column(
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenWindowEditor,
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        BasicText(
                            text = "Focus",
                            style = AppTheme.typography.headlineLg.copy(color = colors.textHero),
                        )
                        BasicText(
                            text = windowLabel,
                            style = AppTheme.typography.labelMd.tabular().copy(color = colors.textSecondary),
                        )
                    }
                },
                trailingActions = {
                    TuduModeTogglePill(
                        valueLabel = modeLabel,
                        onToggle = onToggleMode,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                        contentDescription = "Switch schedule mode: $modeLabel",
                    )
                },
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = AppTheme.spacing.pageHorizontal,
                    end = AppTheme.spacing.pageHorizontal,
                    top = 12.dp,
                    bottom = 240.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Active Session Hero Card
                item(key = "hero_card") {
                    FocusHeroCard(
                        state = state,
                        haptics = haptics,
                        onStartSession = onStartSession,
                        onTogglePauseResume = onTogglePauseResume,
                        onDoneEarly = onDoneEarly,
                        onCompleteOvertimeBlock = onCompleteOvertimeBlock,
                        onPullTasks = onOpenPullTasks,
                    )
                }

                // Dynamic Schedule Intelligence Prompt Cards (non-forceful)
                when (val prompt = state.session.activePrompt) {
                    is SegmenterPrompt.Overflow -> item(key = "prompt_overflow") {
                        ScheduleDecisionBanner(
                            title = "Schedule exceeds window by ${prompt.overflowMinutes}m",
                            subtitle = "Projected finish is ${TaskLifecycleEngine.formatMinuteOfDay(state.session.projectedEndMinuteOfDay)}. Choose how to fit today:",
                            actions = listOf(
                                "Extend End" to { onResolveOverflow(OverflowResolution.EXTEND_END) },
                                "Scale Down" to { onResolveOverflow(OverflowResolution.SCALE_DOWN) },
                                "Defer Low-Prio" to { onResolveOverflow(OverflowResolution.DEFER) },
                            ),
                        )
                    }
                    is SegmenterPrompt.LateStart -> item(key = "prompt_late_start") {
                        ScheduleDecisionBanner(
                            title = "Starting ${prompt.lateMinutes}m after ${TaskLifecycleEngine.formatMinuteOfDay(window.startMinuteOfDay)}",
                            subtitle = "Beyond your ${state.session.config.lateStartSilentThresholdMinutes}m grace window:",
                            actions = listOf(
                                "Cut Breaks" to { onResolveLateStart(LateStartResolution.TRIM_BREAKS) },
                                "Push End Time" to { onResolveLateStart(LateStartResolution.SHIFT_WINDOW) },
                                "Trim Tasks" to { onResolveLateStart(LateStartResolution.SCALE_BLOCKS) },
                            ),
                        )
                    }
                    is SegmenterPrompt.LongPause -> item(key = "prompt_long_pause") {
                        val pauseMin = ((prompt.pauseDurationSec + 59L) / 60L).coerceAtLeast(1L)
                        ScheduleDecisionBanner(
                            title = "Paused for ${pauseMin}m",
                            subtitle = "Adjust remaining timeline blocks:",
                            actions = listOf(
                                "Shift Schedule" to { onResolveLongPause(LongPauseResolution.SHIFT_SCHEDULE) },
                                "Trim Breaks" to { onResolveLongPause(LongPauseResolution.TRIM_BREAKS) },
                            ),
                        )
                    }
                    is SegmenterPrompt.EarlyCompletion -> item(key = "prompt_early") {
                        val reclaimedLabel = TaskLifecycleEngine.formatDurationCompact(prompt.reclaimedSec)
                        ScheduleDecisionBanner(
                            title = "Finished $reclaimedLabel early",
                            subtitle = "Reclaim saved time:",
                            actions = listOf(
                                "Bank Buffer" to { onResolveEarlyCompletion(EarlyCompletionResolution.BANK_BUFFER) },
                                "Start Next Early" to { onResolveEarlyCompletion(EarlyCompletionResolution.START_NEXT_EARLY) },
                                "Pull from Tasks" to {
                                    onResolveEarlyCompletion(EarlyCompletionResolution.KEEP_SCHEDULE)
                                    onOpenPullTasks()
                                },
                                "Keep Schedule" to { onResolveEarlyCompletion(EarlyCompletionResolution.KEEP_SCHEDULE) },
                            ),
                        )
                    }
                    else -> Unit
                }

                // Linked Tab 1 Task Completion Offer
                state.linkedTaskCompletionOffer?.let { offer ->
                    item(key = "linked_task_offer") {
                        TuduMatteCard(
                            containerColor = colors.bgSurface1,
                            accentRailColor = colors.financeSafe,
                        ) {
                            BasicText(
                                text = "Finished all scheduled blocks for \"${offer.taskTitle}\"",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TuduButton(
                                    text = "Mark Done in Tasks",
                                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                                    leadingGlyph = TuduIconGlyph.CHECK,
                                    onClick = onConfirmCompleteLinkedTask,
                                )
                                TuduButton(
                                    text = "Keep Open",
                                    style = TuduButtonStyle.GHOST,
                                    onClick = onDismissLinkedTaskOffer,
                                )
                            }
                        }
                    }
                }

                // Break Bank & Summary quick strip when available
                if (state.session.bankedBufferSec > 0L || state.dailySummary.hasData) {
                    item(key = "session_meta_strip") {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.session.bankedBufferSec > 0L) {
                                TuduChip(
                                    text = "Break Bank +${TaskLifecycleEngine.formatDurationCompact(state.session.bankedBufferSec)}",
                                    style = TuduChipStyle.GLASS_PILL,
                                    dotColor = colors.financeSafe,
                                )
                            }
                            if (state.dailySummary.hasData) {
                                TuduChip(
                                    text = "Today: ${TaskLifecycleEngine.formatDurationCompact(state.dailySummary.totalActiveFocusSec)} focus",
                                    style = TuduChipStyle.GLASS_PILL,
                                    onClick = onOpenDailySummary,
                                )
                            }
                        }
                    }
                }

                // Daily Session Summary Card when completed or requested
                if (state.showDailySummary && state.dailySummary.hasData) {
                    item(key = "daily_summary_card") {
                        DailySessionSummaryCard(
                            summary = state.dailySummary,
                            onDismiss = onDismissDailySummary,
                        )
                    }
                }

                // Interleaved Segmented Timeline
                if (state.session.blocks.isNotEmpty()) {
                    item(key = "timeline_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "TIMELINE",
                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            )
                            BasicText(
                                text = "Ends ${TaskLifecycleEngine.formatMinuteOfDay(state.session.projectedEndMinuteOfDay)}",
                                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                            )
                        }
                    }

                    items(state.session.blocks, key = { it.id }) { block ->
                        if (block.kind == SegmentKind.BREAK) {
                            BreakConnectorTimelineRow(
                                block = block,
                                isEditing = state.editingBreakBlockId == block.id,
                                onToggleEdit = {
                                    if (block.status == BlockStatus.UPCOMING) {
                                        haptics?.perform(HapticCue.SEGMENT_TICK)
                                        onEditBreak(block.id)
                                    }
                                },
                                onSelectOverride = { override ->
                                    haptics?.perform(HapticCue.CONFIRM)
                                    onOverrideBreak(block.id, override)
                                },
                            )
                        } else {
                            val upcomingIdx = upcomingWorkIds.indexOf(block.id)
                            WorkBlockTimelineRow(
                                block = block,
                                isEditing = state.editingWorkBlockId == block.id,
                                canMoveUp = upcomingIdx > 0,
                                canMoveDown = upcomingIdx in 0 until upcomingWorkIds.lastIndex,
                                onToggleEdit = {
                                    if (block.status == BlockStatus.UPCOMING) {
                                        onEditWorkBlock(block.id)
                                    }
                                },
                                onResize = { newMin ->
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    onSelectSharedDuration(newMin)
                                    onResizeWorkBlock(block.id, newMin)
                                },
                                onMoveUp = {
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    onMoveWorkBlock(block.id, -1)
                                },
                                onMoveDown = {
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    onMoveWorkBlock(block.id, 1)
                                },
                            )
                        }
                    }
                }

                // Quiet Footer Pill: Pull from Tasks (N pinned)
                item(key = "pull_from_tasks_pill") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val pullLabel = if (pinnedCandidates.isNotEmpty()) {
                            "Pull from Tasks (${pinnedCandidates.size} pinned)"
                        } else {
                            "Pull from Tasks (${openTasksFromTab1.size} open)"
                        }
                        TuduPill(
                            onClick = onOpenPullTasks,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.TONAL,
                            leadingGlyph = TuduIconGlyph.PLUS,
                            label = pullLabel,
                        )
                    }
                }
            }
        }

        // Work Window & Default Break Editor Sheet
        if (state.showWindowEditor) {
            WorkWindowEditorSheet(
                initialStartMinute = window.startMinuteOfDay,
                initialEndMinute = window.endMinuteOfDay,
                initialBreakMinutes = state.session.config.defaultBreakMinutes,
                onSave = onSaveWindow,
                onDismiss = onCloseWindowEditor,
            )
        }

        // Pull Tasks Picker Sheet
        if (state.showPullTasksSheet) {
            val sharedDurMin = sharedDropdownState.durationMinutes
            PullTasksPickerSheet(
                openTasks = openTasksFromTab1,
                queuedTaskIds = state.queuedTasks.map { it.taskId }.toSet(),
                selectedSharedDurationMinutes = sharedDurMin,
                onSelectSharedDuration = onSelectSharedDuration,
                onPullSingle = { task ->
                    val adjusted = if (sharedDurMin != null && task.estimatedSec == null) {
                        task.copy(estimatedSec = sharedDurMin * 60)
                    } else {
                        task
                    }
                    onPullTask(adjusted)
                },
                onPullAllPinned = {
                    val adjusted = pinnedCandidates.map { task ->
                        if (sharedDurMin != null && task.estimatedSec == null) {
                            task.copy(estimatedSec = sharedDurMin * 60)
                        } else {
                            task
                        }
                    }
                    onPullAllPinned(adjusted)
                },
                onDismiss = onClosePullTasks,
            )
        }
    }
}

@Composable
private fun FocusHeroCard(
    state: FocusUiState,
    haptics: AppHaptics?,
    onStartSession: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onDoneEarly: () -> Unit,
    onCompleteOvertimeBlock: () -> Unit,
    onPullTasks: () -> Unit,
) {
    val colors = AppTheme.colors
    val active = state.activeBlock
    val workBlocks = state.session.blocks.filter { it.kind == SegmentKind.WORK }
    val activeWorkOrdinal = active?.let { b ->
        val idx = workBlocks.indexOfFirst { it.id == b.id }
        if (idx >= 0) idx + 1 else null
    }

    TuduMatteCard(
        containerColor = colors.bgSurfaceLow,
        contentPadding = AppTheme.spacing.cardPaddingLarge,
    ) {
        if (active == null) {
            val nextUpcoming = state.session.blocks.firstOrNull { it.status == BlockStatus.UPCOMING }
            if (nextUpcoming == null) {
                BasicText(
                    text = "No Focus Blocks Scheduled",
                    style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(6.dp))
                BasicText(
                    text = "Pull pinned or estimated tasks from Tab 1 to build an interleaved Round-Robin or Focus schedule.",
                    style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                )
                Spacer(modifier = Modifier.height(14.dp))
                TuduButton(
                    text = "Pull Tasks from Tab 1",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    leadingGlyph = TuduIconGlyph.PLUS,
                    onClick = onPullTasks,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Ready · ${workBlocks.size} work blocks",
                        style = AppTheme.typography.labelMd.tabular().copy(color = colors.textSecondary),
                    )
                    TuduChip(
                        text = "${nextUpcoming.plannedMinutes}m",
                        style = TuduChipStyle.NEUTRAL,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                BasicText(
                    text = TaskLifecycleEngine.formatTimerClock(nextUpcoming.plannedSec),
                    style = AppTheme.typography.timerHero.tabular().copy(color = colors.textHero),
                )
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = nextUpcoming.title,
                    style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(16.dp))
                TuduButton(
                    text = "Start Session",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    leadingGlyph = TuduIconGlyph.PLAY,
                    onClick = {
                        haptics?.perform(HapticCue.CONFIRM)
                        onStartSession()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val isOvertime = active.status == BlockStatus.OVERTIME || active.overtimeSec > 0L
            val isPaused = active.status == BlockStatus.PAUSED
            val clockText = if (isOvertime) {
                TaskLifecycleEngine.formatTimerClock(active.overtimeSec, isOvertime = true)
            } else {
                TaskLifecycleEngine.formatTimerClock(active.remainingSec, isOvertime = false)
            }
            val progress = if (active.plannedSec > 0L) {
                (active.actualActiveSec.toFloat() / active.plannedSec.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val badge = when {
                    active.kind == SegmentKind.BREAK -> "Break"
                    activeWorkOrdinal != null -> "Block $activeWorkOrdinal of ${workBlocks.size}"
                    else -> "Active Block"
                }
                BasicText(
                    text = if (isPaused) "$badge · Paused" else if (isOvertime) "$badge · Overtime" else badge,
                    style = AppTheme.typography.labelMd.tabular().copy(
                        color = if (isOvertime) colors.financeWarn else colors.textSecondary,
                    ),
                )
                TuduChip(
                    text = "${active.plannedMinutes}m",
                    style = if (isOvertime) TuduChipStyle.PRIORITY_PIN else TuduChipStyle.NEUTRAL,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            BasicText(
                text = clockText,
                style = AppTheme.typography.timerHero.tabular().copy(
                    color = if (isOvertime) colors.financeWarn else colors.textHero,
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                text = active.title,
                style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.bgSurface3, CircleShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            if (isOvertime) colors.financeWarn else colors.timerActive,
                            CircleShape,
                        ),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TuduButton(
                    text = if (isPaused) "Resume" else "Pause",
                    style = TuduButtonStyle.SECONDARY_GLASS,
                    leadingGlyph = if (isPaused) TuduIconGlyph.PLAY else TuduIconGlyph.PAUSE,
                    onClick = {
                        haptics?.perform(if (isPaused) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                        onTogglePauseResume()
                    },
                    modifier = Modifier.weight(1f),
                )
                TuduButton(
                    text = if (isOvertime) "Finish Block" else "Done Early",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    leadingGlyph = TuduIconGlyph.CHECK,
                    onClick = {
                        haptics?.perform(HapticCue.CONFIRM)
                        if (isOvertime) onCompleteOvertimeBlock() else onDoneEarly()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ScheduleDecisionBanner(
    title: String,
    subtitle: String,
    actions: List<Pair<String, () -> Unit>>,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        containerColor = colors.bgSurface1,
        accentRailColor = colors.financeWarn,
    ) {
        BasicText(
            text = title,
            style = AppTheme.typography.titleMd.tabular().copy(color = colors.textPrimary),
        )
        Spacer(modifier = Modifier.height(4.dp))
        BasicText(
            text = subtitle,
            style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEachIndexed { idx, (label, onClick) ->
                TuduPill(
                    onClick = onClick,
                    size = TuduPillSize.SM,
                    variant = if (idx == 0) TuduPillVariant.GLASS else TuduPillVariant.TONAL,
                    label = label,
                )
            }
        }
    }
}

@Composable
private fun WorkBlockTimelineRow(
    block: ScheduledBlock,
    isEditing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleEdit: () -> Unit,
    onResize: (Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val colors = AppTheme.colors
    val isActive = block.status == BlockStatus.ACTIVE || block.status == BlockStatus.PAUSED || block.status == BlockStatus.OVERTIME
    val isCompleted = block.status == BlockStatus.COMPLETED
    val isSkipped = block.status == BlockStatus.SKIPPED
    val minHeightDp = WorkSegmenterEngine.computeWorkBlockHeightDp(block.plannedMinutes).dp

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        // Left 48dp tabular timestamp gutter
        BasicText(
            text = TaskLifecycleEngine.formatMinuteOfDay(block.startMinuteOfDay),
            style = AppTheme.typography.labelSm.tabular().copy(
                color = if (isActive) colors.textHero else colors.textMuted,
            ),
            modifier = Modifier.width(AppTheme.spacing.timelineGutter).padding(top = 14.dp, end = 8.dp),
        )

        // Vertical rail + status dot + Work Block Card
        Box(
            modifier = Modifier
                .weight(1f)
                .drawBehind {
                    val railX = 6.dp.toPx()
                    drawLine(
                        color = colors.borderHairline,
                        start = Offset(railX, 0f),
                        end = Offset(railX, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                .padding(start = 18.dp),
        ) {
            // Status node anchored on the rail
            Box(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            block.status == BlockStatus.OVERTIME -> colors.financeWarn
                            isActive -> colors.textHero
                            isCompleted -> colors.textMuted
                            else -> colors.bgCanvas
                        },
                        CircleShape,
                    )
                    .border(
                        1.5.dp,
                        when {
                            block.status == BlockStatus.OVERTIME -> colors.financeWarn
                            isActive -> colors.textHero
                            else -> colors.textMuted.copy(alpha = 0.6f)
                        },
                        CircleShape,
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp)
                    .defaultMinSize(minHeight = minHeightDp)
                    .clip(AppTheme.shapes.card)
                    .background(
                        when {
                            isActive -> colors.bgSurface1
                            isCompleted || isSkipped -> colors.bgSurfaceLow.copy(alpha = 0.55f)
                            else -> colors.bgSurfaceLow
                        },
                        AppTheme.shapes.card,
                    )
                    .border(
                        1.dp,
                        when {
                            block.status == BlockStatus.OVERTIME -> colors.financeWarn.copy(alpha = 0.45f)
                            isActive -> colors.borderGlassRim
                            else -> colors.borderHairline
                        },
                        AppTheme.shapes.card,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = block.status == BlockStatus.UPCOMING,
                        onClick = onToggleEdit,
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            isCompleted -> TuduIcon(glyph = TuduIconGlyph.CHECK, tint = colors.textMuted, size = 15.dp)
                            block.status == BlockStatus.UPCOMING -> TuduIcon(glyph = TuduIconGlyph.DRAG_HANDLE, tint = colors.textMuted, size = 15.dp)
                            else -> Unit
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = block.title,
                                style = AppTheme.typography.titleMd.copy(
                                    color = if (isCompleted || isSkipped) colors.textMuted else if (isActive) colors.textHero else colors.textPrimary,
                                    textDecoration = if (isCompleted || isSkipped) TextDecoration.LineThrough else TextDecoration.None,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = when {
                                block.status == BlockStatus.OVERTIME -> "Overtime · ${TaskLifecycleEngine.formatTimerClock(block.overtimeSec, isOvertime = true)}"
                                block.status == BlockStatus.PAUSED -> "Paused · ${TaskLifecycleEngine.formatTimerClock(block.remainingSec)} left"
                                block.status == BlockStatus.ACTIVE -> "Active · ${TaskLifecycleEngine.formatTimerClock(block.remainingSec)} left"
                                isSkipped -> "Skipped"
                                isCompleted -> "Done · ${TaskLifecycleEngine.formatDurationCompact(block.actualActiveSec)}"
                                else -> null
                            }
                            if (sub != null) {
                                BasicText(
                                    text = sub,
                                    style = AppTheme.typography.labelSm.tabular().copy(
                                        color = if (block.status == BlockStatus.OVERTIME) colors.financeWarn else colors.textSecondary,
                                    ),
                                )
                            }
                        }
                    }

                    TuduChip(
                        text = "${block.plannedMinutes}m",
                        style = if (isActive) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                    )
                }

                // Inline mid-session edit & reorder controls for upcoming work blocks
                AnimatedVisibility(visible = isEditing && block.status == BlockStatus.UPCOMING) {
                    val durationOptions = remember(block.plannedMinutes) {
                        (FOCUS_BLOCK_DURATION_OPTIONS + block.plannedMinutes).distinct().sorted()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduDropdown(
                            selected = block.plannedMinutes,
                            options = durationOptions,
                            optionLabel = { "${it}m" },
                            onSelect = { mins ->
                                if (mins != null) onResize(mins)
                            },
                            prefixLabel = "Duration",
                            size = TuduPillSize.SM,
                            popoverWidth = 176.dp,
                        )
                        if (canMoveUp) {
                            TuduPill(
                                onClick = onMoveUp,
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.GLASS,
                                label = "Up",
                            )
                        }
                        if (canMoveDown) {
                            TuduPill(
                                onClick = onMoveDown,
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.GLASS,
                                label = "Down",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakConnectorTimelineRow(
    block: ScheduledBlock,
    isEditing: Boolean,
    onToggleEdit: () -> Unit,
    onSelectOverride: (BreakOverride) -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = TaskLifecycleEngine.formatMinuteOfDay(block.startMinuteOfDay),
            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
            modifier = Modifier.width(AppTheme.spacing.timelineGutter).padding(end = 8.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .drawBehind {
                    val railX = 6.dp.toPx()
                    drawLine(
                        color = colors.borderHairline,
                        start = Offset(railX, 0f),
                        end = Offset(railX, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                .padding(start = 32.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 48dp touch envelope wrapping compact Break Connector Pill
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = block.status == BlockStatus.UPCOMING,
                        role = Role.Button,
                        onClick = onToggleEdit,
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier
                        .clip(AppTheme.shapes.pill)
                        .background(colors.bgSurface1, AppTheme.shapes.pill)
                        .border(1.dp, colors.borderHairline, AppTheme.shapes.pill)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (block.isCustomBreak) colors.accentPrimary else colors.textMuted,
                                CircleShape,
                            ),
                    )
                    BasicText(
                        text = block.title,
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                    )
                    if (block.status == BlockStatus.UPCOMING) {
                        TuduIcon(glyph = TuduIconGlyph.EDIT, tint = colors.textMuted, size = 12.dp)
                    }
                }
            }

            // Inline per-break override dropdown: 5 min | 10 min | 15 min | Skip break
            AnimatedVisibility(visible = isEditing && block.status == BlockStatus.UPCOMING) {
                val currentChoice = BreakOverrideChoice.entries.firstOrNull {
                    val ov = it.override
                    ov is BreakOverride.Minutes && ov.minutes == block.plannedMinutes
                }
                TuduDropdown(
                    selected = currentChoice,
                    options = BreakOverrideChoice.entries,
                    optionLabel = { it.label },
                    onSelect = { choice ->
                        if (choice != null) onSelectOverride(choice.override)
                    },
                    prefixLabel = "Break",
                    noneLabel = "${block.plannedMinutes} min",
                    size = TuduPillSize.SM,
                    popoverWidth = 188.dp,
                )
            }
        }
    }
}

@Composable
private fun DailySessionSummaryCard(
    summary: DailySessionSummary,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    val deltaSec = summary.estimatedVsActualDeltaSec
    val deltaSign = if (deltaSec >= 0L) "+" else "-"
    val deltaText = "$deltaSign${TaskLifecycleEngine.formatDurationCompact(abs(deltaSec))}"

    TuduMatteCard(containerColor = colors.bgSurface1) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Daily Session Summary",
                style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
            )
            TuduButton(
                text = "Hide",
                style = TuduButtonStyle.GHOST,
                onClick = onDismiss,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SummaryMetricCell(
                label = "Active Focus",
                value = TaskLifecycleEngine.formatDurationCompact(summary.totalActiveFocusSec),
                valueColor = colors.textHero,
                modifier = Modifier.weight(1f),
            )
            SummaryMetricCell(
                label = "Overtime",
                value = TaskLifecycleEngine.formatDurationCompact(summary.totalOvertimeSec),
                valueColor = if (summary.totalOvertimeSec > 0L) colors.financeWarn else colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SummaryMetricCell(
                label = "Breaks",
                value = "${summary.breaksCompleted} taken · ${summary.breaksSkipped} skip",
                valueColor = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            SummaryMetricCell(
                label = "Est vs Act",
                value = deltaText,
                valueColor = if (deltaSec > 0L) colors.financeWarn else colors.financeSafe,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SummaryMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier
            .clip(AppTheme.shapes.subCard)
            .background(colors.bgSurface2, AppTheme.shapes.subCard)
            .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
        )
        BasicText(
            text = value,
            style = AppTheme.typography.titleMd.tabular().copy(color = valueColor),
        )
    }
}

@Composable
private fun WorkWindowEditorSheet(
    initialStartMinute: Int,
    initialEndMinute: Int,
    initialBreakMinutes: Int,
    onSave: (Int, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    var startMin by remember { mutableIntStateOf(initialStartMinute) }
    var endMin by remember { mutableIntStateOf(initialEndMinute) }
    var breakMin by remember { mutableIntStateOf(initialBreakMinutes) }

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onDismiss,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BasicText(
                text = "Daily Work Window",
                style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
            )

            StepperRow(
                label = "Start Time",
                valueText = TaskLifecycleEngine.formatMinuteOfDay(startMin),
                onMinus = { startMin = (startMin - 30).coerceAtLeast(0) },
                onPlus = {
                    startMin = (startMin + 30).coerceAtMost(endMin - 30)
                },
            )
            StepperRow(
                label = "End Time",
                valueText = TaskLifecycleEngine.formatMinuteOfDay(endMin),
                onMinus = { endMin = (endMin - 30).coerceAtLeast(startMin + 30) },
                onPlus = { endMin = (endMin + 30).coerceAtMost(23 * 60 + 30) },
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = "Default Break",
                    style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                )
                TuduSegmentedSwitcher(
                    options = listOf(5, 10, 15),
                    selectedOption = if (breakMin in listOf(5, 10, 15)) breakMin else 10,
                    onSelect = { breakMin = it },
                    labelFor = { "${it}m" },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TuduButton(
                    text = "Cancel",
                    style = TuduButtonStyle.GHOST,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TuduButton(
                    text = "Apply Window",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    onClick = { onSave(startMin, endMin, breakMin) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TuduPill(onClick = onMinus, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "−30m")
            BasicText(
                text = valueText,
                style = AppTheme.typography.titleMd.tabular().copy(color = colors.textHero),
            )
            TuduPill(onClick = onPlus, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "+30m")
        }
    }
}

@Composable
private fun PullTasksPickerSheet(
    openTasks: List<TaskItem>,
    queuedTaskIds: Set<String>,
    selectedSharedDurationMinutes: Int?,
    onSelectSharedDuration: (Int?) -> Unit,
    onPullSingle: (TaskItem) -> Unit,
    onPullAllPinned: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    val pinned = openTasks.filter { it.isPinned }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onDismiss,
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.70f)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Pull Tasks into Focus",
                    style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                )
                TuduPill(
                    onClick = onDismiss,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    label = "Done",
                    animationPreset = PillAnimationPreset.POP,
                )
            }

            TuduDropdown(
                selected = selectedSharedDurationMinutes,
                options = FOCUS_BLOCK_DURATION_OPTIONS,
                optionLabel = { "${it}m" },
                onSelect = onSelectSharedDuration,
                prefixLabel = "Default duration",
                noneLabel = "Task est. (30m)",
                allowNone = true,
                size = TuduPillSize.SM,
                fillWidth = true,
            )

            if (pinned.isNotEmpty()) {
                TuduButton(
                    text = "Pull All ${pinned.size} Pinned Tasks",
                    style = TuduButtonStyle.PRIMARY_MONOCHROME,
                    onClick = onPullAllPinned,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (openTasks.isEmpty()) {
                    item {
                        BasicText(
                            text = "No open tasks in Tab 1 yet. Add a task first.",
                            style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                        )
                    }
                } else {
                    items(openTasks, key = { it.id }) { task ->
                        val alreadyQueued = task.id in queuedTaskIds
                        TuduMatteCard(
                            containerColor = colors.bgSurfaceLow,
                            accentRailColor = if (task.isPinned) colors.priorityPin else null,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    BasicText(
                                        text = task.title,
                                        style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                    )
                                    val estText = task.estimatedSec?.let {
                                        "Est ${TaskLifecycleEngine.formatDurationCompact(it.toLong())}"
                                    } ?: "Default 30m"
                                    BasicText(
                                        text = estText,
                                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                                    )
                                }
                                TuduPill(
                                    onClick = { onPullSingle(task) },
                                    size = TuduPillSize.SM,
                                    variant = if (alreadyQueued) TuduPillVariant.TONAL else TuduPillVariant.GLASS,
                                    label = if (alreadyQueued) "Queued" else "+ Add",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Expanded Dock Timer Controls shown when pulling upward on the active timer strip across tabs.
 */
@Composable
fun FocusTimerDockTray(
    activeBlock: ScheduledBlock,
    onTogglePauseResume: () -> Unit,
    onExtend5m: () -> Unit,
    onDoneEarly: () -> Unit,
    onJumpToFocus: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val isOvertime = activeBlock.status == BlockStatus.OVERTIME
    val isPaused = activeBlock.status == BlockStatus.PAUSED
    val clockText = if (isOvertime) {
        TaskLifecycleEngine.formatTimerClock(activeBlock.overtimeSec, isOvertime = true)
    } else {
        TaskLifecycleEngine.formatTimerClock(activeBlock.remainingSec)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = if (isOvertime) "OVERTIME" else if (isPaused) "PAUSED" else "ACTIVE FOCUS",
                    style = AppTheme.typography.labelSm.copy(
                        color = if (isOvertime) colors.financeWarn else colors.textMuted,
                    ),
                )
                BasicText(
                    text = activeBlock.title,
                    style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                text = clockText,
                style = AppTheme.typography.displayLg.tabular().copy(
                    color = if (isOvertime) colors.financeWarn else colors.textHero,
                ),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TuduButton(
                text = if (isPaused) "Resume" else "Pause",
                style = TuduButtonStyle.SECONDARY_GLASS,
                leadingGlyph = if (isPaused) TuduIconGlyph.PLAY else TuduIconGlyph.PAUSE,
                onClick = onTogglePauseResume,
                modifier = Modifier.weight(1f),
            )
            TuduButton(
                text = "+5m",
                style = TuduButtonStyle.SECONDARY_GLASS,
                onClick = onExtend5m,
                modifier = Modifier.weight(0.7f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TuduButton(
                text = "Open Focus Tab",
                style = TuduButtonStyle.GHOST,
                onClick = {
                    onClose()
                    onJumpToFocus()
                },
                modifier = Modifier.weight(1f),
            )
            TuduButton(
                text = if (isOvertime) "Finish Block" else "Done Early",
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                leadingGlyph = TuduIconGlyph.CHECK,
                onClick = {
                    onClose()
                    onDoneEarly()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
