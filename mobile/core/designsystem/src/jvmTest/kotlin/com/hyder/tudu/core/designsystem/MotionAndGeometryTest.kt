package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionAndGeometryTest {

    @Test
    fun hyperbolicOverdragIsMonotonicSymmetricAndBoundedBelow48Dp() {
        assertEquals(0f, AppMotionScheme.hyperbolicOverdrag(0f))

        val d10 = AppMotionScheme.hyperbolicOverdrag(10f)
        val d50 = AppMotionScheme.hyperbolicOverdrag(50f)
        val d500 = AppMotionScheme.hyperbolicOverdrag(500f)

        assertTrue(d10 > 0f && d10 < d50 && d50 < d500)
        assertTrue(d500 < AppMotionScheme.OVERDRAG_MAX_DP)
        assertEquals(-d50, AppMotionScheme.hyperbolicOverdrag(-50f))
    }

    @Test
    fun reducedMotionDegradesSpringsToInstantSnaps() {
        val normal = AppMotionScheme(reducedMotion = false)
        val reduced = AppMotionScheme(reducedMotion = true)

        assertTrue(normal.resolve(normal.spatialFast) is SpringSpec)
        assertTrue(normal.resolve(normal.effectsDefault) is SpringSpec)
        assertTrue(reduced.resolve(reduced.spatialFast) is SnapSpec)
        assertTrue(reduced.resolve(reduced.spatialDefault) is SnapSpec)
        assertTrue(reduced.resolve(reduced.effectsFast) is SnapSpec)
    }

    @Test
    fun concentricDockSpacingPreserves48DpMinimumTouchTarget() {
        val spacing = AppSpacing()
        val innerTabHeight = spacing.dockNavHeight - spacing.dockInternalPadding * 2
        assertEquals(spacing.minTouchTarget, innerTabHeight)
    }

    @Test
    fun typographyEnforcesTabularNumeralsOnAllNumericRoles() {
        val typo = AppTypography.create()
        assertEquals("tnum", typo.timerHero.fontFeatureSettings)
        assertEquals("tnum", typo.displayLg.fontFeatureSettings)
        assertEquals("tnum", typo.labelLg.fontFeatureSettings)
        assertEquals("tnum", typo.labelMd.fontFeatureSettings)
        assertEquals("tnum", typo.labelSm.fontFeatureSettings)
        assertEquals("tnum", typo.bodyMd.tabular().fontFeatureSettings)
    }
}
