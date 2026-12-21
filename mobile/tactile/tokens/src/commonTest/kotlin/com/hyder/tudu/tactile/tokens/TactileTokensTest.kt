package com.hyder.tudu.tactile.tokens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TactileTokensTest {
    @Test
    fun `canonical spring tokens and haptic cooldown match DTCG contract`() {
        assertEquals(0.60f, TactileTokens.Spring.spatialExpressiveFast.dampingRatio)
        assertEquals(800.0f, TactileTokens.Spring.spatialExpressiveFast.stiffness)
        assertEquals(0.80f, TactileTokens.Spring.spatialExpressiveDefault.dampingRatio)
        assertEquals(380.0f, TactileTokens.Spring.spatialExpressiveDefault.stiffness)
        assertEquals(1.0f, TactileTokens.Spring.effectsDefault.dampingRatio)
        assertEquals(1600.0f, TactileTokens.Spring.effectsDefault.stiffness)
        assertEquals(30L, TactileTokens.Haptic.minScrubCooldownMs)
        assertTrue(TactileTokens.Glass.lightRegularAlpha >= 0.80f)
    }
}
