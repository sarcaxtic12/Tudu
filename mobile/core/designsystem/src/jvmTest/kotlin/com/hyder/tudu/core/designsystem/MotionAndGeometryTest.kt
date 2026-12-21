package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.motion.TuduAnimationEngine
import com.hyder.tudu.tactile.compose.shape.ContinuousSquircleShape
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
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

        for (preset in PillAnimationPreset.entries) {
            assertTrue(preset.resolveScaleSpec(normal) is SpringSpec)
            assertTrue(preset.resolveScaleSpec(reduced) is SnapSpec)
        }
    }

    @Test
    fun appMotionSchemeMatchesTactileTokensSpringOneToOne() {
        val motion = AppMotionScheme(reducedMotion = false)

        assertEquals(TactileTokens.Spring.spatialExpressiveFast.dampingRatio, motion.spatialFast.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialExpressiveFast.stiffness, motion.spatialFast.stiffness)

        assertEquals(TactileTokens.Spring.spatialExpressiveDefault.dampingRatio, motion.spatialDefault.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialExpressiveDefault.stiffness, motion.spatialDefault.stiffness)

        assertEquals(TactileTokens.Spring.spatialExpressiveSlow.dampingRatio, motion.spatialSlow.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialExpressiveSlow.stiffness, motion.spatialSlow.stiffness)

        assertEquals(TactileTokens.Spring.spatialStandardFast.dampingRatio, motion.standardFast.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialStandardFast.stiffness, motion.standardFast.stiffness)

        assertEquals(TactileTokens.Spring.spatialStandardDefault.dampingRatio, motion.standardDefault.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialStandardDefault.stiffness, motion.standardDefault.stiffness)

        assertEquals(TactileTokens.Spring.effectsFast.dampingRatio, motion.effectsFast.dampingRatio)
        assertEquals(TactileTokens.Spring.effectsFast.stiffness, motion.effectsFast.stiffness)

        assertEquals(TactileTokens.Spring.effectsDefault.dampingRatio, motion.effectsDefault.dampingRatio)
        assertEquals(TactileTokens.Spring.effectsDefault.stiffness, motion.effectsDefault.stiffness)

        assertEquals(TactileTokens.Spring.effectsSlow.dampingRatio, motion.effectsSlow.dampingRatio)
        assertEquals(TactileTokens.Spring.effectsSlow.stiffness, motion.effectsSlow.stiffness)

        assertEquals(TactileTokens.Spring.overdragMaxDp, AppMotionScheme.OVERDRAG_MAX_DP)
        assertEquals(TactileTokens.Spring.overdragResistance, AppMotionScheme.OVERDRAG_RESISTANCE)
    }

    @Test
    fun pillAnimationPresetsMatchVerifiedSpringSpecs() {
        val motion = AppMotionScheme(reducedMotion = false)
        val buttonRelease = TuduAnimationEngine.Default.buttons.releaseSpring

        assertEquals(0.93f, PillAnimationPreset.POP.pressedScale)
        val popSpec = PillAnimationPreset.POP.springSpec(motion)
        assertEquals(TactileTokens.Spring.spatialExpressiveFast.dampingRatio, popSpec.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialExpressiveFast.stiffness, popSpec.stiffness)

        assertEquals(0.92f, PillAnimationPreset.BOUNCE.pressedScale)
        val bounceSpec = PillAnimationPreset.BOUNCE.springSpec(motion)
        assertEquals(buttonRelease.dampingRatio, bounceSpec.dampingRatio)
        assertEquals(buttonRelease.stiffness, bounceSpec.stiffness)

        assertEquals(0.97f, PillAnimationPreset.SETTLE.pressedScale)
        val settleSpec = PillAnimationPreset.SETTLE.springSpec(motion)
        assertEquals(TactileTokens.Spring.spatialStandardFast.dampingRatio, settleSpec.dampingRatio)
        assertEquals(TactileTokens.Spring.spatialStandardFast.stiffness, settleSpec.stiffness)
    }

    @Test
    fun pillSizeScalePreservesCircularGeometryAndOpticalPadding() {
        assertEquals(32.dp, TuduPillSize.SM.circularDiameter)
        assertEquals(40.dp, TuduPillSize.MD.circularDiameter)
        assertEquals(48.dp, TuduPillSize.LG.circularDiameter)
        assertEquals(56.dp, TuduPillSize.FAB.circularDiameter)

        val minTouch = AppSpacing().minTouchTarget
        for (size in TuduPillSize.entries) {
            assertEquals(size.visualHeight, size.circularDiameter)
            assertTrue(size.iconSize < size.visualHeight, "$size iconSize must fit inside visualHeight")
            assertTrue(size.padTextH > size.padIconH, "$size optical padding requires padTextH > padIconH")
            assertTrue(
                size.touchTargetSize(minTouch) >= minTouch,
                "$size touch target must clear 48dp minimum",
            )
        }
        assertEquals(48.dp, TuduPillSize.SM.touchTargetSize(minTouch))
        assertEquals(48.dp, TuduPillSize.MD.touchTargetSize(minTouch))
        assertEquals(48.dp, TuduPillSize.LG.touchTargetSize(minTouch))
        assertEquals(56.dp, TuduPillSize.FAB.touchTargetSize(minTouch))
    }

    @Test
    fun shortTextPillMinWidthFloorNeverDropsBelowVisualHeight() {
        for (size in TuduPillSize.entries) {
            assertTrue(
                size.minTextPillWidth >= size.visualHeight,
                "$size short-text pill minWidth (${size.minTextPillWidth}) must be >= visualHeight (${size.visualHeight})",
            )
            assertEquals(size.visualHeight, size.minTextPillWidth)
        }
    }

    @Test
    fun themePolarityResolvesCleanlyAcrossDarkLightDarkTransitions() {
        val dark1 = resolveAppColors(polarity = ThemePolarity.DARK, systemDark = false)
        val light = resolveAppColors(polarity = ThemePolarity.LIGHT, systemDark = true)
        val dark2 = resolveAppColors(polarity = ThemePolarity.DARK, systemDark = false)

        assertTrue(dark1.isDark)
        assertFalse(light.isDark)
        assertTrue(dark2.isDark)
        assertEquals(DarkCharcoalColors, dark1)
        assertEquals(LightPorcelainColors, light)
        assertEquals(dark1, dark2)
        assertNotEquals(dark1.bgCanvas, light.bgCanvas)
        assertNotEquals(dark1.glassDockBase, light.glassDockBase)
        assertNotEquals(dark1.borderGlassRim, light.borderGlassRim)

        val darkHc = resolveAppColors(polarity = ThemePolarity.SYSTEM, systemDark = true, highContrast = true)
        val lightHc = resolveAppColors(polarity = ThemePolarity.SYSTEM, systemDark = false, highContrast = true)
        assertEquals(DarkHighContrastColors, darkHc)
        assertEquals(LightHighContrastColors, lightHc)
    }

    @Test
    fun concentricDockSpacingPreserves48DpMinimumTouchTarget() {
        val spacing = AppSpacing()
        val innerTabHeight = spacing.dockNavHeight - spacing.dockInternalPadding * 2
        assertEquals(spacing.minTouchTarget, innerTabHeight)
        assertEquals(48.dp, resolveNavTabHeight(navHeight = 56.dp, internalPadding = 4.dp))
    }

    @Test
    fun fourTabDockIncludesMenuAndConcentricSheetShapes() {
        assertEquals(
            listOf(TuduTab.TASKS, TuduTab.FOCUS, TuduTab.SPEND, TuduTab.MENU),
            TuduTab.entries,
        )
        assertEquals(TuduIconGlyph.MENU, TuduTab.MENU.glyph)

        val shapes = AppShapes()
        assertEquals(
            ContinuousSquircleShape(36.dp, TactileTokens.Shape.cornerSmoothing),
            shapes.sheetOuter,
        )
        assertEquals(
            ContinuousSquircleShape(24.dp, TactileTokens.Shape.cornerSmoothing),
            shapes.nestedStrip,
        )
        assertEquals(
            ContinuousSquircleShape(14.dp, TactileTokens.Shape.cornerSmoothing),
            shapes.subRow,
        )
        assertEquals(
            ContinuousSquircleShape(6.dp, TactileTokens.Shape.cornerSmoothing),
            shapes.checkbox,
        )

        assertEquals(
            listOf(
                MenuDensityStyle.GROUPED_CARDS,
                MenuDensityStyle.COMPACT_LIST,
                MenuDensityStyle.MINIMAL,
            ),
            MenuDensityStyle.entries,
        )
    }

    @Test
    fun typographyEnforcesTabularNumeralsOnAllNumericRoles() {
        val typo = AppTypography.create()
        assertEquals("tnum", typo.timerHero.fontFeatureSettings)
        assertEquals("tnum", typo.displayLg.fontFeatureSettings)
        assertEquals("tnum", typo.labelLg.fontFeatureSettings)
        assertEquals("tnum", typo.labelMd.fontFeatureSettings)
        assertEquals("tnum", typo.labelSm.fontFeatureSettings)
        assertEquals("tnum", typo.monoSm.fontFeatureSettings)
        assertEquals(FontFamily.Monospace, typo.monoSm.fontFamily)
        assertEquals("tnum", typo.bodyMd.tabular().fontFeatureSettings)
    }
}
