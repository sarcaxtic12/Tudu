package com.hyder.tudu.tactile.haptics

import com.hyder.tudu.tactile.tokens.HapticTokenSpec
import com.hyder.tudu.tactile.tokens.TactileTokens

enum class HapticToken {
    PRESS_GLASS,
    DETENT_TICK,
    SCRUB_MICRO,
    THRESHOLD_ARM,
    CONFIRM_CALM,
    TIMER_ZERO,
    BOUNDARY_SOFT,
    REJECT_ERROR,
    ;

    fun spec(): HapticTokenSpec = when (this) {
        PRESS_GLASS -> TactileTokens.Haptic.pressGlass
        DETENT_TICK -> TactileTokens.Haptic.detentTick
        SCRUB_MICRO -> TactileTokens.Haptic.scrubMicro
        THRESHOLD_ARM -> TactileTokens.Haptic.thresholdArm
        CONFIRM_CALM -> TactileTokens.Haptic.confirmCalm
        TIMER_ZERO -> TactileTokens.Haptic.timerZero
        BOUNDARY_SOFT -> TactileTokens.Haptic.boundarySoft
        REJECT_ERROR -> TactileTokens.Haptic.rejectError
    }
}

enum class HapticTier {
    TIER_1_PWLE_ENVELOPE,
    TIER_2_PRIMITIVES,
    TIER_3_SEMANTIC_HAL,
    TIER_4_LOW_FIDELITY,
}

interface TactileHapticsEngine {
    val activeTier: HapticTier

    fun perform(token: HapticToken)
}

object NoOpTactileHapticsEngine : TactileHapticsEngine {
    override val activeTier: HapticTier = HapticTier.TIER_4_LOW_FIDELITY

    override fun perform(token: HapticToken) = Unit
}

class HapticDebounceGate(
    private val minIntervalMs: Long = TactileTokens.Haptic.minScrubCooldownMs,
    private val clockMs: () -> Long,
) {
    private var hasEmittedScrub: Boolean = false
    private var lastScrubTimestampMs: Long = 0L

    fun shouldEmit(token: HapticToken): Boolean {
        if (token != HapticToken.SCRUB_MICRO) {
            return true
        }
        val nowMs = clockMs()
        if (!hasEmittedScrub || nowMs - lastScrubTimestampMs >= minIntervalMs) {
            hasEmittedScrub = true
            lastScrubTimestampMs = nowMs
            return true
        }
        return false
    }
}
