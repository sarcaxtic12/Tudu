package com.hyder.tudu.tactile.compose

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.resolveEffectiveGlassTier
import com.hyder.tudu.tactile.compose.glass.resolveGlassScrimAlpha
import com.hyder.tudu.tactile.compose.motion.TuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.shape.resolveConcentricRadius
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TactileComposeTest {

    @Test
    fun resolveEffectiveGlassTierCoversAllFourTiers() {
        // API 33+ normal -> HIGH
        assertEquals(
            GlassRenderTier.HIGH,
            resolveEffectiveGlassTier(
                apiLevel = 33,
                supportsBlur = true,
                thermalHeadroom = 0.25f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )

        // API 33+ with thermal headroom 0.9 -> BALANCED
        assertEquals(
            GlassRenderTier.BALANCED,
            resolveEffectiveGlassTier(
                apiLevel = 34,
                supportsBlur = true,
                thermalHeadroom = 0.9f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )

        // API 33+ with moderate thermal status -> BALANCED
        assertEquals(
            GlassRenderTier.BALANCED,
            resolveEffectiveGlassTier(
                apiLevel = 35,
                supportsBlur = true,
                thermalHeadroom = Float.NaN,
                isSevereThermal = false,
                isModerateThermal = true,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.TINTED,
            ),
        )

        // API 31 -> FROSTED_BLUR
        assertEquals(
            GlassRenderTier.FROSTED_BLUR,
            resolveEffectiveGlassTier(
                apiLevel = 31,
                supportsBlur = true,
                thermalHeadroom = 0.2f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )

        // API 29 -> STATIC_MATTE
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 29,
                supportsBlur = true,
                thermalHeadroom = 0.1f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )

        // High contrast text -> STATIC_MATTE
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 36,
                supportsBlur = true,
                thermalHeadroom = 0.1f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = true,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )

        // Solid clarity -> STATIC_MATTE
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 36,
                supportsBlur = true,
                thermalHeadroom = 0.1f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.SOLID,
            ),
        )

        // Severe thermal -> STATIC_MATTE
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 36,
                supportsBlur = true,
                thermalHeadroom = 0.5f,
                isSevereThermal = true,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )

        // Power save mode / reduced transparency / unsupported blur -> STATIC_MATTE
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 36,
                supportsBlur = true,
                thermalHeadroom = 0.1f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = true,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 36,
                supportsBlur = true,
                thermalHeadroom = 0.1f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = true,
                clarity = GlassClarity.REGULAR,
            ),
        )
        assertEquals(
            GlassRenderTier.STATIC_MATTE,
            resolveEffectiveGlassTier(
                apiLevel = 36,
                supportsBlur = false,
                thermalHeadroom = 0.1f,
                isSevereThermal = false,
                isModerateThermal = false,
                isPowerSaveMode = false,
                isHighContrastText = false,
                reducedTransparency = false,
                clarity = GlassClarity.REGULAR,
            ),
        )
    }

    @Test
    fun resolveGlassScrimAlphaEnforcesApcaLightPorcelainFloors() {
        val lightRegular = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.HIGH,
            hasDarkBackdropBleed = false,
        )
        val lightAdaptive = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.HIGH,
            hasDarkBackdropBleed = true,
        )
        val lightTinted = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.TINTED,
            tier = GlassRenderTier.HIGH,
        )
        val lightSolid = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.SOLID,
            tier = GlassRenderTier.HIGH,
        )
        val matteFallback = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.STATIC_MATTE,
        )

        assertTrue(lightRegular >= 0.82f, "Expected Light Porcelain regular alpha >= 0.82, got $lightRegular")
        assertTrue(lightAdaptive >= 0.86f, "Expected Light Porcelain adaptive alpha >= 0.86, got $lightAdaptive")
        assertTrue(lightTinted >= 0.90f, "Expected Light Porcelain tinted alpha >= 0.90, got $lightTinted")
        assertEquals(TactileTokens.Glass.solidAlpha, lightSolid)
        assertEquals(TactileTokens.Glass.solidAlpha, matteFallback)

        val darkRegular = resolveGlassScrimAlpha(
            isDarkTheme = true,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.HIGH,
        )
        val darkTinted = resolveGlassScrimAlpha(
            isDarkTheme = true,
            clarity = GlassClarity.TINTED,
            tier = GlassRenderTier.HIGH,
        )
        assertEquals(TactileTokens.Glass.darkRegularAlpha, darkRegular)
        assertEquals(TactileTokens.Glass.darkTintedAlpha, darkTinted)
    }

    @Test
    fun resolveConcentricRadiusEnforcesMaxFallback() {
        assertEquals(20.dp, resolveConcentricRadius(outerRadius = 28.dp, padding = 8.dp))
        assertEquals(12.dp, resolveConcentricRadius(outerRadius = 20.dp, padding = 24.dp))
        assertEquals(12.dp, resolveConcentricRadius(outerRadius = 0.dp, padding = 4.dp))
        assertEquals(10.dp, resolveConcentricRadius(outerRadius = 16.dp, padding = 10.dp, minFallbackRadius = 10.dp))
    }

    @Test
    fun tuduAnimationEngineExposesAllEightCategoriesAndSnapOnReducedMotion() {
        val engine = TuduAnimationEngine.Default

        assertEquals(0.96f, engine.buttons.pressedScale)
        assertEquals(HapticToken.PRESS_GLASS, engine.buttons.pressHaptic)
        assertEquals(1.06f, engine.pages.maxLiquidStretchX)
        assertEquals(0.92f, engine.popups.enterScaleFrom)
        assertEquals(16f, engine.popups.enterOffsetYDp)
        assertEquals(HapticToken.BOUNDARY_SOFT, engine.dockComposer.boundaryHaptic)
        assertEquals(0.97f, engine.calendar.monthEnterScale)
        assertEquals(30, engine.lists.entryStaggerMs)
        assertEquals(5, engine.lists.maxStaggeredItems)
        assertEquals(150, engine.lists.unifiedExitDurationMs)
        assertEquals(TactileTokens.Spring.spatialStandardFast, engine.numeric.rollSpatialSpring)
        assertEquals(3, engine.feedback.shakeCycles)
        assertEquals(6f, engine.feedback.shakeAmplitudeDp)
        assertEquals(1000L, engine.feedback.loadingSuppressionDelayMs)
        assertEquals(HapticToken.REJECT_ERROR, engine.feedback.errorHaptic)

        val reducedSpec = engine.buttons.releaseSpring.toComposeSpec<Float>(reducedMotion = true)
        assertIs<SnapSpec<Float>>(reducedSpec)

        val normalSpec = engine.buttons.releaseSpring.toComposeSpec<Float>(reducedMotion = false)
        assertIs<SpringSpec<Float>>(normalSpec)
    }
}
