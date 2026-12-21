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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBarsPadding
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
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.DailySessionSummary
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.shared.AppHaptics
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
import com.hyder.tudu.tactile.compose.overlay.TuduOverlayModal
import kotlin.math.abs

private val FOCUS_BLOCK_DURATION_OPTIONS: List<Int> = listOf(15, 25, 30, 45, 60, 90)
private val BREAK_PRESET_MINUTES: List<Int> = listOf(5, 10, 15, 20)

/**
 * Tab 2 — Focus / Work Segmenter Screen matching Stitch `07_focus_work_segmenter`:
 * - Sticky header with `Focus`, tappable work-window pill (`HH:MM–HH:MM`), and `Round-Robin` ⇄ `Consecutive` toggle.
 * - Obsidian Hero Card with live countdown (`tnum`), Break Bank preview, progress bar, and 3 action pills.
 * - `Interleaved Timeline` with hybrid-height work cards and tappable break connector pills with inline stepper.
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
    onExtend5m: () -> Unit,
    onResolveOverflow: (OverflowResolution) -> Unit,
    onResolveLateStart: (LateStartResolution) -> Unit,
    onResolveLongPause: (LongPauseResolution) -> Unit,
    onResolveEarlyCompletion: (EarlyCompletionResolution) -> Unit,
    onEditBreak: (String?) -> Unit,
    onOverrideBreak: (String, BreakOverride) -> Unit,
    onOpenBreakStepper: (Int) -> Unit,
    onCloseBreakStepper: () -> Unit,
    onSetBreakOverride: (Int, Int) -> Unit,
    onClearBreakOverride: (Int) -> Unit,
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
    @Suppress("UNUSED_VARIABLE")
    val settingsCallbackRef = onOpenSettings
    val colors = AppTheme.colors
    val window = state.session.config.window
    val windowRangeLabel = "${formatCompact24h(window.startMinuteOfDay)}–${formatCompact24h(window.endMinuteOfDay)}"
    val modeLabel = if (state.session.config.mode == ScheduleMode.ROUND_ROBIN) "Round-Robin" else "Consecutive"
    val pinnedCandidates = remember(openTasksFromTab1) { openTasksFromTab1.filter { it.isPinned } }
    val upcomingWorkIds = remember(state.session.blocks) {
        state.session.blocks.filter { it.kind == SegmentKind.WORK && it.status == BlockStatus.UPCOMING }.map { it.id }
    }
    val taskBlockOrdinals = remember(state.session.blocks) {
        computeTaskBlockOrdinals(state.session.blocks)
    }
    val totalScheduledSec = remember(state.session.blocks) {
        state.session.blocks
            .filter { it.status != BlockStatus.SKIPPED }
            .sumOf { it.plannedSec }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Header matching Stitch 07_focus_work_segmenter
            FocusHeaderBar(
                windowRangeLabel = windowRangeLabel,
                modeLabel = modeLabel,
                onOpenWindowEditor = onOpenWindowEditor,
                onToggleMode = onToggleMode,
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = AppTheme.spacing.pageHorizontal,
                    end = AppTheme.spacing.pageHorizontal,
                    top = 16.dp,
                    bottom = 240.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Obsidian Active Session Hero Card
                item(key = "hero_card") {
                    FocusHeroCard(
                        state = state,
                        haptics = haptics,
                        onStartSession = onStartSession,
                        onTogglePauseResume = onTogglePauseResume,
                        onDoneEarly = onDoneEarly,
                        onCompleteOvertimeBlock = onCompleteOvertimeBlock,
                        onExtend5m = onExtend5m,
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
                            subtitle = "Reclaimed time added to your Break Bank:",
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
                            accentRailColor = colors.sagePositive,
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

                // Break Bank & Daily Focus summary strip when available
                if (state.earlyFinishBankedMinutes > 0 || state.dailySummary.hasData) {
                    item(key = "session_meta_strip") {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.earlyFinishBankedMinutes > 0) {
                                TuduChip(
                                    text = "Early Bank +${state.earlyFinishBankedMinutes}m",
                                    style = TuduChipStyle.GLASS_PILL,
                                    dotColor = colors.sagePositive,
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
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "Interleaved Timeline",
                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            )
                            BasicText(
                                text = "${TaskLifecycleEngine.formatDurationCompact(totalScheduledSec)} total",
                                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                            )
                        }
                    }

                    items(state.session.blocks, key = { it.id }) { block ->
                        if (block.kind == SegmentKind.BREAK) {
                            val slotIdx = block.breakSlotIndex
                            val isEditingSlot = if (slotIdx != null) {
                                state.editingBreakSlotIndex == slotIdx
                            } else {
                                state.editingBreakBlockId == block.id
                            }
                            BreakConnectorTimelineRow(
                                block = block,
                                isEditing = isEditingSlot,
                                onToggleEdit = {
                                    if (block.status == BlockStatus.UPCOMING) {
                                        haptics?.perform(HapticCue.SEGMENT_TICK)
                                        if (slotIdx != null) {
                                            onOpenBreakStepper(slotIdx)
                                        } else {
                                            onEditBreak(block.id)
                                        }
                                    }
                                },
                                onSelectMinutes = { mins ->
                                    haptics?.perform(HapticCue.CONFIRM)
                                    if (slotIdx != null) {
                                        onSetBreakOverride(slotIdx, mins)
                                    } else {
                                        val ov = if (mins <= 0) BreakOverride.Skip else BreakOverride.Minutes(mins)
                                        onOverrideBreak(block.id, ov)
                                    }
                                },
                                onResetDefault = {
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    if (slotIdx != null) {
                                        onClearBreakOverride(slotIdx)
                                    } else {
                                        onCloseBreakStepper()
                                        onEditBreak(null)
                                    }
                                },
                            )
                        } else {
                            val upcomingIdx = upcomingWorkIds.indexOf(block.id)
                            val ordinalPair = taskBlockOrdinals[block.id]
                            WorkBlockTimelineRow(
                                block = block,
                                ordinalLabel = ordinalPair?.let { (ord, total) -> "Block $ord/$total" },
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
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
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
private fun FocusHeaderBar(
    windowRangeLabel: String,
    modeLabel: String,
    onOpenWindowEditor: () -> Unit,
    onToggleMode: () -> Unit,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bgCanvas.copy(alpha = 0.92f))
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = "Focus",
                    style = AppTheme.typography.headlineLg.copy(color = colors.textPrimary),
                )
                TuduPill(
                    onClick = onOpenWindowEditor,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.OUTLINED,
                    label = windowRangeLabel,
                    containerColor = colors.bgSurface1,
                    contentColor = colors.textMuted,
                    outlineColor = colors.borderHairline,
                    contentDescription = "Edit work window: $windowRangeLabel",
                )
            }

            TuduModeTogglePill(
                valueLabel = modeLabel,
                onToggle = onToggleMode,
                size = TuduPillSize.MD,
                variant = TuduPillVariant.GLASS,
                contentDescription = "Switch schedule mode: $modeLabel",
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
private fun FocusHeroCard(
    state: FocusUiState,
    haptics: AppHaptics?,
    onStartSession: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onDoneEarly: () -> Unit,
    onCompleteOvertimeBlock: () -> Unit,
    onExtend5m: () -> Unit,
    onPullTasks: () -> Unit,
) {
    val colors = AppTheme.colors
    val active = state.activeBlock
    val workBlocks = state.session.blocks.filter { it.kind == SegmentKind.WORK }
    val activeWorkOrdinal = state.activeWorkBlockOrdinal

    TuduMatteCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.borderOutline, AppTheme.shapes.card),
        containerColor = colors.bgSurface1,
        contentPadding = AppTheme.spacing.cardPadding,
    ) {
        if (active == null) {
            val nextUpcoming = state.session.blocks.firstOrNull { it.status == BlockStatus.UPCOMING }
            if (nextUpcoming == null) {
                BasicText(
                    text = "Ready to Focus",
                    style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(6.dp))
                BasicText(
                    text = "Pull tasks from Tasks to build an interleaved Round-Robin or Consecutive focus schedule.",
                    style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                )
                Spacer(modifier = Modifier.height(16.dp))
                TuduPill(
                    onClick = {
                        haptics?.perform(HapticCue.CONFIRM)
                        onPullTasks()
                    },
                    size = TuduPillSize.LG,
                    variant = TuduPillVariant.PRIMARY,
                    leadingGlyph = TuduIconGlyph.PLAY,
                    label = "Start Focus",
                    animationPreset = PillAnimationPreset.POP,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colors.textMuted, CircleShape),
                        )
                        BasicText(
                            text = "Ready · ${workBlocks.size} work blocks · ${nextUpcoming.plannedMinutes}m",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                        )
                    }
                    StatusBadgePill(
                        label = "Idle",
                        containerColor = colors.bgSurface2,
                        contentColor = colors.textSecondary,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                BasicText(
                    text = TaskLifecycleEngine.formatTimerClock(nextUpcoming.plannedSec),
                    style = AppTheme.typography.displayLg.tabular().copy(color = colors.textHero),
                )
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = nextUpcoming.title,
                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = "Starts ${TaskLifecycleEngine.formatMinuteOfDay(nextUpcoming.startMinuteOfDay)} · Break Bank ${state.breakBankMinutes}m",
                    style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                )

                Spacer(modifier = Modifier.height(16.dp))
                TuduPill(
                    onClick = {
                        haptics?.perform(HapticCue.CONFIRM)
                        onStartSession()
                    },
                    size = TuduPillSize.LG,
                    variant = TuduPillVariant.PRIMARY,
                    leadingGlyph = TuduIconGlyph.PLAY,
                    label = "Start Focus",
                    animationPreset = PillAnimationPreset.POP,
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

            // Top metadata row: Block X of Y · 30m + Active / Paused / Overtime badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isOvertime -> colors.alertAccent
                                    isPaused -> colors.textMuted
                                    else -> colors.slateFocus
                                },
                                CircleShape,
                            ),
                    )
                    val metaText = when {
                        active.kind == SegmentKind.BREAK -> "Break · ${active.plannedMinutes}m"
                        activeWorkOrdinal != null -> "Block $activeWorkOrdinal of ${workBlocks.size} · ${active.plannedMinutes}m"
                        else -> "Active · ${active.plannedMinutes}m"
                    }
                    BasicText(
                        text = metaText,
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                    )
                }

                when {
                    isOvertime -> StatusBadgePill(
                        label = "Overtime",
                        containerColor = colors.alertContainer,
                        contentColor = colors.alertAccent,
                    )
                    isPaused -> StatusBadgePill(
                        label = "Paused",
                        containerColor = colors.bgSurface2,
                        contentColor = colors.textSecondary,
                    )
                    else -> StatusBadgePill(
                        label = "Active",
                        containerColor = colors.slateContainer,
                        contentColor = colors.slateFocus,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hero Countdown + Linked Task Title + Next / Break Bank subtitle
            BasicText(
                text = clockText,
                style = AppTheme.typography.displayLg.tabular().copy(
                    color = if (isOvertime) colors.alertAccent else colors.textHero,
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                text = active.title,
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val nextSubtitle = buildString {
                val next = state.nextBlockAfterActive
                if (next != null) {
                    append("Next: ")
                    if (next.kind == SegmentKind.BREAK) {
                        append("${next.plannedMinutes}m Break")
                    } else {
                        append(next.title)
                    }
                    append(" at ${TaskLifecycleEngine.formatMinuteOfDay(next.startMinuteOfDay)}")
                } else {
                    append("Final block")
                }
                append(" · Break Bank ${state.breakBankMinutes}m")
            }
            BasicText(
                text = nextSubtitle,
                style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Hairline Progress Bar
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(colors.bgSurface2, CircleShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceAtLeast(0.02f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            if (isOvertime) colors.alertAccent else colors.slateFocus,
                            CircleShape,
                        ),
                )
            }

            // 3 Action Pills: Pause/Resume (PRIMARY), Done Early (TONAL), +5m (TONAL)
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TuduPill(
                    onClick = {
                        haptics?.perform(if (isPaused) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                        onTogglePauseResume()
                    },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.PRIMARY,
                    leadingGlyph = if (isPaused) TuduIconGlyph.PLAY else TuduIconGlyph.PAUSE,
                    label = if (isPaused) "Resume" else "Pause",
                    animationPreset = PillAnimationPreset.POP,
                    modifier = Modifier.weight(1f),
                )
                TuduPill(
                    onClick = {
                        haptics?.perform(HapticCue.CONFIRM)
                        if (isOvertime) onCompleteOvertimeBlock() else onDoneEarly()
                    },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.TONAL,
                    label = if (isOvertime) "Finish" else "Done Early",
                    outlineColor = colors.borderOutline,
                )
                TuduPill(
                    onClick = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        onExtend5m()
                    },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.TONAL,
                    label = "+5m",
                    outlineColor = colors.borderOutline,
                )
            }
        }
    }
}

@Composable
private fun StatusBadgePill(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = contentColor),
        )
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
        accentRailColor = colors.alertAccent,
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
    ordinalLabel: String?,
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
    val isOvertime = block.status == BlockStatus.OVERTIME
    val isCompleted = block.status == BlockStatus.COMPLETED
    val isSkipped = block.status == BlockStatus.SKIPPED
    val minHeightDp = WorkSegmenterEngine.computeWorkBlockHeightDp(block.plannedMinutes).dp

    val timeRange = "${TaskLifecycleEngine.formatMinuteOfDay(block.startMinuteOfDay)} – ${TaskLifecycleEngine.formatMinuteOfDay(block.endMinuteOfDay)}"
    val subtitleText = buildString {
        append(timeRange)
        when {
            isOvertime -> append(" · Overtime ${TaskLifecycleEngine.formatTimerClock(block.overtimeSec, isOvertime = true)}")
            block.status == BlockStatus.PAUSED -> append(" · Paused")
            isCompleted -> append(" · Done ${TaskLifecycleEngine.formatDurationCompact(block.actualActiveSec)}")
            isSkipped -> append(" · Skipped")
            ordinalLabel != null -> append(" · $ordinalLabel")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeightDp)
            .clip(AppTheme.shapes.card)
            .background(
                when {
                    isActive -> colors.bgSurface2
                    isCompleted || isSkipped -> colors.bgSurfaceLow.copy(alpha = 0.65f)
                    else -> colors.bgSurface1
                },
                AppTheme.shapes.card,
            )
            .border(
                1.dp,
                when {
                    isOvertime -> colors.alertAccent
                    isActive -> colors.borderOutline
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isOvertime) colors.alertAccent else colors.slateFocus,
                                    CircleShape,
                                ),
                        )
                    } else if (isCompleted) {
                        TuduIcon(glyph = TuduIconGlyph.CHECK, tint = colors.sagePositive, size = 14.dp)
                    }
                    BasicText(
                        text = block.title,
                        style = AppTheme.typography.titleMd.copy(
                            color = when {
                                isCompleted || isSkipped -> colors.textMuted
                                isActive -> colors.textHero
                                else -> colors.textPrimary
                            },
                            textDecoration = if (isCompleted || isSkipped) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicText(
                    text = subtitleText,
                    style = AppTheme.typography.bodySm.tabular().copy(
                        color = if (isOvertime) colors.alertAccent else colors.textSecondary,
                    ),
                    modifier = if (isActive) Modifier.padding(start = 16.dp) else Modifier,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))
            BasicText(
                text = "${block.plannedMinutes}m",
                style = AppTheme.typography.labelSm.tabular().copy(
                    color = when {
                        isOvertime -> colors.alertAccent
                        isActive -> colors.slateFocus
                        else -> colors.textMuted
                    },
                ),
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
                    .padding(top = 12.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BreakConnectorTimelineRow(
    block: ScheduledBlock,
    isEditing: Boolean,
    onToggleEdit: () -> Unit,
    onSelectMinutes: (Int) -> Unit,
    onResetDefault: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isCustom = block.isCustomOverride
    val timeRange = formatCompactTimeRange(block.startMinuteOfDay, block.endMinuteOfDay)
    val pillLabel = if (isCustom) {
        "${block.plannedMinutes}m Break (Custom) · $timeRange"
    } else {
        "${block.plannedMinutes}m Break · $timeRange"
    }

    val pillBg = if (isCustom) colors.priorityContainer else colors.bgSurface2
    val pillBorder = if (isCustom) colors.priorityAccent else colors.borderHairline
    val pillFg = if (isCustom) colors.priorityAccent else colors.textSecondary
    val leadingGlyph = if (isCustom) TuduIconGlyph.EDIT else TuduIconGlyph.CLOCK

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillBg, CircleShape)
                    .border(1.dp, pillBorder, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TuduIcon(glyph = leadingGlyph, tint = pillFg, size = 14.dp)
                BasicText(
                    text = pillLabel,
                    style = AppTheme.typography.labelSm.tabular().copy(color = pillFg),
                )
            }
        }

        // Inline Break Duration Stepper (5m, 10m, 15m, 20m, -5m/+5m, Reset)
        AnimatedVisibility(visible = isEditing && block.status == BlockStatus.UPCOMING) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppTheme.shapes.popover)
                    .background(colors.bgSurface1, AppTheme.shapes.popover)
                    .border(1.dp, colors.borderOutline, AppTheme.shapes.popover)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Break Duration",
                        style = AppTheme.typography.labelMd.copy(color = colors.textPrimary),
                    )
                    if (isCustom) {
                        TuduPill(
                            onClick = onResetDefault,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.GHOST,
                            label = "Reset",
                            contentColor = colors.priorityAccent,
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BREAK_PRESET_MINUTES.forEach { preset ->
                        val selected = block.plannedMinutes == preset
                        TuduPill(
                            onClick = { onSelectMinutes(preset) },
                            size = TuduPillSize.SM,
                            variant = if (selected) TuduPillVariant.OUTLINED else TuduPillVariant.TONAL,
                            label = "${preset}m",
                            containerColor = if (selected) colors.priorityContainer else null,
                            contentColor = if (selected) colors.priorityAccent else null,
                            outlineColor = if (selected) colors.priorityAccent else null,
                            selected = selected,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TuduPill(
                            onClick = { onSelectMinutes((block.plannedMinutes - 5).coerceAtLeast(1)) },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            label = "−5m",
                            enabled = block.plannedMinutes > 1,
                        )
                        BasicText(
                            text = "${block.plannedMinutes}m",
                            style = AppTheme.typography.titleMd.tabular().copy(color = colors.textHero),
                        )
                        TuduPill(
                            onClick = { onSelectMinutes((block.plannedMinutes + 5).coerceAtMost(60)) },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            label = "+5m",
                            enabled = block.plannedMinutes < 60,
                        )
                    }

                    TuduPill(
                        onClick = { onSelectMinutes(0) },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.GHOST,
                        label = "Skip",
                        contentColor = colors.textMuted,
                    )
                }
            }
        }
    }
}

private fun computeTaskBlockOrdinals(blocks: List<ScheduledBlock>): Map<String, Pair<Int, Int>> {
    val workBlocks = blocks.filter { it.kind == SegmentKind.WORK }
    val totalsByTask = workBlocks.groupingBy { it.taskId ?: it.id }.eachCount()
    val seenByTask = mutableMapOf<String, Int>()
    val result = mutableMapOf<String, Pair<Int, Int>>()
    for (block in workBlocks) {
        val key = block.taskId ?: block.id
        val next = (seenByTask[key] ?: 0) + 1
        seenByTask[key] = next
        val total = totalsByTask[key] ?: 1
        result[block.id] = next to total
    }
    return result
}

private fun formatCompact24h(minuteOfDay: Int): String {
    val safe = ((minuteOfDay % 1440) + 1440) % 1440
    val h = safe / 60
    val m = safe % 60
    return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"
}

private fun formatCompactTimeRange(startMin: Int, endMin: Int): String {
    val startText = TaskLifecycleEngine.formatMinuteOfDay(startMin)
    val endText = TaskLifecycleEngine.formatMinuteOfDay(endMin)
    val startAmPm = startText.takeLast(2)
    val endAmPm = endText.takeLast(2)
    return if (startAmPm == endAmPm && (startAmPm == "AM" || startAmPm == "PM")) {
        "${startText.dropLast(3)}–$endText"
    } else {
        "$startText–$endText"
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
                valueColor = if (summary.totalOvertimeSec > 0L) colors.alertAccent else colors.textSecondary,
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
                valueColor = if (deltaSec > 0L) colors.alertAccent else colors.sagePositive,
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
                    rimColor = colors.borderOutline,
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
    TuduOverlayModal(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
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
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .liquidGlassSurface(
                        shape = AppTheme.shapes.sheetOuter,
                        baseColor = colors.bgSurface1.copy(alpha = 0.86f),
                        rimColor = colors.borderOutline,
                        borderWidth = 2.dp,
                        blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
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
                                text = "No open tasks in Tasks yet. Add a task first.",
                                style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                            )
                        }
                    } else {
                        items(openTasks, key = { it.id }) { task ->
                            val alreadyQueued = task.id in queuedTaskIds
                            TuduMatteCard(
                                containerColor = colors.bgSurfaceLow,
                                accentRailColor = if (task.isPinned) colors.priorityAccent else null,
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
                        color = if (isOvertime) colors.alertAccent else colors.textMuted,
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
                    color = if (isOvertime) colors.alertAccent else colors.textHero,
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
