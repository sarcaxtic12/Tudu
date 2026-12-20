package com.hyder.tudu.shared

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Deterministic, platform-agnostic Work Segmenter scheduling and live recalculation engine.
 * Implements SPEC.md §3.1 and §3.2 completely without UI or OS dependencies.
 */
enum class ScheduleMode {
    ROUND_ROBIN,
    FOCUS,
}

enum class SegmentKind {
    WORK,
    BREAK,
}

enum class BlockStatus {
    UPCOMING,
    ACTIVE,
    PAUSED,
    OVERTIME,
    COMPLETED,
    SKIPPED,
    ABANDONED,
}

enum class TerminationReason(val wireValue: String) {
    COMPLETED_ON_TIME("completed_on_time"),
    COMPLETED_EARLY("completed_early"),
    COMPLETED_OVERTIME("completed_overtime"),
    ABANDONED("abandoned"),
    SKIPPED("skipped"),
}

sealed class BreakOverride {
    data class Minutes(val minutes: Int) : BreakOverride() {
        init {
            require(minutes in 1..60) { "Break override must be 1..60 minutes, got $minutes" }
        }
    }
    data object Skip : BreakOverride()
}

data class WorkWindow(
    val startMinuteOfDay: Int, // e.g. 9 * 60 = 540
    val endMinuteOfDay: Int, // e.g. 17 * 60 + 30 = 1050
) {
    init {
        require(startMinuteOfDay in 0..1439) { "Invalid startMinuteOfDay: $startMinuteOfDay" }
        require(endMinuteOfDay > startMinuteOfDay) { "endMinuteOfDay must exceed startMinuteOfDay" }
    }

    val durationMinutes: Int get() = endMinuteOfDay - startMinuteOfDay
}

data class SegmenterTaskInput(
    val taskId: String,
    val title: String,
    val estimatedMinutes: Int,
    val priority: Int = 3,
) {
    init {
        require(estimatedMinutes > 0) { "Task estimatedMinutes must be positive" }
    }
}

data class SegmenterConfig(
    val window: WorkWindow,
    val mode: ScheduleMode = ScheduleMode.ROUND_ROBIN,
    val defaultBreakMinutes: Int = 10,
    val roundRobinQuantumMinutes: Int = 30,
    val lateStartSilentThresholdMinutes: Int = 5,
    val longPausePromptThresholdSeconds: Long = 300L,
    val smallTailMergeThresholdMinutes: Int = 10,
    val minWorkBlockMinutes: Int = 5,
    val perBreakOverrides: Map<Int, BreakOverride> = emptyMap(), // keyed by break slot index (0-based)
    val breakDurationOverrides: Map<Int, Int> = emptyMap(), // keyed by break slot index (0 = skip, >0 = custom minutes)
    val earlyFinishBankedMinutes: Int = 0,
)

data class FocusPauseEntry(
    val id: String,
    val blockId: String,
    val pausedAtUtc: Long,
    val resumedAtUtc: Long? = null,
    val reasonTag: String? = null,
) {
    val durationSec: Long
        get() = if (resumedAtUtc != null && resumedAtUtc >= pausedAtUtc) (resumedAtUtc - pausedAtUtc) / 1000L else 0L
}

data class ScheduledBlock(
    val id: String,
    val kind: SegmentKind,
    val taskId: String?,
    val title: String,
    val priority: Int = 3,
    val plannedSec: Long,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val status: BlockStatus = BlockStatus.UPCOMING,
    val actualActiveSec: Long = 0L,
    val overtimeSec: Long = 0L,
    val pausedTotalSec: Long = 0L,
    val pauseCount: Int = 0,
    val terminationReason: TerminationReason? = null,
    val isCustomBreak: Boolean = false,
    val isCustomOverride: Boolean = isCustomBreak,
    val breakSlotIndex: Int? = null,
) {
    val plannedMinutes: Int get() = (plannedSec / 60L).toInt()
    val remainingSec: Long get() = (plannedSec - actualActiveSec).coerceAtLeast(0L)
}

sealed class SegmenterPrompt {
    data class Overflow(val overflowMinutes: Int) : SegmenterPrompt()
    data class LateStart(val lateMinutes: Int) : SegmenterPrompt()
    data class LongPause(val blockId: String, val pauseDurationSec: Long) : SegmenterPrompt()
    data class BlockEndDecision(val blockId: String, val overtimeSec: Long) : SegmenterPrompt()
    data class EarlyCompletion(val blockId: String, val reclaimedSec: Long) : SegmenterPrompt()
}

enum class OverflowResolution { EXTEND_END, SCALE_DOWN, DEFER }
enum class LateStartResolution { SHIFT_WINDOW, TRIM_BREAKS, SCALE_BLOCKS }
enum class LongPauseResolution { SHIFT_SCHEDULE, TRIM_BREAKS }
enum class ExtendScheduleMode { SHIFT_DAY, TRIM_NEXT }
enum class EarlyCompletionResolution { START_NEXT_EARLY, BANK_BUFFER, KEEP_SCHEDULE }

