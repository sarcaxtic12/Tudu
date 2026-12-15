package com.hyder.tudu.feature.focus

import com.hyder.tudu.core.designsystem.ActiveTimerMiniBarState
import com.hyder.tudu.data.DailySessionSummary
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.BlockStatus
import com.hyder.tudu.shared.BreakOverride
import com.hyder.tudu.shared.EarlyCompletionResolution
import com.hyder.tudu.shared.ExtendScheduleMode
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.LateStartResolution
import com.hyder.tudu.shared.LiveTimerAction
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.LiveTimerSnapshot
import com.hyder.tudu.shared.LongPauseResolution
import com.hyder.tudu.shared.OverflowResolution
import com.hyder.tudu.shared.ScheduleMode
import com.hyder.tudu.shared.ScheduledBlock
import com.hyder.tudu.shared.SegmentKind
import com.hyder.tudu.shared.SegmenterConfig
import com.hyder.tudu.shared.SegmenterPrompt
import com.hyder.tudu.shared.SegmenterSessionState
import com.hyder.tudu.shared.SegmenterTaskInput
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TerminationReason
import com.hyder.tudu.shared.WorkSegmenterEngine
import com.hyder.tudu.shared.WorkWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

data class UndoDecisionState(
    val label: String,
    val previousSession: SegmenterSessionState,
    val previousActiveStartedAtUtc: Long?,
)

data class LinkedTaskCompletionOffer(
    val taskId: String,
    val taskTitle: String,
)

