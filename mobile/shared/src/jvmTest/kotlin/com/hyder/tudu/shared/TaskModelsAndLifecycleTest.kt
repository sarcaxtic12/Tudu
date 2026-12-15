package com.hyder.tudu.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskModelsAndLifecycleTest {

    @Test
    fun recurrenceRuleRoundTripsAndComputesNextDates() {
        val daily = RecurrenceRule(RecurrenceFrequency.DAILY)
        assertEquals("RRULE:FREQ=DAILY", daily.toWireString())
        assertEquals(daily, RecurrenceRule.parse("RRULE:FREQ=DAILY"))
        assertEquals("2026-12-15", daily.nextDueDate("2026-12-14"))

        val weeklyMonWedFri = RecurrenceRule(RecurrenceFrequency.WEEKLY, setOf(1, 3, 5))
        assertEquals("RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR", weeklyMonWedFri.toWireString())
        assertEquals(weeklyMonWedFri, RecurrenceRule.parse("RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR"))
        // 2026-12-14 is Monday -> next in {Mon, Wed, Fri} is Wednesday 2026-12-16
        assertEquals("2026-12-16", weeklyMonWedFri.nextDueDate("2026-12-14"))

        val none = RecurrenceRule(RecurrenceFrequency.NONE)
        assertNull(none.toWireString())
        assertNull(RecurrenceRule.parse(null))
    }

    @Test
    fun lifecycleEngineEvaluatesMidnightArchiveOverdueAndCatchUpRecurrence() {
        assertFalse(TaskLifecycleEngine.shouldAutoArchive("completed", "2026-12-14", "2026-12-14"))
        assertTrue(TaskLifecycleEngine.shouldAutoArchive("completed", "2026-12-13", "2026-12-14"))
        assertFalse(TaskLifecycleEngine.shouldAutoArchive("open", "2026-12-13", "2026-12-14"))

        assertTrue(TaskLifecycleEngine.isOverdue("open", "2026-12-13", "2026-12-14"))
        assertFalse(TaskLifecycleEngine.isOverdue("open", "2026-12-14", "2026-12-14"))
        assertFalse(TaskLifecycleEngine.isOverdue("completed", "2026-12-13", "2026-12-14"))

        // Missed daily task from 2026-12-11 completed on 2026-12-14 catches up to 2026-12-15
        val daily = RecurrenceRule(RecurrenceFrequency.DAILY)
        assertEquals(
            "2026-12-15",
            TaskLifecycleEngine.computeNextRecurrenceDueDate(daily, "2026-12-11", "2026-12-14"),
        )
    }

    @Test
    fun formatsDurationsAndClocksDeterministically() {
        assertEquals("45s", TaskLifecycleEngine.formatDurationCompact(45))
        assertEquals("15m", TaskLifecycleEngine.formatDurationCompact(900))
        assertEquals("1h 30m", TaskLifecycleEngine.formatDurationCompact(5400))
        assertEquals("24:18", TaskLifecycleEngine.formatTimerClock(24 * 60 + 18))
        assertEquals("+02:14", TaskLifecycleEngine.formatTimerClock(134, isOvertime = true))
        assertEquals("09:00", TaskLifecycleEngine.formatMinuteOfDay(540))
        assertEquals("17:30", TaskLifecycleEngine.formatMinuteOfDay(1050))
    }
}