sealed class BlockEndAction {
    data class Extend(val addMinutes: Int, val mode: ExtendScheduleMode) : BlockEndAction()
    data object KeepGoingStopwatch : BlockEndAction()
    data class CompleteAndAdvance(val skipNextBreak: Boolean = false) : BlockEndAction()
    data class ResizeNext(val newMinutes: Int) : BlockEndAction()
    data object EndSessionEarly : BlockEndAction()
}

data class SegmenterSessionState(
    val config: SegmenterConfig,
    val blocks: List<ScheduledBlock>,
    val pauses: List<FocusPauseEntry> = emptyList(),
    val activePrompt: SegmenterPrompt? = null,
    val bankedBufferSec: Long = 0L,
    val earlyFinishBankedMinutes: Int = (bankedBufferSec / 60L).toInt(),
    val deferredTaskIds: List<String> = emptyList(),
    val keepGoingStopwatch: Boolean = false,
) {
    val activeBlockIndex: Int
        get() = blocks.indexOfFirst {
            it.status == BlockStatus.ACTIVE || it.status == BlockStatus.PAUSED || it.status == BlockStatus.OVERTIME
        }

    val activeBlock: ScheduledBlock?
        get() = activeBlockIndex.takeIf { it >= 0 }?.let { blocks[it] }

    val projectedEndMinuteOfDay: Int
        get() = blocks.lastOrNull()?.endMinuteOfDay ?: config.window.startMinuteOfDay

    /**
     * Total remaining scheduled break minutes plus any banked early-finish minutes.
     */
    val breakBankMinutes: Int
        get() {
            val remainingBreakMin = blocks
                .filter {
                    it.kind == SegmentKind.BREAK &&
                        (it.status == BlockStatus.UPCOMING || it.status == BlockStatus.ACTIVE || it.status == BlockStatus.PAUSED)
                }
                .sumOf { it.plannedMinutes }
            val bankedMin = maxOf(earlyFinishBankedMinutes, (bankedBufferSec / 60L).toInt())
            return remainingBreakMin + bankedMin
        }
}

object WorkSegmenterEngine {

    /**
     * Hybrid logarithmic work-block card height formula from SPEC.md §3.1:
     * H_work(m) = clamp(68 + 36 * ln(m / 15 + 1), 68, 156) dp
     */
    fun computeWorkBlockHeightDp(minutes: Int): Float {
        val m = minutes.coerceAtLeast(0).toDouble()
        val raw = 68.0 + 36.0 * ln(m / 15.0 + 1.0)
        return raw.coerceIn(68.0, 156.0).toFloat()
    }

    /**
     * Builds the initial interleaved (Round-Robin) or contiguous (Focus) schedule with
     * small-tail merging (<= 10m), auto/custom break connectors, and overflow detection.
     */
    fun buildSchedule(
        config: SegmenterConfig,
        tasks: List<SegmenterTaskInput>,
    ): SegmenterSessionState {
        if (tasks.isEmpty()) {
            val initialBankedMin = config.earlyFinishBankedMinutes.coerceAtLeast(0)
            return SegmenterSessionState(
                config = config,
                blocks = emptyList(),
                bankedBufferSec = initialBankedMin * 60L,
                earlyFinishBankedMinutes = initialBankedMin,
            )
        }

        val rawWorkSlices = when (config.mode) {
            ScheduleMode.FOCUS -> buildFocusSlices(tasks)
            ScheduleMode.ROUND_ROBIN -> buildRoundRobinSlices(tasks, config.roundRobinQuantumMinutes)
        }

        val mergedWorkSlices = mergeSmallTails(rawWorkSlices, config.smallTailMergeThresholdMinutes)
        val scheduled = materializeTimeline(
            workSlices = mergedWorkSlices,
            startMinuteOfDay = config.window.startMinuteOfDay,
            defaultBreakMinutes = config.defaultBreakMinutes,
            perBreakOverrides = config.perBreakOverrides,
            breakDurationOverrides = config.breakDurationOverrides,
        )

        val projectedEnd = scheduled.lastOrNull()?.endMinuteOfDay ?: config.window.startMinuteOfDay
        val overflowMin = projectedEnd - config.window.endMinuteOfDay
        val prompt = if (overflowMin > 0) SegmenterPrompt.Overflow(overflowMin) else null
        val initialBankedMin = config.earlyFinishBankedMinutes.coerceAtLeast(0)

        return SegmenterSessionState(
            config = config,
            blocks = scheduled,
            activePrompt = prompt,
            bankedBufferSec = initialBankedMin * 60L,
            earlyFinishBankedMinutes = initialBankedMin,
        )
    }

