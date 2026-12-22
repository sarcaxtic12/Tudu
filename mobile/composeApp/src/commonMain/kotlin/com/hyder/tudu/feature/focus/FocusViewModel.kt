package com.hyder.tudu.feature.focus

import com.hyder.tudu.core.designsystem.ActiveTimerMiniBarState
import com.hyder.tudu.data.DailySessionSummary
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.BlockStatus
import com.hyder.tudu.shared.BreakOverride
import com.hyder.tudu.shared.EarlyCompletionResolution
import com.hyder.tudu.shared.ExtendScheduleMode
import com.hyder.tudu.shared.FocusPauseEntry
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
import com.hyder.tudu.shared.TaskFocusPreferences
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

data class PendingBlockPersist(
    val completedBlock: ScheduledBlock,
    val pauses: List<FocusPauseEntry>,
    val startedAtUtc: Long,
    val endedAtUtc: Long,
    val overrideReason: TerminationReason? = null,
    val skippedBreak: ScheduledBlock? = null,
    val linkedTaskOffer: LinkedTaskCompletionOffer? = null,
)

data class UndoDecisionState(
    val label: String,
    val previousSession: SegmenterSessionState,
    val previousActiveStartedAtUtc: Long?,
    val pendingPersist: PendingBlockPersist? = null,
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
    val breakDurationOverrides: Map<Int, Int> = emptyMap(),
    val earlyFinishBankedMinutes: Int = 0,
    val editingBreakSlotIndex: Int? = null,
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

    val activeWorkBlockOrdinal: Int?
        get() {
            val active = activeBlock ?: return null
            if (active.kind != SegmentKind.WORK) return null
            val idx = session.blocks
                .filter { it.kind == SegmentKind.WORK }
                .indexOfFirst { it.id == active.id }
            return if (idx >= 0) idx + 1 else null
        }

    val breakBankMinutes: Int
        get() = session.breakBankMinutes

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

    val nextWorkBlockAfterActive: ScheduledBlock?
        get() {
            val activeIdx = session.activeBlockIndex
            val startIdx = if (activeIdx >= 0) activeIdx + 1 else 0
            return session.blocks.drop(startIdx).firstOrNull {
                it.kind == SegmentKind.WORK && it.status == BlockStatus.UPCOMING
            }
        }

    val activeTimerMiniBar: ActiveTimerMiniBarState?
        get() {
            val block = activeBlock ?: return null
            val isOvertime = block.status == BlockStatus.OVERTIME || (block.status == BlockStatus.PAUSED && block.overtimeSec > 0L)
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
    private val userSettingsRepository: UserSettingsRepository? = null,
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
    private var observedLogicalDate: String = currentTodayLogicalDate()
    private var lastObservedFocusPrefs: TaskFocusPreferences? = null
    private var activeBlockStartedAtUtc: Long? = null
    private var lastWallClockTickUtcMs: Long? = null
    private var dynamicBlockSeq: Long = 0L
    private var tickerJob: Job? = null
    private var undoCommitJob: Job? = null
    private var summaryObserveJob: Job? = null

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<FocusUiState> = _uiState.asStateFlow()

    init {
        observeDailySummary()
        observeUserSettings()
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
                logicalDate = observedLogicalDate,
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
        observedLogicalDate = logicalDate
        summaryObserveJob = scope.launch {
            focusRepository.observeSegmentsForLogicalDate(logicalDate).collect { segments ->
                val summary = FocusRepository.computeDailySummary(logicalDate, segments)
                _uiState.update { it.copy(dailySummary = summary) }
            }
        }
    }

    private fun observeUserSettings() {
        val repo = userSettingsRepository ?: return
        scope.launch {
            repo.observeSettings().collect { doc ->
                val prefs = doc.preferences
                val prev = lastObservedFocusPrefs
                lastObservedFocusPrefs = prefs

                val cutoffChanged = prefs.logicalDayCutoffHour != cutoffHour
                cutoffHour = prefs.logicalDayCutoffHour.coerceIn(0, 12)
                lateStartDefaultAction = LateStartDefaultAction.fromWire(prefs.lateStartDefaultAction)

                val resolvedMode = resolveScheduleMode(prefs.defaultScheduleMode)
                val resolvedWorkBlockMin = prefs.defaultWorkBlockMinutes.coerceIn(5, 120)
                val resolvedBreakMin = prefs.defaultBreakMinutes.coerceIn(1, 30)
                val resolvedLateThreshold = prefs.lateStartSilentThresholdMinutes.coerceIn(0, 30)
                val resolvedStartMin = prefs.workWindowStartMinute.coerceIn(0, 23 * 60)
                val resolvedEndMin = prefs.workWindowEndMinute.coerceIn(resolvedStartMin + 30, 24 * 60 - 1)

                val current = _uiState.value
                val baseConfig = current.session.config
                val updatedConfig = baseConfig.copy(
                    window = if (prev == null ||
                        prev.workWindowStartMinute != prefs.workWindowStartMinute ||
                        prev.workWindowEndMinute != prefs.workWindowEndMinute
                    ) {
                        WorkWindow(resolvedStartMin, resolvedEndMin)
                    } else {
                        baseConfig.window
                    },
                    mode = if (prev == null || prev.defaultScheduleMode != prefs.defaultScheduleMode) {
                        resolvedMode
                    } else {
                        baseConfig.mode
                    },
                    roundRobinQuantumMinutes = resolvedWorkBlockMin,
                    defaultBreakMinutes = resolvedBreakMin,
                    lateStartSilentThresholdMinutes = resolvedLateThreshold,
                    breakDurationOverrides = current.breakDurationOverrides,
                    earlyFinishBankedMinutes = current.earlyFinishBankedMinutes,
                )

                if (updatedConfig != baseConfig) {
                    val nextSession = if (canRebuildFullSchedule(current.session) && current.queuedTasks.isNotEmpty()) {
                        WorkSegmenterEngine.buildSchedule(updatedConfig, current.queuedTasks)
                    } else {
                        current.session.copy(config = updatedConfig)
                    }
                    _uiState.update { it.copy(session = nextSession) }
                }

                if (cutoffChanged) {
                    observeDailySummary()
                }
            }
        }
    }

    private fun resolveScheduleMode(raw: String): ScheduleMode {
        val normalized = raw.trim().uppercase()
        return when (normalized) {
            "FOCUS", "CONSECUTIVE" -> ScheduleMode.FOCUS
            else -> ScheduleMode.ROUND_ROBIN
        }
    }

    /**
     * Re-subscribes daily summary observer and clears ephemeral daily break overrides / banked
     * minutes when the logical day rolls past cutoff (default 04:00).
     */
    fun refreshLogicalDay() {
        val today = currentTodayLogicalDate()
        if (today != observedLogicalDate) {
            _uiState.update { current ->
                val clearedConfig = current.session.config.copy(
                    perBreakOverrides = emptyMap(),
                    breakDurationOverrides = emptyMap(),
                    earlyFinishBankedMinutes = 0,
                )
                val clearedSession = if (canRebuildFullSchedule(current.session) && current.queuedTasks.isNotEmpty()) {
                    WorkSegmenterEngine.buildSchedule(clearedConfig, current.queuedTasks)
                } else {
                    current.session.copy(
                        config = clearedConfig,
                        bankedBufferSec = 0L,
                        earlyFinishBankedMinutes = 0,
                    )
                }
                current.copy(
                    session = clearedSession,
                    breakDurationOverrides = emptyMap(),
                    earlyFinishBankedMinutes = 0,
                    editingBreakSlotIndex = null,
                    editingBreakBlockId = null,
                )
            }
            observeDailySummary()
        }
    }

    /**
     * Resyncs active block elapsed time against real wall-clock delta after returning from Doze/background.
     */
    fun resyncWallClockElapsed() {
        val active = _uiState.value.activeBlock ?: return
        if (active.status == BlockStatus.PAUSED) return
        val last = lastWallClockTickUtcMs ?: return
        val now = clockUtcMs()
        val elapsedSec = ((now - last) / 1000L).coerceAtLeast(0L)
        if (elapsedSec > 0L) {
            lastWallClockTickUtcMs = last + elapsedSec * 1000L
            advanceTimerBy(elapsedSec)
        }
    }

    private fun canRebuildFullSchedule(session: SegmenterSessionState): Boolean =
        session.activeBlock == null && session.blocks.none {
            it.status == BlockStatus.COMPLETED || it.status == BlockStatus.SKIPPED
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
        if (canRebuildFullSchedule(current.session) && current.queuedTasks.isNotEmpty()) {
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
        userSettingsRepository?.let { repo ->
            scope.launch {
                repo.updatePreferences(clockUtcMs()) {
                    it.copy(
                        workWindowStartMinute = safeStart,
                        workWindowEndMinute = safeEnd,
                        defaultBreakMinutes = safeBreak,
                    )
                }
            }
        }
        val current = _uiState.value
        val updatedConfig = current.session.config.copy(
            window = WorkWindow(safeStart, safeEnd),
            defaultBreakMinutes = safeBreak,
        )
        val nextSession = if (canRebuildFullSchedule(current.session) && current.queuedTasks.isNotEmpty()) {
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
        val nextSession = if (canRebuildFullSchedule(current.session) && current.queuedTasks.isNotEmpty()) {
            WorkSegmenterEngine.buildSchedule(nextConfig, current.queuedTasks)
        } else {
            current.session.copy(config = nextConfig)
        }
        _uiState.update { it.copy(session = nextSession) }
    }

    fun queueTask(task: TaskItem) {
        val minutes = ((task.estimatedSec ?: 1800) / 60).coerceIn(5, 240)
        val input = SegmenterTaskInput(
            taskId = task.id,
            title = task.title,
            estimatedMinutes = minutes,
            priority = task.priority.value,
        )
        val current = _uiState.value
        if (current.queuedTasks.any { it.taskId == task.id } &&
            current.session.blocks.any { it.taskId == task.id && it.status == BlockStatus.UPCOMING }
        ) {
            _uiState.update { it.copy(infoBanner = "\"${task.title}\" is already in today's schedule") }
            return
        }

        val updatedQueue = current.queuedTasks.filterNot { it.taskId == task.id } + input
        if (canRebuildFullSchedule(current.session)) {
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
            val lastEnd = current.session.blocks.lastOrNull()?.endMinuteOfDay ?: current.session.config.window.startMinuteOfDay
            val defaultBreak = current.session.config.defaultBreakMinutes
            val appended = mutableListOf<ScheduledBlock>()
            var cursor = lastEnd
            if (current.session.blocks.isNotEmpty() && defaultBreak > 0) {
                val nextBreakSlot = (current.session.blocks.mapNotNull { it.breakSlotIndex }.maxOrNull() ?: -1) + 1
                appended.add(
                    ScheduledBlock(
                        id = "break-add-${++dynamicBlockSeq}",
                        kind = SegmentKind.BREAK,
                        taskId = null,
                        title = "${defaultBreak}m Break · Auto",
                        plannedSec = defaultBreak * 60L,
                        startMinuteOfDay = cursor,
                        endMinuteOfDay = cursor + defaultBreak,
                        breakSlotIndex = nextBreakSlot,
                    ),
                )
                cursor += defaultBreak
            }
            appended.add(
                ScheduledBlock(
                    id = "work-add-${++dynamicBlockSeq}-${task.id}",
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

    fun startFocusOnTask(task: TaskItem) {
        val current = _uiState.value
        val minutes = ((task.estimatedSec ?: 1800) / 60).coerceIn(5, 240)
        val input = SegmenterTaskInput(
            taskId = task.id,
            title = task.title,
            estimatedMinutes = minutes,
            priority = task.priority.value,
        )
        if (canRebuildFullSchedule(current.session)) {
            val updatedQueue = listOf(input) + current.queuedTasks.filterNot { it.taskId == task.id }
            val built = WorkSegmenterEngine.buildSchedule(current.session.config, updatedQueue)
            _uiState.update { it.copy(queuedTasks = updatedQueue, session = built) }
            startSessionOrNextBlock(evaluateLateStart = false)
        } else {
            queueTask(task)
            if (current.session.activeBlock == null) {
                startSessionOrNextBlock(evaluateLateStart = false)
            }
        }
    }

    fun pullTasksIntoSchedule(tasks: List<TaskItem>) {
        if (tasks.isEmpty()) return
        val current = _uiState.value
        if (canRebuildFullSchedule(current.session)) {
            val inputs = tasks.map { t ->
                SegmenterTaskInput(
                    taskId = t.id,
                    title = t.title,
                    estimatedMinutes = ((t.estimatedSec ?: 1800) / 60).coerceIn(5, 240),
                    priority = t.priority.value,
                )
            }
            val merged = (current.queuedTasks + inputs).distinctBy { it.taskId }
            val built = WorkSegmenterEngine.buildSchedule(current.session.config, merged)
            _uiState.update {
                it.copy(
                    queuedTasks = merged,
                    session = built,
                    showPullTasksSheet = false,
                )
            }
        } else {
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
        lastWallClockTickUtcMs = now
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
        lastWallClockTickUtcMs = now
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
            lastWallClockTickUtcMs = now
            WorkSegmenterEngine.resumeActiveBlock(current.session, resumedAtUtc = now)
        } else {
            lastWallClockTickUtcMs = null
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
        // Flush any prior un-undone decision before applying a new one
        flushPendingCommit()

        val rawBeforeSession = _uiState.value.session
        val beforeActive = rawBeforeSession.activeBlock ?: return
        val beforeStartedAt = activeBlockStartedAtUtc ?: clockUtcMs()
        val now = clockUtcMs()

        // If completing while currently paused, close the open pause cleanly so pausedTotalSec is exact
        val sessionForAction = if (beforeActive.status == BlockStatus.PAUSED &&
            (action is BlockEndAction.CompleteAndAdvance || action is BlockEndAction.EndSessionEarly)
        ) {
            closeOpenPauseIfAny(rawBeforeSession, beforeActive.id, now)
        } else {
            rawBeforeSession
        }

        val afterSession = WorkSegmenterEngine.applyBlockEndAction(sessionForAction, action)

        val undoLabel = when (action) {
            is BlockEndAction.Extend -> "Extended +${action.addMinutes}m"
            BlockEndAction.KeepGoingStopwatch -> "Stopwatch mode"
            is BlockEndAction.CompleteAndAdvance -> if (action.skipNextBreak) "Skipped break & advanced" else "Completed block"
            is BlockEndAction.ResizeNext -> "Resized next block to ${action.newMinutes}m"
            BlockEndAction.EndSessionEarly -> "Ended session early"
        }

        val finishedNow = action is BlockEndAction.CompleteAndAdvance || action is BlockEndAction.EndSessionEarly
        val pendingPersist = if (finishedNow) {
            val completedBlock = afterSession.blocks.firstOrNull { it.id == beforeActive.id } ?: beforeActive
            val pausesForBlock = afterSession.pauses.filter { it.blockId == beforeActive.id }
            val skippedBreak = if (action is BlockEndAction.CompleteAndAdvance && action.skipNextBreak) {
                val activeIdx = sessionForAction.activeBlockIndex
                afterSession.blocks.getOrNull(activeIdx + 1)
                    ?.takeIf { it.kind == SegmentKind.BREAK && it.status == BlockStatus.SKIPPED }
            } else {
                null
            }
            val offer = computeLinkedTaskCompletionOffer(completedBlock, afterSession)
            PendingBlockPersist(
                completedBlock = completedBlock,
                pauses = pausesForBlock,
                startedAtUtc = beforeStartedAt,
                endedAtUtc = now,
                skippedBreak = skippedBreak,
                linkedTaskOffer = offer,
            )
        } else {
            null
        }

        val nextActive = afterSession.activeBlock
        if (nextActive != null && nextActive.id != beforeActive.id) {
            activeBlockStartedAtUtc = now
            lastWallClockTickUtcMs = now
            onBlockActivated(nextActive, now)
        } else if (nextActive == null) {
            activeBlockStartedAtUtc = null
            lastWallClockTickUtcMs = null
            stopTicker()
            liveTimerBridge?.stop()
        } else {
            lastWallClockTickUtcMs = now
        }

        val sessionEnded = nextActive == null && afterSession.blocks.none { it.status == BlockStatus.UPCOMING }
        _uiState.update {
            it.copy(
                session = afterSession,
                showDailySummary = sessionEnded || action is BlockEndAction.EndSessionEarly,
                undoDecision = UndoDecisionState(
                    label = undoLabel,
                    previousSession = rawBeforeSession,
                    previousActiveStartedAtUtc = beforeStartedAt,
                    pendingPersist = pendingPersist,
                ),
            )
        }

        if (enableRealtimeTicker) {
            scheduleUndoCommitWindow()
        } else {
            // In deterministic non-realtime tests, keep pendingPersist reversible while undoDecision is visible,
            // or allow explicit flushPendingCommit() — if there is no realtime timer, commit immediately ONLY
            // when a subsequent action or flushPendingCommit() runs so Undo stays 100% side-effect-free!
        }

        if (nextActive != null && nextActive.status != BlockStatus.PAUSED) {
            ensureTickerRunning()
        }
        syncLiveTimerNotification()
    }

    /**
     * Reverts the latest Block-End decision within the 4-second Undo window with ZERO
     * duplicate Room/outbox persistence.
     */
    fun undoLastDecision() {
        val undo = _uiState.value.undoDecision ?: return
        undoCommitJob?.cancel()
        activeBlockStartedAtUtc = undo.previousActiveStartedAtUtc
        lastWallClockTickUtcMs = if (undo.previousSession.activeBlock?.status != BlockStatus.PAUSED) clockUtcMs() else null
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

    /**
     * Commits any deferred Block-End persistence immediately (called when 4s Undo window expires,
     * before a subsequent decision, or when app transitions to background).
     */
    fun flushPendingCommit() {
        undoCommitJob?.cancel()
        val undo = _uiState.value.undoDecision ?: return
        val pending = undo.pendingPersist
        _uiState.update {
            it.copy(
                undoDecision = null,
                linkedTaskCompletionOffer = pending?.linkedTaskOffer ?: it.linkedTaskCompletionOffer,
            )
        }
        if (pending != null) {
            persistBlockAsync(
                block = pending.completedBlock,
                pauses = pending.pauses,
                startedAtUtc = pending.startedAtUtc,
                endedAtUtc = pending.endedAtUtc,
                overrideReason = pending.overrideReason,
            )
            pending.skippedBreak?.let { skipped ->
                persistBlockAsync(
                    block = skipped,
                    pauses = emptyList(),
                    startedAtUtc = pending.endedAtUtc,
                    endedAtUtc = pending.endedAtUtc,
                    overrideReason = TerminationReason.SKIPPED,
                )
            }
        }
    }

    fun completeActiveBlockEarly() {
        flushPendingCommit()
        val current = _uiState.value
        val active = current.activeBlock ?: return
        val startedAt = activeBlockStartedAtUtc ?: clockUtcMs()
        val now = clockUtcMs()

        // If block was already in overtime (even if paused), finish via CompleteAndAdvance as COMPLETED_OVERTIME
        if (active.status == BlockStatus.OVERTIME || active.overtimeSec > 0L) {
            applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
            return
        }

        val sessionClosed = if (active.status == BlockStatus.PAUSED) {
            closeOpenPauseIfAny(current.session, active.id, now)
        } else {
            current.session
        }

        val updated = WorkSegmenterEngine.completeActiveBlockEarly(sessionClosed)
        val reclaimedSec = if (active.kind == SegmentKind.WORK) {
            (active.plannedSec - active.actualActiveSec).coerceAtLeast(0L)
        } else {
            0L
        }
        val reclaimedMin = (reclaimedSec / 60L).toInt()
        val nextEarlyBankedMin = current.earlyFinishBankedMinutes + reclaimedMin
        val updatedWithBank = updated.copy(
            config = updated.config.copy(earlyFinishBankedMinutes = nextEarlyBankedMin),
            earlyFinishBankedMinutes = nextEarlyBankedMin,
        )
        val completedBlock = updatedWithBank.blocks.firstOrNull { it.id == active.id } ?: active
        val pausesForBlock = updatedWithBank.pauses.filter { it.blockId == active.id }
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
        lastWallClockTickUtcMs = null

        val offer = computeLinkedTaskCompletionOffer(completedBlock, updatedWithBank)
        val noMoreUpcoming = updatedWithBank.blocks.none { it.status == BlockStatus.UPCOMING }
        _uiState.update {
            it.copy(
                session = updatedWithBank,
                earlyFinishBankedMinutes = nextEarlyBankedMin,
                showDailySummary = noMoreUpcoming && updatedWithBank.activePrompt == null,
                linkedTaskCompletionOffer = offer ?: it.linkedTaskCompletionOffer,
            )
        }
    }

    fun resolveEarlyCompletion(resolution: EarlyCompletionResolution) {
        val current = _uiState.value
        val prompt = current.session.activePrompt as? SegmenterPrompt.EarlyCompletion
        val promptReclaimedMin = ((prompt?.reclaimedSec ?: 0L) / 60L).toInt()
        val updated = WorkSegmenterEngine.applyEarlyCompletionResolution(current.session, resolution)
        val nextEarlyBankedMin = when (resolution) {
            EarlyCompletionResolution.START_NEXT_EARLY ->
                (current.earlyFinishBankedMinutes - promptReclaimedMin).coerceAtLeast(0)
            EarlyCompletionResolution.BANK_BUFFER ->
                maxOf(current.earlyFinishBankedMinutes, updated.earlyFinishBankedMinutes)
            EarlyCompletionResolution.KEEP_SCHEDULE ->
                current.earlyFinishBankedMinutes
        }
        val syncedSession = updated.copy(
            config = updated.config.copy(earlyFinishBankedMinutes = nextEarlyBankedMin),
            earlyFinishBankedMinutes = nextEarlyBankedMin,
        )
        val nextActive = syncedSession.activeBlock
        val now = clockUtcMs()
        if (nextActive != null) {
            activeBlockStartedAtUtc = now
            lastWallClockTickUtcMs = now
            onBlockActivated(nextActive, now)
            ensureTickerRunning()
        }
        val noMoreUpcoming = nextActive == null && syncedSession.blocks.none { it.status == BlockStatus.UPCOMING }
        _uiState.update {
            it.copy(
                session = syncedSession,
                earlyFinishBankedMinutes = nextEarlyBankedMin,
                showDailySummary = noMoreUpcoming,
            )
        }
        syncLiveTimerNotification()
    }

    fun extendActiveBlockBy(minutes: Int) {
        if (minutes <= 0) return
        applyBlockEndAction(BlockEndAction.Extend(minutes, _uiState.value.extendScheduleMode))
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
            val updated = WorkSegmenterEngine.overrideBreak(state.session, breakBlockId, override)
            state.copy(
                session = updated,
                breakDurationOverrides = updated.config.breakDurationOverrides,
                editingBreakBlockId = null,
                editingBreakSlotIndex = null,
            )
        }
    }

    fun setBreakOverride(slotIndex: Int, minutes: Int) {
        val clamped = minutes.coerceIn(0, 60)
        _uiState.update { state ->
            val updated = WorkSegmenterEngine.overrideBreakDuration(state.session, slotIndex, clamped)
            state.copy(
                session = updated,
                breakDurationOverrides = updated.config.breakDurationOverrides,
                editingBreakSlotIndex = null,
                editingBreakBlockId = null,
            )
        }
    }

    fun clearBreakOverride(slotIndex: Int) {
        _uiState.update { state ->
            val updated = WorkSegmenterEngine.overrideBreakDuration(state.session, slotIndex, null)
            state.copy(
                session = updated,
                breakDurationOverrides = updated.config.breakDurationOverrides,
                editingBreakSlotIndex = null,
                editingBreakBlockId = null,
            )
        }
    }

    fun openBreakStepper(slotIndex: Int) {
        _uiState.update {
            it.copy(editingBreakSlotIndex = if (it.editingBreakSlotIndex == slotIndex) null else slotIndex)
        }
    }

    fun closeBreakStepper() {
        _uiState.update { it.copy(editingBreakSlotIndex = null) }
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
     * Advances the active timer by [elapsedSec].
     * Only pushes Live Update FGS notification updates on state transitions (e.g. entering overtime)
     * rather than thrashing AlarmManager/FGS every 1 second while the OS chronometer counts natively.
     */
    fun advanceTimerBy(elapsedSec: Long) {
        if (elapsedSec <= 0L) return
        val current = _uiState.value
        val beforeActive = current.activeBlock ?: return
        if (beforeActive.status == BlockStatus.PAUSED) return

        val next = WorkSegmenterEngine.tick(current.session, elapsedSec)
        val afterActive = next.activeBlock
        _uiState.update { it.copy(session = next) }

        val crossedIntoOvertime = beforeActive.status != BlockStatus.OVERTIME && afterActive?.status == BlockStatus.OVERTIME
        if (crossedIntoOvertime) {
            syncLiveTimerNotification()
        }
    }

    private fun closeOpenPauseIfAny(
        session: SegmenterSessionState,
        blockId: String,
        nowUtc: Long,
    ): SegmenterSessionState {
        val openIdx = session.pauses.indexOfLast { it.blockId == blockId && it.resumedAtUtc == null }
        if (openIdx < 0) return session
        val closedPause = session.pauses[openIdx].copy(resumedAtUtc = nowUtc)
        val updatedPauses = session.pauses.toMutableList().apply { this[openIdx] = closedPause }
        val blockIdx = session.blocks.indexOfFirst { it.id == blockId }
        val updatedBlocks = if (blockIdx >= 0) {
            val b = session.blocks[blockIdx]
            session.blocks.toMutableList().apply {
                this[blockIdx] = b.copy(pausedTotalSec = b.pausedTotalSec + closedPause.durationSec)
            }
        } else {
            session.blocks
        }
        return session.copy(blocks = updatedBlocks, pauses = updatedPauses)
    }

    private fun onBlockActivated(block: ScheduledBlock?, startedAtUtc: Long) {
        val taskId = block?.takeIf { it.kind == SegmentKind.WORK }?.taskId ?: return
        scope.launch {
            taskRepository.markFirstStartedIfNull(taskId, startedAtUtc, startedAtUtc)
        }
    }

    private fun computeLinkedTaskCompletionOffer(
        completedBlock: ScheduledBlock,
        afterSession: SegmenterSessionState,
    ): LinkedTaskCompletionOffer? {
        if (completedBlock.kind != SegmentKind.WORK) return null
        val taskId = completedBlock.taskId ?: return null
        val hasMoreWorkForTask = afterSession.blocks.any {
            it.kind == SegmentKind.WORK &&
                it.taskId == taskId &&
                (it.status == BlockStatus.UPCOMING || it.status == BlockStatus.ACTIVE || it.status == BlockStatus.PAUSED)
        }
        return if (!hasMoreWorkForTask) {
            LinkedTaskCompletionOffer(taskId = taskId, taskTitle = completedBlock.title)
        } else {
            null
        }
    }

    private fun persistBlockAsync(
        block: ScheduledBlock,
        pauses: List<FocusPauseEntry>,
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
        lastWallClockTickUtcMs = clockUtcMs()
        tickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val active = _uiState.value.activeBlock
                if (active == null || active.status == BlockStatus.PAUSED) {
                    break
                }
                val now = clockUtcMs()
                val last = lastWallClockTickUtcMs ?: now
                val deltaSec = ((now - last) / 1000L).coerceAtLeast(1L)
                lastWallClockTickUtcMs = last + deltaSec * 1000L
                advanceTimerBy(deltaSec)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun scheduleUndoCommitWindow() {
        undoCommitJob?.cancel()
        undoCommitJob = scope.launch {
            delay(4000L)
            flushPendingCommit()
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
                isOvertime = active.status == BlockStatus.OVERTIME || active.overtimeSec > 0L,
                overtimeSeconds = active.overtimeSec,
                isPaused = active.status == BlockStatus.PAUSED,
                isBreak = active.kind == SegmentKind.BREAK,
                nextBlockLabel = nextLabel,
            ),
        )
    }

    private fun currentTodayLogicalDate(): String =
        Temporal.computeLogicalDate(clockUtcMs(), tzIanaProvider(), cutoffHour)

    private fun currentMinuteOfDay(): Int =
        Temporal.localMinuteOfDay(clockUtcMs(), tzIanaProvider())
}
