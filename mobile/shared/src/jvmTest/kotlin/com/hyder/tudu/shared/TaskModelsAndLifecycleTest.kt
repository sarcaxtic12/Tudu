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

        // Weekdays skips weekend: Friday 2026-12-18 -> Monday 2026-12-21
        val weekdays = RecurrenceRule(RecurrenceFrequency.WEEKDAYS)
        assertEquals("RRULE:FREQ=WEEKDAYS", weekdays.toWireString())
        assertEquals(weekdays, RecurrenceRule.parse("RRULE:FREQ=WEEKDAYS"))
        assertEquals("2026-12-21", weekdays.nextDueDate("2026-12-18"))

        // Monthly with month-end clamping + DTSTART/UNTIL round-trip
        val monthly = RecurrenceRule(
            frequency = RecurrenceFrequency.MONTHLY,
            startDate = "2026-01-31",
            endDate = "2026-04-30",
            endMode = RecurrenceEndMode.UNTIL_DATE,
        )
        assertEquals("RRULE:FREQ=MONTHLY;DTSTART=20260131;UNTIL=20260430", monthly.toWireString())
        assertEquals(monthly, RecurrenceRule.parse("RRULE:FREQ=MONTHLY;DTSTART=20260131;UNTIL=20260430"))
        assertEquals("2026-02-28", monthly.nextDueDateOrNull("2026-01-31"))
        assertEquals("2026-03-31", monthly.nextDueDateOrNull("2026-02-28"))
        assertEquals("2026-04-30", monthly.nextDueDateOrNull("2026-03-31"))
        assertNull(monthly.nextDueDateOrNull("2026-04-30")) // May 31 > 2026-04-30 cutoff

        // Yearly leap-day clamping: 2024-02-29 -> 2025-02-28; 2027-02-28 (anchor 2024-02-29) -> 2028-02-29
        val yearly = RecurrenceRule(frequency = RecurrenceFrequency.YEARLY, startDate = "2024-02-29")
        assertEquals("2025-02-28", yearly.nextDueDate("2024-02-29"))
        assertEquals("2028-02-29", yearly.nextDueDate("2027-02-28"))
    }

    @Test
    fun taskPriorityMapsLegacyWireCode4ToNoneAndComputesAllReminderPresets() {
        assertEquals(listOf(TaskPriority.HIGH, TaskPriority.MEDIUM, TaskPriority.NONE), TaskPriority.entries)
        assertEquals(TaskPriority.HIGH, TaskPriority.fromWire(1))
        assertEquals(TaskPriority.MEDIUM, TaskPriority.fromWire(2))
        assertEquals(TaskPriority.NONE, TaskPriority.fromWire(3))
        assertEquals(TaskPriority.NONE, TaskPriority.fromWire(4))
        assertEquals("Med", TaskPriority.MEDIUM.label)

        // 2026-12-14 17:30 America/Toronto (EST = UTC-5) -> 2026-12-14T22:30:00Z
        assertNull(computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.OFF))
        assertNull(computeReminderAtUtc(null, "17:30", "America/Toronto", ReminderPreset.AT_DUE_TIME))
        assertEquals(
            "2026-12-14T22:30:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.AT_DUE_TIME),
        )
        assertEquals(
            "2026-12-14T22:15:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.MINUTES_15_BEFORE),
        )
        assertEquals(
            "2026-12-14T22:00:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.MINUTES_30_BEFORE),
        )
        assertEquals(
            "2026-12-14T21:30:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.HOUR_1_BEFORE),
        )
        assertEquals(
            "2026-12-13T14:00:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.DAY_1_9AM),
        )
        assertEquals(
            "2026-12-12T14:00:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.DAYS_2_9AM),
        )
        assertEquals(
            "2026-12-07T22:30:00Z",
            computeReminderAtUtc("2026-12-14", "17:30", "America/Toronto", ReminderPreset.WEEK_1_BEFORE),
        )
        assertEquals(
            "2026-12-14T20:30:00Z",
            computeReminderAtUtc(
                "2026-12-14",
                "17:30",
                "America/Toronto",
                ReminderPreset.CUSTOM,
                customValue = 2,
                customUnit = ReminderOffsetUnit.HR,
            ),
        )
        assertEquals(
            "2026-12-11T22:30:00Z",
            computeReminderAtUtc(
                "2026-12-14",
                "17:30",
                "America/Toronto",
                ReminderPreset.CUSTOM,
                customValue = 3,
                customUnit = ReminderOffsetUnit.DAY,
            ),
        )
        assertNull(
            computeReminderAtUtc(
                "2026-12-14",
                "17:30",
                "America/Toronto",
                ReminderPreset.CUSTOM,
                customValue = null,
                customUnit = ReminderOffsetUnit.MIN,
            ),
        )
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
            TaskLifecycleEngine.computeNextRecurrenceDate(daily, "2026-12-11", "2026-12-14"),
        )

        // End date cutoff stops recurrence cleanly
        val bounded = RecurrenceRule(
            frequency = RecurrenceFrequency.DAILY,
            endDate = "2026-12-14",
            endMode = RecurrenceEndMode.UNTIL_DATE,
        )
        assertNull(TaskLifecycleEngine.computeNextRecurrenceDate(bounded, "2026-12-14", "2026-12-14"))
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
