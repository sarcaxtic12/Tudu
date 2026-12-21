package com.hyder.tudu.tactile.haptics

import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HapticsDebounceTest {

    @Test
    fun `scrub micro enforces 30ms minimum cooldown`() {
        var nowMs = 0L
        val gate = HapticDebounceGate(clockMs = { nowMs })

        assertTrue(gate.shouldEmit(HapticToken.SCRUB_MICRO), "Initial scrub at t=0ms should emit")

        nowMs = 1L
        assertFalse(gate.shouldEmit(HapticToken.SCRUB_MICRO), "Scrub at t=1ms should be debounced")

        nowMs = 29L
        assertFalse(gate.shouldEmit(HapticToken.SCRUB_MICRO), "Scrub at t=29ms should still be debounced")

        nowMs = 30L
        assertTrue(gate.shouldEmit(HapticToken.SCRUB_MICRO), "Scrub at t=30ms should emit")

        nowMs = 59L
        assertFalse(gate.shouldEmit(HapticToken.SCRUB_MICRO), "Scrub at t=59ms should be debounced")

        nowMs = 60L
        assertTrue(gate.shouldEmit(HapticToken.SCRUB_MICRO), "Scrub at t=60ms should emit")
    }

    @Test
    fun `discrete tokens always bypass scrub cooldown without resetting it`() {
        var nowMs = 100L
        val gate = HapticDebounceGate(clockMs = { nowMs })

        assertTrue(gate.shouldEmit(HapticToken.SCRUB_MICRO))

        val discreteTokens = HapticToken.entries.filter { it != HapticToken.SCRUB_MICRO }
        assertEquals(7, discreteTokens.size)

        nowMs = 105L
        for (token in discreteTokens) {
            assertTrue(gate.shouldEmit(token), "$token must bypass scrub cooldown")
            assertTrue(gate.shouldEmit(token), "$token must emit back-to-back without cooldown")
        }

        // Scrub cooldown should still be measured from t=100ms, unaffected by discrete tokens at t=105ms.
        nowMs = 129L
        assertFalse(gate.shouldEmit(HapticToken.SCRUB_MICRO))

        nowMs = 130L
        assertTrue(gate.shouldEmit(HapticToken.SCRUB_MICRO))
    }

    @Test
    fun `all eight haptic tokens map to canonical TactileTokens specs`() {
        assertEquals(8, HapticToken.entries.size)
        assertEquals(TactileTokens.Haptic.pressGlass, HapticToken.PRESS_GLASS.spec())
        assertEquals(TactileTokens.Haptic.detentTick, HapticToken.DETENT_TICK.spec())
        assertEquals(TactileTokens.Haptic.scrubMicro, HapticToken.SCRUB_MICRO.spec())
        assertEquals(TactileTokens.Haptic.thresholdArm, HapticToken.THRESHOLD_ARM.spec())
        assertEquals(TactileTokens.Haptic.confirmCalm, HapticToken.CONFIRM_CALM.spec())
        assertEquals(TactileTokens.Haptic.timerZero, HapticToken.TIMER_ZERO.spec())
        assertEquals(TactileTokens.Haptic.boundarySoft, HapticToken.BOUNDARY_SOFT.spec())
        assertEquals(TactileTokens.Haptic.rejectError, HapticToken.REJECT_ERROR.spec())
    }

    @Test
    fun `no-op engine exposes tier 4 and accepts all tokens safely`() {
        assertEquals(HapticTier.TIER_4_LOW_FIDELITY, NoOpTactileHapticsEngine.activeTier)
        for (token in HapticToken.entries) {
            NoOpTactileHapticsEngine.perform(token)
        }
    }
}
