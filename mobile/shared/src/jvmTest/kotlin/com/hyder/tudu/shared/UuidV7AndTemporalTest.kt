package com.hyder.tudu.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UuidV7AndTemporalTest {

    @Test
    fun generatesMonotonicRfc9562UuidV7AndRoundTrips16ByteBlob() {
        val baseMs = 1765740000000L
        val ids = List(25) { UuidV7.generate(baseMs) }

        for (i in ids.indices) {
            val id = ids[i]
            assertTrue(UuidV7.isValid(id), "Invalid UUID: $id")
            assertEquals('7', id[14], "Expected version 7 nibble in $id")
            val variantChar = id[19].lowercaseChar()
            assertTrue(variantChar in setOf('8', '9', 'a', 'b'), "Expected RFC 9562 variant nibble in $id")

            val bytes = UuidV7.parseToBytes(id)
            assertEquals(16, bytes.size)
            assertEquals(id, UuidV7.formatBytes(bytes))
            assertTrue(UuidV7.extractTimestampMs(bytes) >= baseMs)

            if (i > 0) {
                assertTrue(id > ids[i - 1], "Expected monotonic ordering: ${ids[i - 1]} < $id")
                assertTrue(UuidV7.compareBytesUnsigned(UuidV7.parseToBytes(ids[i - 1]), bytes) < 0)
            }
        }
        assertFalse(UuidV7.isValid("not-a-uuid"))
    }

    @Test
    fun computesLogicalDateAcrossTimezoneAndFourAmCutoff() {
        // 2026-12-14T07:30:00Z is 02:30 AM EST (America/Toronto, UTC-5) -> logical day 2026-12-13
        val beforeCutoffUtc = 1797233400000L
        assertEquals("2026-12-13", Temporal.computeLogicalDate(beforeCutoffUtc, "America/Toronto", cutoffHour = 4))

        // 2026-12-14T09:00:00Z is 04:00 AM EST (America/Toronto) -> logical day 2026-12-14
        val atCutoffUtc = 1797238800000L
        assertEquals("2026-12-14", Temporal.computeLogicalDate(atCutoffUtc, "America/Toronto", cutoffHour = 4))

        // Custom cutoff 02:00 puts 02:30 AM into 2026-12-14
        assertEquals("2026-12-14", Temporal.computeLogicalDate(beforeCutoffUtc, "America/Toronto", cutoffHour = 2))

        // Leap year & month helpers
        assertEquals(29, Temporal.daysInMonth("2028-02").size)
        assertEquals(31, Temporal.daysInMonth("2026-12").size)
        assertEquals("2026-09-15", Temporal.addDays("2026-12-14", -90))
        assertEquals(listOf("2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12"), Temporal.previousMonths("2026-12", 6))
    }
}
