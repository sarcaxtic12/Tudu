package com.hyder.tudu.tactile.haptics

class IosTactileHapticsEngine(
    private val enabledProvider: () -> Boolean = { true },
) : TactileHapticsEngine {
    override val activeTier: HapticTier = HapticTier.TIER_4_LOW_FIDELITY

    override fun perform(token: HapticToken) {
        if (!enabledProvider()) return
    }
}
