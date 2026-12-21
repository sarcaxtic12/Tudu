package com.hyder.tudu.tactile.physics

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * 1D gesture velocity tracker using the impulse kinetic work strategy over a
 * sliding time window, rejecting stale gestures when the pointer pauses.
 *
 * Positions are in arbitrary spatial units; timestamps are in milliseconds.
 * Returned velocity is in units per second.
 */
class ImpulseVelocityTracker(
    val historyWindowMs: Long = 100L,
    val pointerStoppedThresholdMs: Long = 40L,
) {
    init {
        require(historyWindowMs > 0L) { "historyWindowMs must be > 0, got $historyWindowMs" }
        require(pointerStoppedThresholdMs > 0L) {
            "pointerStoppedThresholdMs must be > 0, got $pointerStoppedThresholdMs"
        }
    }

    private data class Sample(
        val timeMs: Long,
        val position: Double,
    )

    private val samples = ArrayDeque<Sample>()

    fun addPosition(timeMs: Long, position: Double) {
        require(position.isFinite()) { "position must be finite" }

        if (samples.isNotEmpty() && timeMs < samples.last().timeMs) {
            // Non-monotonic timestamp indicates a new stream; reset history.
            samples.clear()
        }

        samples.addLast(Sample(timeMs = timeMs, position = position))

        // Trim samples outside the sliding history window (keep at most one anchor if needed).
        val cutoffTimeMs = timeMs - historyWindowMs
        while (samples.size > 1 && samples.first().timeMs < cutoffTimeMs) {
            samples.removeFirst()
        }
    }

    fun calculateVelocity(currentTimeMs: Long? = null): Double {
        if (samples.size < 2) return 0.0

        val latestSample = samples.last()
        if (currentTimeMs != null && currentTimeMs - latestSample.timeMs >= pointerStoppedThresholdMs) {
            return 0.0
        }

        // Walk backwards from latest sample to find the contiguous active gesture slice.
        var startIndex = samples.lastIndex
        var previousTimeMs = latestSample.timeMs
        for (i in samples.lastIndex - 1 downTo 0) {
            val sample = samples[i]
            val ageMs = latestSample.timeMs - sample.timeMs
            val deltaFromNextMs = previousTimeMs - sample.timeMs
            if (ageMs > historyWindowMs || deltaFromNextMs >= pointerStoppedThresholdMs) {
                break
            }
            startIndex = i
            previousTimeMs = sample.timeMs
        }

        if (startIndex >= samples.lastIndex) {
            return 0.0
        }

        var work = 0.0
        var isFirstSegment = true
        for (i in startIndex until samples.lastIndex) {
            val older = samples[i]
            val newer = samples[i + 1]
            val dtMs = newer.timeMs - older.timeMs
            if (dtMs <= 0L) continue

            val dtSeconds = dtMs / 1000.0
            val vPrev = kineticEnergyToVelocity(work)
            val vCurr = (newer.position - older.position) / dtSeconds
            work += (vCurr - vPrev) * abs(vCurr)
            if (isFirstSegment) {
                work *= 0.5
                isFirstSegment = false
            }
        }

        return kineticEnergyToVelocity(work)
    }

    fun reset() {
        samples.clear()
    }

    private fun kineticEnergyToVelocity(work: Double): Double {
        return sign(work) * sqrt(2.0 * abs(work))
    }
}