    fun applyOverflowResolution(
        state: SegmenterSessionState,
        resolution: OverflowResolution,
    ): SegmenterSessionState {
        val projectedEnd = state.projectedEndMinuteOfDay
        val overflowMin = projectedEnd - state.config.window.endMinuteOfDay
        if (overflowMin <= 0) return state.copy(activePrompt = null)

        return when (resolution) {
            OverflowResolution.EXTEND_END -> {
                val updatedWindow = state.config.window.copy(endMinuteOfDay = projectedEnd)
                state.copy(
                    config = state.config.copy(window = updatedWindow),
                    activePrompt = null,
                )
            }
            OverflowResolution.SCALE_DOWN -> {
                val totalWorkMin = state.blocks.filter { it.kind == SegmentKind.WORK }.sumOf { it.plannedMinutes }
                val totalBreakMin = state.blocks.filter { it.kind == SegmentKind.BREAK }.sumOf { it.plannedMinutes }
                val targetWorkMin = (state.config.window.durationMinutes - totalBreakMin)
                    .coerceAtLeast(state.config.minWorkBlockMinutes)
                val ratio = if (totalWorkMin > 0) targetWorkMin.toDouble() / totalWorkMin.toDouble() else 1.0

                val scaled = state.blocks.map { block ->
                    if (block.kind == SegmentKind.WORK) {
                        val newMin = max(state.config.minWorkBlockMinutes, (block.plannedMinutes * ratio).roundToInt())
                        block.copy(plannedSec = newMin * 60L)
                    } else {
                        block
                    }
                }
                state.copy(
                    blocks = rippleTimestamps(scaled, state.config.window.startMinuteOfDay),
                    activePrompt = null,
                )
            }
            OverflowResolution.DEFER -> {
                // Defer lowest-priority (highest priority integer, tie-breaking later in timeline) work blocks until schedule fits
                val mutable = state.blocks.toMutableList()
                val deferred = state.deferredTaskIds.toMutableList()
                while ((mutable.lastOrNull()?.endMinuteOfDay ?: state.config.window.startMinuteOfDay) > state.config.window.endMinuteOfDay) {
                    val lowestPriorityWorkIdx = mutable.indices
                        .filter { mutable[it].kind == SegmentKind.WORK }
                        .maxWithOrNull(compareBy<Int>({ mutable[it].priority }, { it }))
                        ?: break
                    val removed = mutable.removeAt(lowestPriorityWorkIdx)
                    removed.taskId?.let { if (it !in deferred) deferred.add(it) }
                    // Clean up adjacent orphan break (leading, trailing, or consecutive duplicate break)
                    if (lowestPriorityWorkIdx < mutable.size && mutable[lowestPriorityWorkIdx].kind == SegmentKind.BREAK) {
                        mutable.removeAt(lowestPriorityWorkIdx)
                    } else if (lowestPriorityWorkIdx - 1 >= 0 && mutable[lowestPriorityWorkIdx - 1].kind == SegmentKind.BREAK) {
                        mutable.removeAt(lowestPriorityWorkIdx - 1)
                    }
                    if (mutable.firstOrNull()?.kind == SegmentKind.BREAK) {
                        mutable.removeAt(0)
                    }
                    if (mutable.lastOrNull()?.kind == SegmentKind.BREAK) {
                        mutable.removeAt(mutable.lastIndex)
                    }
                    val rippled = rippleTimestamps(mutable, state.config.window.startMinuteOfDay)
                    mutable.clear()
                    mutable.addAll(rippled)
                    if (mutable.count { it.kind == SegmentKind.WORK } == 0) break
                }
                state.copy(
                    blocks = mutable,
                    deferredTaskIds = deferred,
                    activePrompt = null,
                )
            }
        }
    }

    /**
     * Evaluates a late session start against the configurable silent tolerance threshold (default 5m).
     */
    fun evaluateLateStart(
        state: SegmenterSessionState,
        actualStartMinuteOfDay: Int,
    ): SegmenterSessionState {
        val lateMin = actualStartMinuteOfDay - state.config.window.startMinuteOfDay
        if (lateMin <= 0) return state
        if (lateMin <= state.config.lateStartSilentThresholdMinutes) {
            return state.copy(
                blocks = rippleTimestamps(state.blocks, actualStartMinuteOfDay),
                activePrompt = null,
            )
        }
        return state.copy(activePrompt = SegmenterPrompt.LateStart(lateMin))
    }

    fun applyLateStartResolution(
        state: SegmenterSessionState,
        actualStartMinuteOfDay: Int,
        resolution: LateStartResolution,
    ): SegmenterSessionState {
        val lateMin = (actualStartMinuteOfDay - state.config.window.startMinuteOfDay).coerceAtLeast(0)
        if (lateMin == 0) return state.copy(activePrompt = null)

        return when (resolution) {
            LateStartResolution.SHIFT_WINDOW -> {
                val shiftedBlocks = rippleTimestamps(state.blocks, actualStartMinuteOfDay)
                val newEnd = max(state.config.window.endMinuteOfDay, shiftedBlocks.lastOrNull()?.endMinuteOfDay ?: state.config.window.endMinuteOfDay)
                state.copy(
                    config = state.config.copy(
                        window = WorkWindow(actualStartMinuteOfDay, newEnd),
                    ),
                    blocks = shiftedBlocks,
                    activePrompt = null,
                )
            }
            LateStartResolution.TRIM_BREAKS -> {
                val trimmed = trimUpcomingBreaks(state.blocks, startIndex = 0, minutesToTrim = lateMin)
                state.copy(
                    blocks = rippleTimestamps(trimmed, actualStartMinuteOfDay),
                    activePrompt = null,
                )
            }
            LateStartResolution.SCALE_BLOCKS -> {
                val shifted = state.copy(
                    config = state.config.copy(
                        window = WorkWindow(actualStartMinuteOfDay, max(actualStartMinuteOfDay + 5, state.config.window.endMinuteOfDay)),
                    ),
                    blocks = rippleTimestamps(state.blocks, actualStartMinuteOfDay),
                )
                applyOverflowResolution(shifted, OverflowResolution.SCALE_DOWN)
            }
        }
    }

