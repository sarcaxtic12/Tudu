package com.hyder.tudu.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkSegmenterEngineTest {

    @Test
    fun buildsRoundRobinAndFocusSchedulesWithSmallTailMergeAndCustomBreaks() {
        val tasks = listOf(
            SegmenterTaskInput("t1", "COMP 2804", estimatedMinutes = 70, priority = 1), // 30 + 30 + 10 -> 10m tail merges -> 30 + 40
            SegmenterTaskInput("t2", "Study Stats", estimatedMinutes = 35, priority = 2), // 30 + 5 -> 5m tail merges -> 35
        )
        val rr = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(startMinuteOfDay = 9 * 60, endMinuteOfDay = 17 * 60),
                mode = ScheduleMode.ROUND_ROBIN,
                defaultBreakMinutes = 10,
                roundRobinQuantumMinutes = 30,
                perBreakOverrides = mapOf(0 to BreakOverride.Minutes(15), 1 to BreakOverride.Skip),
            ),
            tasks = tasks,
        )

        val workBlocks = rr.blocks.filter { it.kind == SegmentKind.WORK }
        assertEquals(3, workBlocks.size) // t1(30), t2(35), t1(40)
        assertEquals(listOf(30, 35, 40), workBlocks.map { it.plannedMinutes })

        val breakBlocks = rr.blocks.filter { it.kind == SegmentKind.BREAK }
        assertEquals(1, breakBlocks.size) // slot 0 = 15m custom, slot 1 = skipped
        assertEquals(15, breakBlocks[0].plannedMinutes)
        assertTrue(breakBlocks[0].isCustomBreak)

        val focus = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 17 * 60),
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 5,
            ),
            tasks = tasks,
        )
        assertEquals(listOf(70, 35), focus.blocks.filter { it.kind == SegmentKind.WORK }.map { it.plannedMinutes })
    }

    @Test
    fun detectsOverflowAndAppliesAllThreeResolutions() {
        val tasks = listOf(
            SegmenterTaskInput("t1", "Deep Work A", estimatedMinutes = 60, priority = 1),
            SegmenterTaskInput("t2", "Deep Work B", estimatedMinutes = 60, priority = 3),
        )
        val initial = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 10 * 60 + 30), // 90m window, schedule needs 130m
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 10,
            ),
            tasks = tasks,
        )
        val prompt = assertIs<SegmenterPrompt.Overflow>(initial.activePrompt)
        assertEquals(40, prompt.overflowMinutes)

        val extended = WorkSegmenterEngine.applyOverflowResolution(initial, OverflowResolution.EXTEND_END)
        assertEquals(11 * 60 + 10, extended.config.window.endMinuteOfDay)
        assertNull(extended.activePrompt)

        val scaled = WorkSegmenterEngine.applyOverflowResolution(initial, OverflowResolution.SCALE_DOWN)
        assertTrue(scaled.projectedEndMinuteOfDay <= initial.config.window.endMinuteOfDay)

        val deferred = WorkSegmenterEngine.applyOverflowResolution(initial, OverflowResolution.DEFER)
        assertTrue(deferred.projectedEndMinuteOfDay <= initial.config.window.endMinuteOfDay)
        assertEquals(listOf("t2"), deferred.deferredTaskIds)
    }

    @Test
    fun handlesLateStartSilentThresholdVsPromptAndPauseShiftVsTrim() {
        val base = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 12 * 60),
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 10,
                lateStartSilentThresholdMinutes = 5,
            ),
            tasks = listOf(
                SegmenterTaskInput("t1", "A", 30),
                SegmenterTaskInput("t2", "B", 30),
            ),
        )

        // 4m late <= 5m threshold -> silently shifts without prompt
        val silent = WorkSegmenterEngine.evaluateLateStart(base, 9 * 60 + 4)
        assertNull(silent.activePrompt)
        assertEquals(9 * 60 + 4, silent.blocks.first().startMinuteOfDay)

        // 12m late > 5m threshold -> raises LateStart prompt
        val late = WorkSegmenterEngine.evaluateLateStart(base, 9 * 60 + 12)
        assertIs<SegmenterPrompt.LateStart>(late.activePrompt)
        val trimmed = WorkSegmenterEngine.applyLateStartResolution(late, 9 * 60 + 12, LateStartResolution.TRIM_BREAKS)
        assertEquals(BlockStatus.SKIPPED, trimmed.blocks[1].status)

        // Pause > 5m triggers LongPause prompt; TRIM_BREAKS absorbs delay into upcoming break
        var live = WorkSegmenterEngine.startNextUpcomingBlock(base)
        live = WorkSegmenterEngine.pauseActiveBlock(live, pausedAtUtc = 1_000_000L, reasonTag = "call")
        live = WorkSegmenterEngine.resumeActiveBlock(live, resumedAtUtc = 1_000_000L + 360_000L) // 6m pause
        val pausePrompt = assertIs<SegmenterPrompt.LongPause>(live.activePrompt)
        assertEquals(360L, pausePrompt.pauseDurationSec)
        val resolvedTrim = WorkSegmenterEngine.applyLongPauseResolution(live, 360L, LongPauseResolution.TRIM_BREAKS)
        assertEquals(4, resolvedTrim.blocks[1].plannedMinutes) // 10m break trimmed by 6m -> 4m
    }

    @Test
    fun tracksSilentAutoOvertimeMidSessionEditsAndEarlyCompletionReclaim() {
        val base = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 12 * 60),
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 10,
            ),
            tasks = listOf(
                SegmenterTaskInput("t1", "First", 30),
                SegmenterTaskInput("t2", "Second", 30),
                SegmenterTaskInput("t3", "Third", 20),
            ),
        )

        var state = WorkSegmenterEngine.startNextUpcomingBlock(base)
        // Mid-session reorder of unstarted t2 and t3 while t1 is active
        val secondId = state.blocks.first { it.taskId == "t2" }.id
        val thirdId = state.blocks.first { it.taskId == "t3" }.id
        state = WorkSegmenterEngine.reorderRemainingWorkBlocks(state, secondId, thirdId)
        assertEquals("t3", state.blocks[2].taskId)

        // Tick past 30m -> silent auto-overtime at 00:00 with +45s overtime
        state = WorkSegmenterEngine.tick(state, elapsedSec = 1845L)
        assertEquals(BlockStatus.OVERTIME, state.activeBlock?.status)
        assertEquals(45L, state.activeBlock?.overtimeSec)
        assertIs<SegmenterPrompt.BlockEndDecision>(state.activePrompt)

        // Complete & skip next break -> t3 becomes active immediately
        state = WorkSegmenterEngine.applyBlockEndAction(state, BlockEndAction.CompleteAndAdvance(skipNextBreak = true))
        assertEquals(TerminationReason.COMPLETED_OVERTIME, state.blocks[0].terminationReason)
        assertEquals(BlockStatus.SKIPPED, state.blocks[1].status)
        assertEquals(BlockStatus.ACTIVE, state.blocks[2].status)

        // Complete t3 early after 5m (15m reclaimed) -> Bank Buffer
        state = WorkSegmenterEngine.tick(state, elapsedSec = 300L)
        state = WorkSegmenterEngine.completeActiveBlockEarly(state)
        assertEquals(TerminationReason.COMPLETED_EARLY, state.blocks[2].terminationReason)
        val earlyPrompt = assertIs<SegmenterPrompt.EarlyCompletion>(state.activePrompt)
        assertEquals(900L, earlyPrompt.reclaimedSec)

        state = WorkSegmenterEngine.applyEarlyCompletionResolution(state, EarlyCompletionResolution.BANK_BUFFER)
        assertEquals(900L, state.bankedBufferSec)

        // Hybrid logarithmic height clamp check: 68..156 dp
        assertTrue(WorkSegmenterEngine.computeWorkBlockHeightDp(5) >= 68f)
        assertEquals(156f, WorkSegmenterEngine.computeWorkBlockHeightDp(300))
    }

    @Test
    fun preservesDistinctShortTasksDefersLowestPriorityAndRipplesOvertimeDownstream() {
        // Distinct <= 10m tasks must NOT be absorbed into an unrelated preceding task
        val distinctShort = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 12 * 60),
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 5,
            ),
            tasks = listOf(
                SegmenterTaskInput("t1", "Quick Email", estimatedMinutes = 10, priority = 3),
                SegmenterTaskInput("t2", "Standup Prep", estimatedMinutes = 10, priority = 1),
            ),
        )
        assertEquals(listOf("t1", "t2"), distinctShort.blocks.filter { it.kind == SegmentKind.WORK }.map { it.taskId })

        // Overflow DEFER removes lowest priority (priority = 4) even if placed before priority = 1
        val overflow = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 10 * 60),
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 10,
            ),
            tasks = listOf(
                SegmenterTaskInput("low", "Low Prio Task", estimatedMinutes = 40, priority = 4),
                SegmenterTaskInput("high", "Pinned High Task", estimatedMinutes = 40, priority = 1),
            ),
        )
        val deferred = WorkSegmenterEngine.applyOverflowResolution(overflow, OverflowResolution.DEFER)
        assertEquals(listOf("low"), deferred.deferredTaskIds)
        assertEquals(listOf("high"), deferred.blocks.filter { it.kind == SegmentKind.WORK }.map { it.taskId })

        // Completing a block with 5m overtime ripples downstream timestamps forward by 5m
        var live = WorkSegmenterEngine.startNextUpcomingBlock(distinctShort)
        val origBreakStart = live.blocks[1].startMinuteOfDay
        live = WorkSegmenterEngine.tick(live, elapsedSec = 10 * 60L + 5 * 60L) // 5m overtime
        live = WorkSegmenterEngine.applyBlockEndAction(live, BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
        assertEquals(origBreakStart + 5, live.blocks[1].startMinuteOfDay)
    }

    @Test
    fun appliesBreakDurationOverridesDynamicallyShiftsDownstreamAndTracksBreakBank() {
        val tasks = listOf(
            SegmenterTaskInput("t1", "Alpha", estimatedMinutes = 30, priority = 1),
            SegmenterTaskInput("t2", "Beta", estimatedMinutes = 30, priority = 2),
            SegmenterTaskInput("t3", "Gamma", estimatedMinutes = 30, priority = 3),
        )
        val initial = WorkSegmenterEngine.buildSchedule(
            config = SegmenterConfig(
                window = WorkWindow(9 * 60, 13 * 60),
                mode = ScheduleMode.FOCUS,
                defaultBreakMinutes = 10,
                breakDurationOverrides = mapOf(0 to 20, 1 to 0),
                earlyFinishBankedMinutes = 7,
            ),
            tasks = tasks,
        )

        // Slot 0 overridden to 20m (custom), slot 1 skipped (0m)
        val breaks = initial.blocks.filter { it.kind == SegmentKind.BREAK }
        assertEquals(1, breaks.size)
        assertEquals(20, breaks[0].plannedMinutes)
        assertTrue(breaks[0].isCustomOverride)
        assertEquals(0, breaks[0].breakSlotIndex)

        // Timestamps: t1 09:00-09:30, break-0 09:30-09:50, t2 09:50-10:20, t3 10:20-10:50
        val t2 = initial.blocks.first { it.taskId == "t2" }
        val t3 = initial.blocks.first { it.taskId == "t3" }
        assertEquals(9 * 60 + 50, t2.startMinuteOfDay)
        assertEquals(10 * 60 + 20, t3.startMinuteOfDay)
        assertEquals(10 * 60 + 50, t3.endMinuteOfDay)

        // breakBankMinutes = remaining scheduled breaks (20m) + earlyFinishBankedMinutes (7m) = 27m
        assertEquals(7, initial.earlyFinishBankedMinutes)
        assertEquals(27, initial.breakBankMinutes)

        // Live override of slot 0 from 20m -> 5m shifts t2 & t3 earlier by 15m and updates breakBankMinutes
        val shortened = WorkSegmenterEngine.overrideBreakDuration(initial, breakSlotIndex = 0, overrideMinutes = 5)
        assertEquals(9 * 60 + 35, shortened.blocks.first { it.taskId == "t2" }.startMinuteOfDay)
        assertEquals(10 * 60 + 35, shortened.blocks.first { it.taskId == "t3" }.endMinuteOfDay)
        assertEquals(5 + 7, shortened.breakBankMinutes)
        assertTrue(shortened.blocks.first { it.kind == SegmentKind.BREAK }.isCustomOverride)
    }
}