data class FocusUiState(
    val session: SegmenterSessionState = SegmenterSessionState(
        config = SegmenterConfig(window = WorkWindow(9 * 60, 17 * 60 + 30)),
        blocks = emptyList(),
    ),
    val queuedTasks: List<SegmenterTaskInput> = emptyList(),
    val extendScheduleMode: ExtendScheduleMode = ExtendScheduleMode.SHIFT_DAY,
    val editingBreakBlockId: String? = null,
    val editingWorkBlockId: String? = null,
    val showWindowEditor: Boolean = false,
    val showPullTasksSheet: Boolean = false,
    val showDailySummary: Boolean = false,
    val dailySummary: DailySessionSummary = DailySessionSummary(
        logicalDate = "2026-12-14",
        totalActiveFocusSec = 0L,
        totalOvertimeSec = 0L,
        totalPlannedFocusSec = 0L,
        breaksCompleted = 0,
        breaksSkipped = 0,
        workBlocksCompleted = 0,
        totalPausedSec = 0L,
    ),
    val undoDecision: UndoDecisionState? = null,
    val linkedTaskCompletionOffer: LinkedTaskCompletionOffer? = null,
    val infoBanner: String? = null,
) {
    val activeBlock: ScheduledBlock? get() = session.activeBlock

    val showBlockEndSheet: Boolean
        get() = session.activePrompt is SegmenterPrompt.BlockEndDecision && activeBlock != null

    val remainingBreaksMinutes: Int
        get() {
            val activeIdx = session.activeBlockIndex
            val startIdx = if (activeIdx >= 0) activeIdx + 1 else 0
            return session.blocks
                .drop(startIdx)
                .filter { it.kind == SegmentKind.BREAK && it.status == BlockStatus.UPCOMING }
                .sumOf { it.plannedMinutes }
        }

    val nextBlockAfterActive: ScheduledBlock?
        get() {
            val activeIdx = session.activeBlockIndex
            if (activeIdx < 0) return session.blocks.firstOrNull { it.status == BlockStatus.UPCOMING }
            return session.blocks.drop(activeIdx + 1).firstOrNull { it.status == BlockStatus.UPCOMING }
        }

    val activeTimerMiniBar: ActiveTimerMiniBarState?
        get() {
            val block = activeBlock ?: return null
            val isOvertime = block.status == BlockStatus.OVERTIME
            val isPaused = block.status == BlockStatus.PAUSED
            val formatted = if (isOvertime) {
                TaskLifecycleEngine.formatTimerClock(block.overtimeSec, isOvertime = true)
            } else {
                TaskLifecycleEngine.formatTimerClock(block.remainingSec, isOvertime = false)
            }
            val progress = if (block.plannedSec > 0L) {
                (block.actualActiveSec.toFloat() / block.plannedSec.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }
            return ActiveTimerMiniBarState(
                blockTitle = block.title,
                formattedTime = formatted,
                progressFraction = progress,
                isOvertime = isOvertime,
                isPaused = isPaused,
            )
        }
}

class FocusViewModel(
    private val focusRepository: FocusRepository,
    private val taskRepository: TaskRepository,
    private val liveTimerBridge: LiveTimerBridge? = null,
    private val preferencesStore: AppPreferencesStore? = null,
    private val scope: CoroutineScope,
    private val clockUtcMs: () -> Long,
    private val tzIanaProvider: () -> String = { Temporal.DEFAULT_TZ_IANA },
    private val enableRealtimeTicker: Boolean = true,
) {
    private var cutoffHour: Int = preferencesStore?.load()?.logicalDayCutoffHour ?: Temporal.DEFAULT_CUTOFF_HOUR
    private var lateStartDefaultAction: LateStartDefaultAction =
        preferencesStore?.load()?.lateStartDefaultAction ?: LateStartDefaultAction.ASK
    private var activeBlockStartedAtUtc: Long? = null
    private var tickerJob: Job? = null
    private var undoDismissJob: Job? = null
    private var summaryObserveJob: Job? = null

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<FocusUiState> = _uiState.asStateFlow()

    init {
        observeDailySummary()
        if (liveTimerBridge != null) {
            scope.launch {
                liveTimerBridge.actions.collect { action ->
                    when (action) {
                        LiveTimerAction.TAKE_BREAK -> applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
                        LiveTimerAction.EXTEND_5M -> applyBlockEndAction(
                            BlockEndAction.Extend(5, _uiState.value.extendScheduleMode),
                        )
                        LiveTimerAction.KEEP_GOING -> applyBlockEndAction(BlockEndAction.KeepGoingStopwatch)
                        LiveTimerAction.TOGGLE_PAUSE -> togglePauseResume()
                    }
                }
            }
        }
    }

    private fun initialState(): FocusUiState {
        val prefs = preferencesStore?.load()
        val startMin = prefs?.workWindowStartMinute ?: (9 * 60)
        val endMin = (prefs?.workWindowEndMinute ?: (17 * 60 + 30)).coerceAtLeast(startMin + 30)
        val config = SegmenterConfig(
            window = WorkWindow(startMin, endMin),
            mode = ScheduleMode.ROUND_ROBIN,
            defaultBreakMinutes = prefs?.defaultBreakMinutes ?: 10,
            lateStartSilentThresholdMinutes = prefs?.lateStartSilentThresholdMinutes ?: 5,
        )
        return FocusUiState(
            session = SegmenterSessionState(config = config, blocks = emptyList()),
            dailySummary = DailySessionSummary(
                logicalDate = currentTodayLogicalDate(),
                totalActiveFocusSec = 0L,
                totalOvertimeSec = 0L,
                totalPlannedFocusSec = 0L,
                breaksCompleted = 0,
                breaksSkipped = 0,
                workBlocksCompleted = 0,
                totalPausedSec = 0L,
            ),
        )
    }

    private fun observeDailySummary() {
        summaryObserveJob?.cancel()
        val logicalDate = currentTodayLogicalDate()
        summaryObserveJob = scope.launch {
            focusRepository.observeSegmentsForLogicalDate(logicalDate).collect { segments ->
                val summary = FocusRepository.computeDailySummary(logicalDate, segments)
                _uiState.update { it.copy(dailySummary = summary) }
            }
        }
    }

    fun applySettingsUpdate(
        newCutoffHour: Int,
        newLateStartThresholdMin: Int,
        newLateStartDefaultAction: LateStartDefaultAction,
        newDefaultBreakMin: Int,
    ) {
        val cutoffChanged = newCutoffHour != cutoffHour
        cutoffHour = newCutoffHour.coerceIn(0, 12)
        lateStartDefaultAction = newLateStartDefaultAction
        val current = _uiState.value
        val updatedConfig = current.session.config.copy(
            lateStartSilentThresholdMinutes = newLateStartThresholdMin.coerceIn(0, 30),
            defaultBreakMinutes = newDefaultBreakMin.coerceIn(1, 30),
        )
        if (current.session.activeBlock == null && current.queuedTasks.isNotEmpty()) {
            val rebuilt = WorkSegmenterEngine.buildSchedule(updatedConfig, current.queuedTasks)
            _uiState.update { it.copy(session = rebuilt) }
        } else {
            _uiState.update { it.copy(session = it.session.copy(config = updatedConfig)) }
        }
        if (cutoffChanged) {
            observeDailySummary()
        }
    }

    fun updateWorkWindow(startMinuteOfDay: Int, endMinuteOfDay: Int, defaultBreakMinutes: Int) {
        val safeStart = startMinuteOfDay.coerceIn(0, 23 * 60)
        val safeEnd = endMinuteOfDay.coerceIn(safeStart + 30, 24 * 60 - 1)
        val safeBreak = defaultBreakMinutes.coerceIn(1, 30)
        preferencesStore?.let { store ->
            val prev = store.load()
            store.save(
                prev.copy(
                    workWindowStartMinute = safeStart,
                    workWindowEndMinute = safeEnd,
                    defaultBreakMinutes = safeBreak,
                ),
            )
        }
        val current = _uiState.value
        val updatedConfig = current.session.config.copy(
            window = WorkWindow(safeStart, safeEnd),
            defaultBreakMinutes = safeBreak,
        )
        val nextSession = if (current.session.activeBlock == null && current.queuedTasks.isNotEmpty()) {
            WorkSegmenterEngine.buildSchedule(updatedConfig, current.queuedTasks)
        } else {
            current.session.copy(config = updatedConfig)
        }
        _uiState.update { it.copy(session = nextSession, showWindowEditor = false) }
    }

    fun toggleScheduleMode() {
        val current = _uiState.value
        val nextMode = if (current.session.config.mode == ScheduleMode.ROUND_ROBIN) {
            ScheduleMode.FOCUS
        } else {
            ScheduleMode.ROUND_ROBIN
        }
        val nextConfig = current.session.config.copy(mode = nextMode)
        val nextSession = if (current.session.activeBlock == null && current.queuedTasks.isNotEmpty()) {
            WorkSegmenterEngine.buildSchedule(nextConfig, current.queuedTasks)
        } else {
            current.session.copy(config = nextConfig)
        }
        _uiState.update { it.copy(session = nextSession) }
    }

    /**
     * Queues a Tab 1 task into the Focus schedule (without disrupting an active block).
     */
    fun queueTask(task: TaskItem) {
        val minutes = ((task.estimatedSec ?: 1800) / 60).coerceIn(5, 240)
        val input = SegmenterTaskInput(
            taskId = task.id,
            title = task.title,
            estimatedMinutes = minutes,
            priority = task.priority.value,
        )
        val current = _uiState.value
        if (current.queuedTasks.any { it.taskId == task.id } && current.session.blocks.any { it.taskId == task.id && it.status == BlockStatus.UPCOMING }) {
            _uiState.update { it.copy(infoBanner = "\"${task.title}\" is already in today's schedule") }
            return
        }

        val updatedQueue = current.queuedTasks.filterNot { it.taskId == task.id } + input
        if (current.session.activeBlock == null && current.session.blocks.none { it.status == BlockStatus.COMPLETED }) {
            val built = WorkSegmenterEngine.buildSchedule(current.session.config, updatedQueue)
            _uiState.update {
                it.copy(
                    queuedTasks = updatedQueue,
                    session = built,
                    showPullTasksSheet = false,
                    infoBanner = "Queued \"${task.title}\" (${minutes}m)",
                )
            }
        } else {
            // Append cleanly to remaining schedule while session is already underway
            val lastEnd = current.session.blocks.lastOrNull()?.endMinuteOfDay ?: current.session.config.window.startMinuteOfDay
            val defaultBreak = current.session.config.defaultBreakMinutes
            val appended = mutableListOf<ScheduledBlock>()
            var cursor = lastEnd
            if (current.session.blocks.isNotEmpty() && defaultBreak > 0) {
                appended.add(
                    ScheduledBlock(
                        id = "break-add-${clockUtcMs()}",
                        kind = SegmentKind.BREAK,
                        taskId = null,
                        title = "${defaultBreak}m Break · Auto",
                        plannedSec = defaultBreak * 60L,
                        startMinuteOfDay = cursor,
                        endMinuteOfDay = cursor + defaultBreak,
                    ),
                )
                cursor += defaultBreak
            }
            appended.add(
                ScheduledBlock(
                    id = "work-add-${clockUtcMs()}-${task.id}",
                    kind = SegmentKind.WORK,
                    taskId = task.id,
                    title = task.title,
                    priority = task.priority.value,
                    plannedSec = minutes * 60L,
                    startMinuteOfDay = cursor,
                    endMinuteOfDay = cursor + minutes,
                ),
            )
            _uiState.update {
                it.copy(
                    queuedTasks = updatedQueue,
                    session = it.session.copy(blocks = it.session.blocks + appended),
                    showPullTasksSheet = false,
                    infoBanner = "Added \"${task.title}\" to remaining schedule",
                )
            }
        }
    }

    /**
     * One-tap "Start Focus" from Tab 1: ensures task is at front of queue/schedule and starts immediately.
     */
    fun startFocusOnTask(task: TaskItem) {
        val current = _uiState.value
        val minutes = ((task.estimatedSec ?: 1800) / 60).coerceIn(5, 240)
        val input = SegmenterTaskInput(
            taskId = task.id,
            title = task.title,
            estimatedMinutes = minutes,
            priority = task.priority.value,
        )
        if (current.session.activeBlock == null) {
            val updatedQueue = listOf(input) + current.queuedTasks.filterNot { it.taskId == task.id }
            val built = WorkSegmenterEngine.buildSchedule(current.session.config, updatedQueue)
            _uiState.update { it.copy(queuedTasks = updatedQueue, session = built) }
            startSessionOrNextBlock(evaluateLateStart = false)
        } else {
            queueTask(task)
        }
    }

    fun pullTasksIntoSchedule(tasks: List<TaskItem>) {
        if (tasks.isEmpty()) return
        val inputs = tasks.map { t ->
            SegmenterTaskInput(
                taskId = t.id,
                title = t.title,
                estimatedMinutes = ((t.estimatedSec ?: 1800) / 60).coerceIn(5, 240),
                priority = t.priority.value,
            )
        }
        val current = _uiState.value
        val merged = (current.queuedTasks + inputs).distinctBy { it.taskId }
        val built = if (current.session.activeBlock == null && current.session.blocks.none { it.status == BlockStatus.COMPLETED }) {
            WorkSegmenterEngine.buildSchedule(current.session.config, merged)
        } else {
            current.session
        }
        _uiState.update {
            it.copy(
                queuedTasks = merged,
                session = built,
                showPullTasksSheet = false,
            )
        }
        if (current.session.activeBlock != null || current.session.blocks.any { it.status == BlockStatus.COMPLETED }) {
            tasks.forEach { queueTask(it) }
        }
    }

    fun resolveOverflow(resolution: OverflowResolution) {
        _uiState.update { state ->
            val updated = WorkSegmenterEngine.applyOverflowResolution(state.session, resolution)
            state.copy(session = updated)
        }
    }

    fun startSessionOrNextBlock(
        evaluateLateStart: Boolean = true,
        actualStartMinuteOverride: Int? = null,
    ) {
        val current = _uiState.value
        if (current.session.activeBlock != null) return
        if (current.session.blocks.none { it.status == BlockStatus.UPCOMING }) return

        var nextSession = current.session
        val isFirstBlockStart = nextSession.blocks.none { it.status == BlockStatus.COMPLETED }
        if (evaluateLateStart && isFirstBlockStart) {
            val nowMinute = actualStartMinuteOverride ?: currentMinuteOfDay()
            val evaluated = WorkSegmenterEngine.evaluateLateStart(nextSession, nowMinute)
            if (evaluated.activePrompt is SegmenterPrompt.LateStart) {
                when (lateStartDefaultAction) {
                    LateStartDefaultAction.ASK -> {
                        _uiState.update { it.copy(session = evaluated) }
                        return
                    }
                    LateStartDefaultAction.SHIFT_WINDOW -> {
                        nextSession = WorkSegmenterEngine.applyLateStartResolution(evaluated, nowMinute, LateStartResolution.SHIFT_WINDOW)
                    }
                    LateStartDefaultAction.TRIM_BREAKS -> {
                        nextSession = WorkSegmenterEngine.applyLateStartResolution(evaluated, nowMinute, LateStartResolution.TRIM_BREAKS)
                    }
                    LateStartDefaultAction.SCALE_BLOCKS -> {
                        nextSession = WorkSegmenterEngine.applyLateStartResolution(evaluated, nowMinute, LateStartResolution.SCALE_BLOCKS)
                    }
                }
            } else {
                nextSession = evaluated
            }
        }

        val started = WorkSegmenterEngine.startNextUpcomingBlock(nextSession)
        val now = clockUtcMs()
        activeBlockStartedAtUtc = now
        _uiState.update { it.copy(session = started, showDailySummary = false) }
        onBlockActivated(started.activeBlock, now)
        ensureTickerRunning()
        syncLiveTimerNotification()
    }

    fun resolveLateStart(resolution: LateStartResolution, actualStartMinuteOverride: Int? = null) {
        val nowMinute = actualStartMinuteOverride ?: currentMinuteOfDay()
        val resolved = WorkSegmenterEngine.applyLateStartResolution(_uiState.value.session, nowMinute, resolution)
        val started = WorkSegmenterEngine.startNextUpcomingBlock(resolved)
        val now = clockUtcMs()
        activeBlockStartedAtUtc = now
        _uiState.update { it.copy(session = started, showDailySummary = false) }
        onBlockActivated(started.activeBlock, now)
        ensureTickerRunning()
        syncLiveTimerNotification()
    }

    fun togglePauseResume(reasonTag: String? = null) {
        val current = _uiState.value
        val active = current.activeBlock ?: return
        val now = clockUtcMs()
        val updated = if (active.status == BlockStatus.PAUSED) {
            WorkSegmenterEngine.resumeActiveBlock(current.session, resumedAtUtc = now)
        } else {
            WorkSegmenterEngine.pauseActiveBlock(current.session, pausedAtUtc = now, reasonTag = reasonTag)
        }
        _uiState.update { it.copy(session = updated) }
        if (updated.activeBlock?.status == BlockStatus.PAUSED) {
            stopTicker()
        } else {
            ensureTickerRunning()
        }
        syncLiveTimerNotification()
    }

    fun resolveLongPause(resolution: LongPauseResolution) {
        val prompt = _uiState.value.session.activePrompt as? SegmenterPrompt.LongPause ?: return
        val updated = WorkSegmenterEngine.applyLongPauseResolution(
            state = _uiState.value.session,
            pauseDurationSec = prompt.pauseDurationSec,
            resolution = resolution,
        )
        _uiState.update { it.copy(session = updated) }
    }

    fun setExtendScheduleMode(mode: ExtendScheduleMode) {
        _uiState.update { it.copy(extendScheduleMode = mode) }
    }

    fun applyBlockEndAction(action: BlockEndAction) {
        val beforeSession = _uiState.value.session
        val beforeActive = beforeSession.activeBlock ?: return
        val beforeStartedAt = activeBlockStartedAtUtc ?: clockUtcMs()
        val now = clockUtcMs()

        val afterSession = WorkSegmenterEngine.applyBlockEndAction(beforeSession, action)

        // Capture undo snapshot for non-blocking 4-second Undo pill
        val undoLabel = when (action) {
            is BlockEndAction.Extend -> "Extended +${action.addMinutes}m"
            BlockEndAction.KeepGoingStopwatch -> "Stopwatch mode"
            is BlockEndAction.CompleteAndAdvance -> if (action.skipNextBreak) "Skipped break & advanced" else "Completed block"
            is BlockEndAction.ResizeNext -> "Resized next block to ${action.newMinutes}m"
            BlockEndAction.EndSessionEarly -> "Ended session early"
        }

        // Persist finished block(s) to Room + sync_outbox when completing or ending early
        val finishedNow = action is BlockEndAction.CompleteAndAdvance || action is BlockEndAction.EndSessionEarly
        if (finishedNow) {
            val completedBlock = afterSession.blocks.firstOrNull { it.id == beforeActive.id } ?: beforeActive
            val pausesForBlock = afterSession.pauses.filter { it.blockId == beforeActive.id }
            persistBlockAsync(
                block = completedBlock,
                pauses = pausesForBlock,
                startedAtUtc = beforeStartedAt,
                endedAtUtc = now,
            )

            // If user skipped the next break, persist that skipped break segment for daily summary accuracy
            if (action is BlockEndAction.CompleteAndAdvance && action.skipNextBreak) {
                val activeIdx = beforeSession.activeBlockIndex
                val skippedBreak = afterSession.blocks.getOrNull(activeIdx + 1)
                    ?.takeIf { it.kind == SegmentKind.BREAK && it.status == BlockStatus.SKIPPED }
                if (skippedBreak != null) {
                    persistBlockAsync(
                        block = skippedBreak,
                        pauses = emptyList(),
                        startedAtUtc = now,
                        endedAtUtc = now,
                        overrideReason = TerminationReason.SKIPPED,
                    )
                }
            }

            maybeOfferLinkedTaskCompletion(completedBlock, afterSession)
        }

        val nextActive = afterSession.activeBlock
        if (nextActive != null && nextActive.id != beforeActive.id) {
            activeBlockStartedAtUtc = now
            onBlockActivated(nextActive, now)
        } else if (nextActive == null) {
            activeBlockStartedAtUtc = null
            stopTicker()
            liveTimerBridge?.stop()
        }

        val sessionEnded = nextActive == null && afterSession.blocks.none { it.status == BlockStatus.UPCOMING }
        _uiState.update {
            it.copy(
                session = afterSession,
                showDailySummary = sessionEnded || action is BlockEndAction.EndSessionEarly,
                undoDecision = UndoDecisionState(
                    label = undoLabel,
                    previousSession = beforeSession,
                    previousActiveStartedAtUtc = beforeStartedAt,
                ),
            )
        }
        scheduleUndoAutoDismiss()
        if (nextActive != null && nextActive.status != BlockStatus.PAUSED) {
            ensureTickerRunning()
        }
        syncLiveTimerNotification()
    }

    fun undoLastDecision() {
        val undo = _uiState.value.undoDecision ?: return
        undoDismissJob?.cancel()
        activeBlockStartedAtUtc = undo.previousActiveStartedAtUtc
        _uiState.update {
            it.copy(
                session = undo.previousSession,
                undoDecision = null,
                showDailySummary = false,
            )
        }
        if (undo.previousSession.activeBlock != null && undo.previousSession.activeBlock?.status != BlockStatus.PAUSED) {
            ensureTickerRunning()
        }
        syncLiveTimerNotification()
    }

    fun completeActiveBlockEarly() {
        val current = _uiState.value
        val active = current.activeBlock ?: return
        val startedAt = activeBlockStartedAtUtc ?: clockUtcMs()
        val now = clockUtcMs()

        val updated = WorkSegmenterEngine.completeActiveBlockEarly(current.session)
        val completedBlock = updated.blocks.firstOrNull { it.id == active.id } ?: active
        val pausesForBlock = updated.pauses.filter { it.blockId == active.id }
        persistBlockAsync(
            block = completedBlock,
            pauses = pausesForBlock,
            startedAtUtc = startedAt,
            endedAtUtc = now,
            overrideReason = TerminationReason.COMPLETED_EARLY,
        )

        stopTicker()
        liveTimerBridge?.stop()
        activeBlockStartedAtUtc = null
        maybeOfferLinkedTaskCompletion(completedBlock, updated)

        val noMoreUpcoming = updated.blocks.none { it.status == BlockStatus.UPCOMING }
        _uiState.update {
            it.copy(
                session = updated,
                showDailySummary = noMoreUpcoming && updated.activePrompt == null,
            )
        }
    }

    fun resolveEarlyCompletion(resolution: EarlyCompletionResolution) {
        val updated = WorkSegmenterEngine.applyEarlyCompletionResolution(_uiState.value.session, resolution)
        val nextActive = updated.activeBlock
        val now = clockUtcMs()
        if (nextActive != null) {
            activeBlockStartedAtUtc = now
            onBlockActivated(nextActive, now)
            ensureTickerRunning()
        }
        val noMoreUpcoming = nextActive == null && updated.blocks.none { it.status == BlockStatus.UPCOMING }
        _uiState.update {
            it.copy(
                session = updated,
                showDailySummary = noMoreUpcoming,
            )
        }
        syncLiveTimerNotification()
    }

    fun reorderRemainingWorkBlocks(fromBlockId: String, toBlockId: String) {
        _uiState.update { state ->
            state.copy(
                session = WorkSegmenterEngine.reorderRemainingWorkBlocks(state.session, fromBlockId, toBlockId),
            )
        }
    }

    fun moveUpcomingWorkBlock(blockId: String, delta: Int) {
        val upcomingWork = _uiState.value.session.blocks.filter {
            it.kind == SegmentKind.WORK && it.status == BlockStatus.UPCOMING
        }
        val idx = upcomingWork.indexOfFirst { it.id == blockId }
        val targetIdx = idx + delta
        if (idx < 0 || targetIdx !in upcomingWork.indices) return
        reorderRemainingWorkBlocks(upcomingWork[idx].id, upcomingWork[targetIdx].id)
    }

    fun resizeRemainingBlock(blockId: String, newMinutes: Int) {
        _uiState.update { state ->
            state.copy(
                session = WorkSegmenterEngine.resizeRemainingBlock(state.session, blockId, newMinutes),
                editingWorkBlockId = null,
            )
        }
    }

    fun overrideBreak(breakBlockId: String, override: BreakOverride) {
        _uiState.update { state ->
            state.copy(
                session = WorkSegmenterEngine.overrideBreak(state.session, breakBlockId, override),
                editingBreakBlockId = null,
            )
        }
    }

    fun setEditingBreakBlock(blockId: String?) {
        _uiState.update { it.copy(editingBreakBlockId = if (it.editingBreakBlockId == blockId) null else blockId) }
    }

    fun setEditingWorkBlock(blockId: String?) {
        _uiState.update { it.copy(editingWorkBlockId = if (it.editingWorkBlockId == blockId) null else blockId) }
    }

    fun setShowWindowEditor(show: Boolean) {
        _uiState.update { it.copy(showWindowEditor = show) }
    }

    fun setShowPullTasksSheet(show: Boolean) {
        _uiState.update { it.copy(showPullTasksSheet = show) }
    }

    fun dismissDailySummary() {
        _uiState.update { it.copy(showDailySummary = false) }
    }

    fun openDailySummary() {
        _uiState.update { it.copy(showDailySummary = true) }
    }

    fun confirmCompleteLinkedTask(onCompleteTask: (String) -> Unit) {
        val offer = _uiState.value.linkedTaskCompletionOffer ?: return
        onCompleteTask(offer.taskId)
        _uiState.update {
            it.copy(
                linkedTaskCompletionOffer = null,
                infoBanner = "Marked \"${offer.taskTitle}\" completed in Tasks",
            )
        }
    }

    fun dismissLinkedTaskCompletionOffer() {
        _uiState.update { it.copy(linkedTaskCompletionOffer = null) }
    }

    fun dismissInfoBanner() {
        _uiState.update { it.copy(infoBanner = null) }
    }

    /**
     * Deterministic tick entry point (called every 1s by the coroutine loop or directly in JVM unit tests).
     */
    fun advanceTimerBy(elapsedSec: Long) {
        if (elapsedSec <= 0L) return
        val current = _uiState.value
        val active = current.activeBlock ?: return
        if (active.status == BlockStatus.PAUSED) return

        val next = WorkSegmenterEngine.tick(current.session, elapsedSec)
        _uiState.update { it.copy(session = next) }
        syncLiveTimerNotification()
    }

    private fun onBlockActivated(block: ScheduledBlock?, startedAtUtc: Long) {
        val taskId = block?.takeIf { it.kind == SegmentKind.WORK }?.taskId ?: return
        scope.launch {
            taskRepository.markFirstStartedIfNull(taskId, startedAtUtc, startedAtUtc)
        }
    }

    private fun maybeOfferLinkedTaskCompletion(completedBlock: ScheduledBlock, afterSession: SegmenterSessionState) {
        if (completedBlock.kind != SegmentKind.WORK) return
        val taskId = completedBlock.taskId ?: return
        val hasMoreWorkForTask = afterSession.blocks.any {
            it.kind == SegmentKind.WORK &&
                it.taskId == taskId &&
                (it.status == BlockStatus.UPCOMING || it.status == BlockStatus.ACTIVE || it.status == BlockStatus.PAUSED)
        }
        if (!hasMoreWorkForTask) {
            _uiState.update {
                it.copy(
                    linkedTaskCompletionOffer = LinkedTaskCompletionOffer(
                        taskId = taskId,
                        taskTitle = completedBlock.title,
                    ),
                )
            }
        }
    }

    private fun persistBlockAsync(
        block: ScheduledBlock,
        pauses: List<com.hyder.tudu.shared.FocusPauseEntry>,
        startedAtUtc: Long,
        endedAtUtc: Long,
        overrideReason: TerminationReason? = null,
    ) {
        scope.launch {
            focusRepository.persistBlock(
                block = block,
                pausesForBlock = pauses,
                startedAtUtc = startedAtUtc,
                endedAtUtc = endedAtUtc,
                tzIana = tzIanaProvider(),
                cutoffHour = cutoffHour,
                overrideReason = overrideReason,
            )
        }
    }

    private fun ensureTickerRunning() {
        if (!enableRealtimeTicker) return
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val active = _uiState.value.activeBlock
                if (active == null || active.status == BlockStatus.PAUSED) {
                    break
                }
                advanceTimerBy(1L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun scheduleUndoAutoDismiss() {
        undoDismissJob?.cancel()
        if (!enableRealtimeTicker) return
        undoDismissJob = scope.launch {
            delay(4000L)
            _uiState.update { it.copy(undoDecision = null) }
        }
    }

    private fun syncLiveTimerNotification() {
        val bridge = liveTimerBridge ?: return
        val state = _uiState.value
        val active = state.activeBlock
        if (active == null) {
            bridge.stop()
            return
        }
        val nextLabel = state.nextBlockAfterActive?.let { next ->
            if (next.kind == SegmentKind.BREAK) "${next.plannedMinutes}m Break" else next.title
        }
        bridge.startOrUpdate(
            LiveTimerSnapshot(
                blockTitle = active.title,
                totalSeconds = active.plannedSec,
                elapsedSeconds = active.actualActiveSec,
                remainingSeconds = active.remainingSec,
                isOvertime = active.status == BlockStatus.OVERTIME,
                overtimeSeconds = active.overtimeSec,
                isPaused = active.status == BlockStatus.PAUSED,
                isBreak = active.kind == SegmentKind.BREAK,
                nextBlockLabel = nextLabel,
            ),
        )
    }

    private fun currentTodayLogicalDate(): String =
        Temporal.computeLogicalDate(clockUtcMs(), tzIanaProvider(), cutoffHour)

    @OptIn(ExperimentalTime::class)
    private fun currentMinuteOfDay(): Int {
        val tz = runCatching { TimeZone.of(tzIanaProvider()) }.getOrDefault(TimeZone.of(Temporal.DEFAULT_TZ_IANA))
        val local = Instant.fromEpochMilliseconds(clockUtcMs()).toLocalDateTime(tz)
        return local.hour * 60 + local.minute
    }
}