    fun startNextUpcomingBlock(state: SegmenterSessionState): SegmenterSessionState {
        if (state.activeBlockIndex >= 0) return state
        val nextIdx = state.blocks.indexOfFirst { it.status == BlockStatus.UPCOMING }
        if (nextIdx < 0) return state
        val updated = state.blocks.mapIndexed { idx, b ->
            if (idx == nextIdx) b.copy(status = BlockStatus.ACTIVE) else b
        }
        return state.copy(blocks = updated, keepGoingStopwatch = false)
    }

    /**
     * Advances the active block timer by [elapsedSec].
     * At 00:00 remaining, silently flips to live count-up overtime (never stops or discards time)
     * and raises [SegmenterPrompt.BlockEndDecision] unless user selected KeepGoingStopwatch.
     */
    fun tick(state: SegmenterSessionState, elapsedSec: Long): SegmenterSessionState {
        if (elapsedSec <= 0L) return state
        val idx = state.activeBlockIndex
        if (idx < 0) return state
        val block = state.blocks[idx]
        if (block.status == BlockStatus.PAUSED) return state

        val newActiveSec = block.actualActiveSec + elapsedSec
        val newOvertimeSec = (newActiveSec - block.plannedSec).coerceAtLeast(0L)
        val enteredOvertime = newActiveSec >= block.plannedSec

        val updatedBlock = block.copy(
            actualActiveSec = newActiveSec,
            overtimeSec = newOvertimeSec,
            status = if (enteredOvertime) BlockStatus.OVERTIME else BlockStatus.ACTIVE,
        )
        val updatedBlocks = state.blocks.toMutableList().apply { this[idx] = updatedBlock }
        val nextPrompt = if (enteredOvertime && !state.keepGoingStopwatch) {
            SegmenterPrompt.BlockEndDecision(updatedBlock.id, newOvertimeSec)
        } else {
            state.activePrompt
        }

        return state.copy(blocks = updatedBlocks, activePrompt = nextPrompt)
    }

    fun pauseActiveBlock(
        state: SegmenterSessionState,
        pausedAtUtc: Long,
        pauseId: String = UuidV7.generate(pausedAtUtc),
        reasonTag: String? = null,
    ): SegmenterSessionState {
        val idx = state.activeBlockIndex
        if (idx < 0) return state
        val block = state.blocks[idx]
        if (block.status == BlockStatus.PAUSED) return state

        val updatedBlock = block.copy(
            status = BlockStatus.PAUSED,
            pauseCount = block.pauseCount + 1,
        )
        val updatedBlocks = state.blocks.toMutableList().apply { this[idx] = updatedBlock }
        val pause = FocusPauseEntry(
            id = pauseId,
            blockId = block.id,
            pausedAtUtc = pausedAtUtc,
            resumedAtUtc = null,
            reasonTag = reasonTag,
        )
        return state.copy(blocks = updatedBlocks, pauses = state.pauses + pause)
    }

    fun resumeActiveBlock(
        state: SegmenterSessionState,
        resumedAtUtc: Long,
    ): SegmenterSessionState {
        val idx = state.activeBlockIndex
        if (idx < 0) return state
        val block = state.blocks[idx]
        if (block.status != BlockStatus.PAUSED) return state

        val openPauseIdx = state.pauses.indexOfLast { it.blockId == block.id && it.resumedAtUtc == null }
        val updatedPauses = state.pauses.toMutableList()
        var pauseDurSec = 0L
        if (openPauseIdx >= 0) {
            val closed = updatedPauses[openPauseIdx].copy(resumedAtUtc = resumedAtUtc)
            pauseDurSec = closed.durationSec
            updatedPauses[openPauseIdx] = closed
        }

        val resumedStatus = if (block.actualActiveSec >= block.plannedSec) BlockStatus.OVERTIME else BlockStatus.ACTIVE
        val updatedBlock = block.copy(
            status = resumedStatus,
            pausedTotalSec = block.pausedTotalSec + pauseDurSec,
        )
        val updatedBlocks = state.blocks.toMutableList().apply { this[idx] = updatedBlock }

        val prompt = if (pauseDurSec > state.config.longPausePromptThresholdSeconds) {
            SegmenterPrompt.LongPause(block.id, pauseDurSec)
        } else {
            state.activePrompt
        }

        return state.copy(blocks = updatedBlocks, pauses = updatedPauses, activePrompt = prompt)
    }

