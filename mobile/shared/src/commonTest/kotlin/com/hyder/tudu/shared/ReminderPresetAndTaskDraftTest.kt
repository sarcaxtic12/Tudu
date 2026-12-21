package com.hyder.tudu.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPresetAndTaskDraftTest {

    @Test
    fun allTwelveReminderPresetsRoundTripWireValuesAndComputeOffsets() {
        assertEquals(12, ReminderPreset.entries.size)

        val expectedWires = mapOf(
            ReminderPreset.OFF to ("off" to "Off"),
            ReminderPreset.AT_DUE_TIME to ("at_due_time" to "At due time"),
            ReminderPreset.MINUTES_5_BEFORE to ("5m_before" to "5 min before"),
            ReminderPreset.MINUTES_10_BEFORE to ("10m_before" to "10 min before"),
            ReminderPreset.MINUTES_15_BEFORE to ("15m_before" to "15m before"),
            ReminderPreset.MINUTES_30_BEFORE to ("30m_before" to "30m before"),
            ReminderPreset.HOUR_1_BEFORE to ("1h_before" to "1h before"),
            ReminderPreset.HOURS_2_BEFORE to ("2h_before" to "2 hours before"),
            ReminderPreset.DAY_1_9AM to ("1d_9am" to "1d before · 9 AM"),
            ReminderPreset.DAYS_2_9AM to ("2d_9am" to "2d before · 9 AM"),
            ReminderPreset.WEEK_1_BEFORE to ("1w_before" to "1w before"),
            ReminderPreset.CUSTOM to ("custom" to "Custom"),
        )
        assertEquals(12, expectedWires.size)

        for ((preset, pair) in expectedWires) {
            val (wire, label) = pair
            assertEquals(wire, preset.wireValue)
            assertEquals(label, preset.label)
            assertEquals(preset, ReminderPreset.fromWire(wire))
            assertEquals(preset, ReminderPreset.fromWire(wire.uppercase()))
        }
        assertEquals(ReminderPreset.OFF, ReminderPreset.fromWire(null))
        assertEquals(ReminderPreset.OFF, ReminderPreset.fromWire("unknown_wire"))

        // Anchor: 2026-12-14 17:30 America/Toronto (EST = UTC-5) -> 2026-12-14T22:30:00Z
        val tz = "America/Toronto"
        assertNull(computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.OFF))
        assertEquals("2026-12-14T22:30:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.AT_DUE_TIME))
        assertEquals("2026-12-14T22:25:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.MINUTES_5_BEFORE))
        assertEquals("2026-12-14T22:20:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.MINUTES_10_BEFORE))
        assertEquals("2026-12-14T22:15:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.MINUTES_15_BEFORE))
        assertEquals("2026-12-14T22:00:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.MINUTES_30_BEFORE))
        assertEquals("2026-12-14T21:30:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.HOUR_1_BEFORE))
        assertEquals("2026-12-14T20:30:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.HOURS_2_BEFORE))
        assertEquals("2026-12-13T14:00:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.DAY_1_9AM))
        assertEquals("2026-12-12T14:00:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.DAYS_2_9AM))
        assertEquals("2026-12-07T22:30:00Z", computeReminderAtUtc("2026-12-14", "17:30", tz, ReminderPreset.WEEK_1_BEFORE))
        assertEquals(
            "2026-12-14T22:18:00Z",
            computeReminderAtUtc(
                "2026-12-14",
                "17:30",
                tz,
                ReminderPreset.CUSTOM,
                customValue = 12,
                customUnit = ReminderOffsetUnit.MINUTES,
            ),
        )
    }

    @Test
    fun taskDraftDefaultsToNoDueDateTimeOrReminderAndMapsCleanlyViaToTask() {
        val blankDraft = TaskDraft(title = "  Review quarterly notes  ")
        assertNull(blankDraft.dueLocalDate)
        assertNull(blankDraft.dueTimeLocal)
        assertEquals(ReminderPreset.OFF, blankDraft.reminderPreset)
        assertNull(blankDraft.reminderCustomValue)
        assertEquals(ReminderOffsetUnit.MINUTES, blankDraft.reminderCustomUnit)
        assertEquals(TaskPriority.NONE, blankDraft.priority)

        // 2026-12-14 14:00:00 UTC -> 09:00 America/Toronto -> logical date 2026-12-14
        val nowUtc = 1_797_256_800_000L
        val task = blankDraft.toTask(nowUtc = nowUtc, tzIana = "America/Toronto")
        assertTrue(UuidV7.isValid(task.id))
        assertEquals("Review quarterly notes", task.title)
        assertEquals(TaskPriority.NONE, task.priority)
        assertEquals(TaskLifecycleEngine.STATUS_OPEN, task.status)
        assertNull(task.dueLocalDate)
        assertNull(task.initialDueLocalDate)
        assertNull(task.dueTimeLocal)
        assertNull(task.reminderAtUtc)
        assertEquals(ReminderPreset.OFF, task.reminderPreset)
        assertNull(task.reminderCustomValue)
        assertNull(task.reminderCustomUnit)
        assertEquals("2026-12-14", task.createdLogicalDate)

        // With explicit due date, time, and new 10m_before preset
        val scheduledDraft = TaskDraft(
            title = "Submit tax slip",
            priority = TaskPriority.HIGH,
            dueLocalDate = "2026-12-14",
            dueTimeLocal = "17:30",
            reminderPreset = ReminderPreset.MINUTES_10_BEFORE,
            estimatedMinutes = 25,
            tags = listOf("Finance", "Finance", "  "),
            recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
        )
        val scheduledTask = scheduledDraft.toTask(nowUtc = nowUtc, tzIana = "America/Toronto")
        assertEquals("2026-12-14", scheduledTask.dueLocalDate)
        assertEquals("17:30", scheduledTask.dueTimeLocal)
        assertEquals(ReminderPreset.MINUTES_10_BEFORE, scheduledTask.reminderPreset)
        assertNotNull(scheduledTask.reminderAtUtc)
        assertEquals(
            computeReminderAtUtcMillis("2026-12-14", "17:30", "America/Toronto", ReminderPreset.MINUTES_10_BEFORE),
            scheduledTask.reminderAtUtc,
        )
        assertEquals(1500, scheduledTask.estimatedSec)
        assertEquals(listOf("Finance"), scheduledTask.tags)
        assertEquals("RRULE:FREQ=MONTHLY", scheduledTask.recurrenceRuleWire)

        assertFailsWith<IllegalArgumentException> {
            TaskDraft(title = "   ").toTask(nowUtc = nowUtc)
        }
    }
}