    fun applyLongPauseResolution(
        state: SegmenterSessionState,
        pauseDurationSec: Long,
        resolution: LongPauseResolution,
    ): SegmenterSessionState {
        val idx = state.activeBlockIndex
        if (idx < 0) return state.copy(activePrompt = null)
        val pauseMin = ((pauseDurationSec + 59L) / 60L).toInt().coerceAtLeast(1)
        val current = state.blocks[idx]

        val nextBlocks = when (resolution) {
            LongPauseResolution.SHIFT_SCHEDULE -> {
                val shiftedCurrent = current.copy(endMinuteOfDay = current.endMinuteOfDay + pauseMin)
                val list = state.blocks.toMutableList().apply { this[idx] = shiftedCurrent }
                rippleDownstreamFrom(list, idx)
            }
            LongPauseResolution.TRIM_BREAKS -> {
                val shiftedCurrent = current.copy(endMinuteOfDay = current.endMinuteOfDay + pauseMin)
                val list = state.blocks.toMutableList().apply { this[idx] = shiftedCurrent }
                val trimmed = trimUpcomingBreaks(list, startIndex = idx + 1, minutesToTrim = pauseMin)
                rippleDownstreamFrom(trimmed, idx)
            }
        }
        return state.copy(blocks = nextBlocks, activePrompt = null)
    }

    fun applyBlockEndAction(
        state: SegmenterSessionState,
        action: BlockEndAction,
    ): SegmenterSessionState {
        val idx = state.activeBlockIndex
        if (idx < 0) return state.copy(activePrompt = null)
        val block = state.blocks[idx]

        return when (action) {
            is BlockEndAction.Extend -> {
                val addSec = action.addMinutes * 60L
                val extended = block.copy(
                    plannedSec = block.plannedSec + addSec,
                    overtimeSec = (block.actualActiveSec - (block.plannedSec + addSec)).coerceAtLeast(0L),
                    endMinuteOfDay = block.endMinuteOfDay + action.addMinutes,
                    status = if (block.actualActiveSec >= block.plannedSec + addSec) BlockStatus.OVERTIME else BlockStatus.ACTIVE,
                )
                val mutable = state.blocks.toMutableList().apply { this[idx] = extended }
                if (action.mode == ExtendScheduleMode.TRIM_NEXT) {
                    val nextWorkIdx = ((idx + 1) until mutable.size).firstOrNull { mutable[it].kind == SegmentKind.WORK }
                    if (nextWorkIdx != null) {
                        val nextWork = mutable[nextWorkIdx]
                        val newNextMin = max(state.config.minWorkBlockMinutes, nextWork.plannedMinutes - action.addMinutes)
                        mutable[nextWorkIdx] = nextWork.copy(plannedSec = newNextMin * 60L)
                    }
                }
                state.copy(
                    blocks = rippleDownstreamFrom(mutable, idx),
                    activePrompt = null,
                    keepGoingStopwatch = false,
                )
            }
            BlockEndAction.KeepGoingStopwatch -> {
                state.copy(activePrompt = null, keepGoingStopwatch = true)
            }
            is BlockEndAction.CompleteAndAdvance -> {
                val reason = if (block.overtimeSec > 0L) TerminationReason.COMPLETED_OVERTIME else TerminationReason.COMPLETED_ON_TIME
                val overtimeMin = if (block.overtimeSec > 0L) ((block.overtimeSec + 59L) / 60L).toInt() else 0
                val completed = block.copy(
                    status = BlockStatus.COMPLETED,
                    terminationReason = reason,
                    endMinuteOfDay = block.endMinuteOfDay + overtimeMin,
                )
                val mutable = state.blocks.toMutableList().apply { this[idx] = completed }
                var nextStartIdx = idx + 1
                if (action.skipNextBreak && nextStartIdx < mutable.size && mutable[nextStartIdx].kind == SegmentKind.BREAK) {
                    mutable[nextStartIdx] = mutable[nextStartIdx].copy(
                        status = BlockStatus.SKIPPED,
                        terminationReason = TerminationReason.SKIPPED,
                        plannedSec = 0L,
                    )
                    nextStartIdx += 1
                }
                val rippled = rippleDownstreamFrom(mutable, idx)
                val started = if (nextStartIdx < rippled.size && rippled[nextStartIdx].status == BlockStatus.UPCOMING) {
                    rippled.toMutableList().apply {
                        this[nextStartIdx] = this[nextStartIdx].copy(status = BlockStatus.ACTIVE)
                    }
                } else {
                    rippled
                }
                state.copy(blocks = started, activePrompt = null, keepGoingStopwatch = false)
            }
            is BlockEndAction.ResizeNext -> {
                val nextWorkIdx = ((idx + 1) until state.blocks.size).firstOrNull { state.blocks[it].kind == SegmentKind.WORK }
                if (nextWorkIdx == null) {
                    state
                } else {
                    val clamped = max(state.config.minWorkBlockMinutes, action.newMinutes)
                    val mutable = state.blocks.toMutableList()
                    mutable[nextWorkIdx] = mutable[nextWorkIdx].copy(plannedSec = clamped * 60L)
                    // Keep BlockEndDecision prompt active so user can still decide on the current overtime block
                    state.copy(blocks = rippleDownstreamFrom(mutable, idx))
                }
            }
            BlockEndAction.EndSessionEarly -> {
                val updated = state.blocks.mapIndexed { i, b ->
                    when {
                        i == idx -> b.copy(
                            status = BlockStatus.COMPLETED,
                            terminationReason = if (b.overtimeSec > 0L) TerminationReason.COMPLETED_OVERTIME else TerminationReason.COMPLETED_ON_TIME,
                        )
                        i > idx && b.status == BlockStatus.UPCOMING -> b.copy(
                            status = BlockStatus.SKIPPED,
                            terminationReason = TerminationReason.SKIPPED,
                        )
                        else -> b
                    }
                }
                state.copy(blocks = updated, activePrompt = null, keepGoingStopwatch = false)
            }
        }
    }

    /**
     * Completes the active block before 00:00, recording termination_reason = completed_early
     * and emitting a time-reclaim prompt.
     */
    fun completeActiveBlockEarly(state: SegmenterSessionState): SegmenterSessionState {
        val idx = state.activeBlockIndex
        if (idx < 0) return state
        val block = state.blocks[idx]
        val reclaimed = (block.plannedSec - block.actualActiveSec).coerceAtLeast(0L)
        val completed = block.copy(
            status = BlockStatus.COMPLETED,
            terminationReason = TerminationReason.COMPLETED_EARLY,
        )
        val updatedBlocks = state.blocks.toMutableList().apply { this[idx] = completed }
        val prompt = if (reclaimed > 0L) {
            SegmenterPrompt.EarlyCompletion(block.id, reclaimed)
        } else {
            null
        }
        return state.copy(blocks = updatedBlocks, activePrompt = prompt, keepGoingStopwatch = false)
    }

    fun applyEarlyCompletionResolution(
        state: SegmenterSessionState,
        resolution: EarlyCompletionResolution,
    ): SegmenterSessionState {
        val prompt = state.activePrompt as? SegmenterPrompt.EarlyCompletion ?: return state
        val completedIdx = state.blocks.indexOfFirst { it.id == prompt.blockId }
        if (completedIdx < 0) return state.copy(activePrompt = null)

        val reclaimedMin = (prompt.reclaimedSec / 60L).toInt()
        return when (resolution) {
            EarlyCompletionResolution.START_NEXT_EARLY -> {
                val mutable = state.blocks.toMutableList()
                val cur = mutable[completedIdx]
                val adjustedEnd = max(cur.startMinuteOfDay, cur.endMinuteOfDay - reclaimedMin)
                mutable[completedIdx] = cur.copy(endMinuteOfDay = adjustedEnd)
                val rippled = rippleDownstreamFrom(mutable, completedIdx).toMutableList()
                val nextIdx = ((completedIdx + 1) until rippled.size).firstOrNull { rippled[it].status == BlockStatus.UPCOMING }
                if (nextIdx != null) {
                    rippled[nextIdx] = rippled[nextIdx].copy(status = BlockStatus.ACTIVE)
                }
                state.copy(blocks = rippled, activePrompt = null)
            }
            EarlyCompletionResolution.BANK_BUFFER -> {
                val nextBankedSec = state.bankedBufferSec + prompt.reclaimedSec
                state.copy(
                    bankedBufferSec = nextBankedSec,
                    earlyFinishBankedMinutes = (nextBankedSec / 60L).toInt(),
                    activePrompt = null,
                )
            }
            EarlyCompletionResolution.KEEP_SCHEDULE -> {
                state.copy(activePrompt = null)
            }
        }
    }

    /**
     * Mid-session reorder of remaining unstarted work blocks with live downstream timestamp ripple.
     */
    fun reorderRemainingWorkBlocks(
        state: SegmenterSessionState,
        fromBlockId: String,
        toBlockId: String,
    ): SegmenterSessionState {
        val fromIdx = state.blocks.indexOfFirst { it.id == fromBlockId && it.kind == SegmentKind.WORK && it.status == BlockStatus.UPCOMING }
        val toIdx = state.blocks.indexOfFirst { it.id == toBlockId && it.kind == SegmentKind.WORK && it.status == BlockStatus.UPCOMING }
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return state

        val mutable = state.blocks.toMutableList()
        val moved = mutable[fromIdx]
        mutable[fromIdx] = mutable[toIdx]
        mutable[toIdx] = moved

        val anchorIdx = (minOf(fromIdx, toIdx) - 1).coerceAtLeast(-1)
        val rippled = if (anchorIdx < 0) {
            rippleTimestamps(mutable, state.config.window.startMinuteOfDay)
        } else {
            rippleDownstreamFrom(mutable, anchorIdx)
        }
        return state.copy(blocks = rippled)
    }

    /**
     * Mid-session resize of any remaining unstarted block (work or break) with downstream timestamp ripple.
     */
    fun resizeRemainingBlock(
        state: SegmenterSessionState,
        blockId: String,
        newMinutes: Int,
    ): SegmenterSessionState {
        val idx = state.blocks.indexOfFirst { it.id == blockId && it.status == BlockStatus.UPCOMING }
        if (idx < 0) return state
        val clampedMin = max(1, newMinutes)
        val mutable = state.blocks.toMutableList()
        val isBreak = mutable[idx].kind == SegmentKind.BREAK
        mutable[idx] = mutable[idx].copy(
            plannedSec = clampedMin * 60L,
            isCustomBreak = isBreak,
            isCustomOverride = isBreak,
        )
        val rippled = if (idx == 0) {
            rippleTimestamps(mutable, state.config.window.startMinuteOfDay)
        } else {
            rippleDownstreamFrom(mutable, idx - 1)
        }
        val slotIdx = mutable[idx].breakSlotIndex
        val nextOverrides = if (isBreak && slotIdx != null) {
            state.config.breakDurationOverrides + (slotIdx to clampedMin)
        } else {
            state.config.breakDurationOverrides
        }
        return state.copy(
            config = state.config.copy(breakDurationOverrides = nextOverrides),
            blocks = rippled,
        )
    }

    /**
     * Inline 2-tap per-break override (5m | 10m | 15m | Skip) for any unstarted break connector.
     */
    fun overrideBreak(
        state: SegmenterSessionState,
        breakBlockId: String,
        override: BreakOverride,
    ): SegmenterSessionState {
        val idx = state.blocks.indexOfFirst { it.id == breakBlockId && it.kind == SegmentKind.BREAK && it.status == BlockStatus.UPCOMING }
        if (idx < 0) return state
        val mutable = state.blocks.toMutableList()
        val targetBlock = mutable[idx]
        val slotIdx = targetBlock.breakSlotIndex
        val nextOverrides = state.config.breakDurationOverrides.toMutableMap()
        when (override) {
            is BreakOverride.Minutes -> {
                mutable[idx] = targetBlock.copy(
                    plannedSec = override.minutes * 60L,
                    title = "${override.minutes}m Break · Custom",
                    isCustomBreak = true,
                    isCustomOverride = true,
                )
                if (slotIdx != null) nextOverrides[slotIdx] = override.minutes
            }
            BreakOverride.Skip -> {
                mutable.removeAt(idx)
                if (slotIdx != null) nextOverrides[slotIdx] = 0
            }
        }
        val rippled = if (idx == 0) {
            rippleTimestamps(mutable, state.config.window.startMinuteOfDay)
        } else {
            rippleDownstreamFrom(mutable, idx - 1)
        }
        return state.copy(
            config = state.config.copy(breakDurationOverrides = nextOverrides),
            blocks = rippled,
        )
    }

    /**
     * Overrides a break slot by its 0-based [breakSlotIndex] with [overrideMinutes] (`0` skips the break;
     * `null` resets to default break duration), dynamically shifting all downstream block start/end times.
     */
    fun overrideBreakDuration(
        state: SegmenterSessionState,
        breakSlotIndex: Int,
        overrideMinutes: Int?,
    ): SegmenterSessionState {
        val nextOverrides = state.config.breakDurationOverrides.toMutableMap()
        if (overrideMinutes == null) {
            nextOverrides.remove(breakSlotIndex)
        } else {
            nextOverrides[breakSlotIndex] = overrideMinutes.coerceIn(0, 60)
        }
        val breakIdx = state.blocks.indexOfFirst {
            it.kind == SegmentKind.BREAK && it.breakSlotIndex == breakSlotIndex && it.status == BlockStatus.UPCOMING
        }
        if (breakIdx < 0) {
            return state.copy(config = state.config.copy(breakDurationOverrides = nextOverrides))
        }
        val mutable = state.blocks.toMutableList()
        val effectiveMin = overrideMinutes?.coerceIn(0, 60) ?: state.config.defaultBreakMinutes
        if (effectiveMin <= 0) {
            mutable.removeAt(breakIdx)
        } else {
            val isCustom = overrideMinutes != null
            mutable[breakIdx] = mutable[breakIdx].copy(
                plannedSec = effectiveMin * 60L,
                title = if (isCustom) "${effectiveMin}m Break · Custom" else "${effectiveMin}m Break · Auto",
                isCustomBreak = isCustom,
                isCustomOverride = isCustom,
            )
        }
        val rippled = if (breakIdx == 0) {
            rippleTimestamps(mutable, state.config.window.startMinuteOfDay)
        } else {
            rippleDownstreamFrom(mutable, breakIdx - 1)
        }
        return state.copy(
            config = state.config.copy(breakDurationOverrides = nextOverrides),
            blocks = rippled,
        )
    }

    // --- Internal Scheduling Helpers ---

    private data class WorkSlice(
        val taskId: String,
        val title: String,
        val priority: Int,
        val minutes: Int,
    )

    private fun buildFocusSlices(tasks: List<SegmenterTaskInput>): List<WorkSlice> =
        tasks.map { WorkSlice(it.taskId, it.title, it.priority, it.estimatedMinutes) }

    private fun buildRoundRobinSlices(
        tasks: List<SegmenterTaskInput>,
        quantumMinutes: Int,
    ): List<WorkSlice> {
        val q = quantumMinutes.coerceAtLeast(5)
        val remaining = tasks.map { it.estimatedMinutes }.toMutableList()
        val slices = mutableListOf<WorkSlice>()
        var anyLeft = true
        while (anyLeft) {
            anyLeft = false
            for (i in tasks.indices) {
                val rem = remaining[i]
                if (rem > 0) {
                    val take = minOf(rem, q)
                    slices.add(WorkSlice(tasks[i].taskId, tasks[i].title, tasks[i].priority, take))
                    remaining[i] = rem - take
                    if (remaining[i] > 0) anyLeft = true
                }
            }
        }
        return slices
    }

    /**
     * Merges trailing small slivers (<= thresholdMinutes, default 10m) back into the
     * preceding work block for the SAME task so distinct short tasks are never erased.
     */
    private fun mergeSmallTails(
        slices: List<WorkSlice>,
        thresholdMinutes: Int,
    ): List<WorkSlice> {
        if (slices.size <= 1 || thresholdMinutes <= 0) return slices
        val result = mutableListOf<WorkSlice>()
        for (slice in slices) {
            val sameTaskIdx = result.indexOfLast { it.taskId == slice.taskId }
            if (slice.minutes <= thresholdMinutes && sameTaskIdx >= 0) {
                val target = result[sameTaskIdx]
                result[sameTaskIdx] = target.copy(minutes = target.minutes + slice.minutes)
            } else {
                result.add(slice)
            }
        }
        return result
    }

    private fun materializeTimeline(
        workSlices: List<WorkSlice>,
        startMinuteOfDay: Int,
        defaultBreakMinutes: Int,
        perBreakOverrides: Map<Int, BreakOverride>,
        breakDurationOverrides: Map<Int, Int> = emptyMap(),
    ): List<ScheduledBlock> {
        val out = mutableListOf<ScheduledBlock>()
        var cursorMin = startMinuteOfDay
        for (i in workSlices.indices) {
            val w = workSlices[i]
            val endMin = cursorMin + w.minutes
            out.add(
                ScheduledBlock(
                    id = "work-$i-${w.taskId}",
                    kind = SegmentKind.WORK,
                    taskId = w.taskId,
                    title = w.title,
                    priority = w.priority,
                    plannedSec = w.minutes * 60L,
                    startMinuteOfDay = cursorMin,
                    endMinuteOfDay = endMin,
                ),
            )
            cursorMin = endMin

            if (i < workSlices.lastIndex) {
                val explicitOverride = perBreakOverrides[i]
                val durationOverride = breakDurationOverrides[i]
                val (breakMin, isCustom) = when {
                    explicitOverride is BreakOverride.Minutes -> explicitOverride.minutes to true
                    explicitOverride is BreakOverride.Skip -> 0 to true
                    durationOverride != null -> durationOverride.coerceIn(0, 60) to true
                    else -> defaultBreakMinutes to false
                }
                if (breakMin > 0) {
                    val bEnd = cursorMin + breakMin
                    out.add(
                        ScheduledBlock(
                            id = "break-$i",
                            kind = SegmentKind.BREAK,
                            taskId = null,
                            title = if (isCustom) "${breakMin}m Break · Custom" else "${breakMin}m Break · Auto",
                            plannedSec = breakMin * 60L,
                            startMinuteOfDay = cursorMin,
                            endMinuteOfDay = bEnd,
                            isCustomBreak = isCustom,
                            isCustomOverride = isCustom,
                            breakSlotIndex = i,
                        ),
                    )
                    cursorMin = bEnd
                }
            }
        }
        return out
    }

    private fun rippleTimestamps(
        blocks: List<ScheduledBlock>,
        startMinuteOfDay: Int,
    ): List<ScheduledBlock> {
        var cursor = startMinuteOfDay
        return blocks.map { b ->
            val durMin = if (b.status == BlockStatus.SKIPPED) 0 else b.plannedMinutes
            val updated = b.copy(startMinuteOfDay = cursor, endMinuteOfDay = cursor + durMin)
            cursor += durMin
            updated
        }
    }

    private fun rippleDownstreamFrom(
        blocks: List<ScheduledBlock>,
        anchorIndex: Int,
    ): List<ScheduledBlock> {
        if (anchorIndex !in blocks.indices) return blocks
        val out = blocks.toMutableList()
        var cursor = out[anchorIndex].endMinuteOfDay
        for (i in (anchorIndex + 1) until out.size) {
            val b = out[i]
            val durMin = if (b.status == BlockStatus.SKIPPED) 0 else b.plannedMinutes
            out[i] = b.copy(startMinuteOfDay = cursor, endMinuteOfDay = cursor + durMin)
            cursor += durMin
        }
        return out
    }

    private fun trimUpcomingBreaks(
        blocks: List<ScheduledBlock>,
        startIndex: Int,
        minutesToTrim: Int,
    ): List<ScheduledBlock> {
        var remainingTrim = minutesToTrim
        val out = blocks.toMutableList()
        for (i in startIndex until out.size) {
            if (remainingTrim <= 0) break
            val b = out[i]
            if (b.kind == SegmentKind.BREAK && b.status == BlockStatus.UPCOMING && b.plannedMinutes > 0) {
                val cut = minOf(b.plannedMinutes, remainingTrim)
                val newMin = b.plannedMinutes - cut
                remainingTrim -= cut
                out[i] = if (newMin == 0) {
                    b.copy(plannedSec = 0L, status = BlockStatus.SKIPPED, terminationReason = TerminationReason.SKIPPED)
                } else {
                    b.copy(plannedSec = newMin * 60L, title = "${newMin}m Break · Trimmed")
                }
            }
        }
        return out
    }
}
