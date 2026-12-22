package com.hyder.tudu.tactile.compose

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.canRenderLiveGlassSlice
import com.hyder.tudu.tactile.compose.glass.computeGlassBackdropRelativeOrigin
import com.hyder.tudu.tactile.compose.glass.computeGlassOverscanMarginPx
import com.hyder.tudu.tactile.compose.glass.resolveAdaptiveGlassBlurRadiusPx
import com.hyder.tudu.tactile.compose.glass.resolveEffectiveGlassTier
import com.hyder.tudu.tactile.compose.glass.resolveGlassScrimAlpha
import com.hyder.tudu.tactile.compose.glass.shouldPublishBackdropDrawVersion
import com.hyder.tudu.tactile.compose.motion.TuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.overlay.TuduModalOverlayController
import com.hyder.tudu.tactile.compose.overlay.TuduOverlayEntry
import com.hyder.tudu.tactile.compose.overlay.resolveAnchoredDropdownPosition
import com.hyder.tudu.tactile.compose.shape.resolveConcentricOuterRadius
import com.hyder.tudu.tactile.compose.shape.resolveConcentricRadius
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun resolveConcentricOuterRadiusHugsInnerPillCurves() {
        assertEquals(36.dp, resolveConcentricOuterRadius(innerRadius = 24.dp, padding = 12.dp))
        assertEquals(40.dp, resolveConcentricOuterRadius(innerRadius = 24.dp, padding = 16.dp))
        assertEquals(12.dp, resolveConcentricOuterRadius(innerRadius = (-4).dp, padding = 12.dp))
        assertEquals(24.dp, resolveConcentricOuterRadius(innerRadius = 24.dp, padding = (-2).dp))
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

    @Test
    fun modalOverlayControllerDistinguishesHasActiveAndHasDimmedOverlay() {
        val controller = TuduModalOverlayController()
        assertFalse(controller.hasActiveOverlay)
        assertFalse(controller.hasDimmedOverlay)

        var dropdownDismissed = 0
        var modalDismissed = 0

        val dropdownId = controller.allocateId()
        controller.upsert(
            TuduOverlayEntry(
                id = dropdownId,
                onDismissRequest = { dropdownDismissed += 1 },
                content = {},
                dimBackdrop = false,
                anchorBoundsInRoot = Rect(left = 20f, top = 80f, right = 180f, bottom = 128f),
            ),
        )
        assertTrue(controller.hasActiveOverlay, "Anchored dropdown must activate predictive back")
        assertFalse(controller.hasDimmedOverlay, "Anchored dropdown must NOT dim/blur root backdrop")

        val modalId = controller.allocateId()
        controller.upsert(
            TuduOverlayEntry(
                id = modalId,
                onDismissRequest = { modalDismissed += 1 },
                content = {},
                dimBackdrop = true,
                anchorBoundsInRoot = null,
            ),
        )
        assertTrue(controller.hasActiveOverlay)
        assertTrue(controller.hasDimmedOverlay, "Dimmed modal must trigger root backdrop blur/dim")

        controller.dismissTop()
        assertEquals(1, modalDismissed)
        assertEquals(0, dropdownDismissed)

        controller.remove(modalId)
        assertTrue(controller.hasActiveOverlay)
        assertFalse(controller.hasDimmedOverlay)

        controller.dismissTop()
        assertEquals(1, dropdownDismissed)

        controller.remove(dropdownId)
        assertFalse(controller.hasActiveOverlay)
        assertFalse(controller.hasDimmedOverlay)
    }

    @Test
    fun resolveAnchoredDropdownPositionPlacesBelowFlipsAboveAndClampsHorizontally() {
        val viewport = IntSize(width = 400, height = 800)
        val popup = IntSize(width = 220, height = 200)
        val margin = 12
        val gap = 6

        // Standard placement directly below anchor
        val below = resolveAnchoredDropdownPosition(
            anchorBounds = Rect(left = 40f, top = 100f, right = 160f, bottom = 148f),
            popupSize = popup,
            viewportSize = viewport,
            horizontalMarginPx = margin,
            verticalGapPx = gap,
        )
        assertFalse(below.placedAbove)
        assertEquals(IntOffset(40, 154), below.offset)

        // Near bottom edge -> automatically flips above anchor
        val above = resolveAnchoredDropdownPosition(
            anchorBounds = Rect(left = 40f, top = 660f, right = 160f, bottom = 708f),
            popupSize = popup,
            viewportSize = viewport,
            horizontalMarginPx = margin,
            verticalGapPx = gap,
        )
        assertTrue(above.placedAbove)
        assertEquals(IntOffset(40, 454), above.offset)

        // Near right edge -> clamped inside right 12px margin (400 - 220 - 12 = 168)
        val clampedRight = resolveAnchoredDropdownPosition(
            anchorBounds = Rect(left = 300f, top = 120f, right = 388f, bottom = 164f),
            popupSize = popup,
            viewportSize = viewport,
            horizontalMarginPx = margin,
            verticalGapPx = gap,
        )
        assertEquals(168, clampedRight.offset.x)

        // Near left edge -> clamped inside left 12px margin
        val clampedLeft = resolveAnchoredDropdownPosition(
            anchorBounds = Rect(left = 2f, top = 120f, right = 90f, bottom = 164f),
            popupSize = popup,
            viewportSize = viewport,
            horizontalMarginPx = margin,
            verticalGapPx = gap,
        )
        assertEquals(12, clampedLeft.offset.x)
    }

    @Test
    fun liquidGlassSliceGuardsAndCoordinateHelpersEnforceSafety() {
        assertTrue(
            canRenderLiveGlassSlice(
                enabled = true,
                tier = GlassRenderTier.HIGH,
                hasBackdrop = true,
                nodeWidthPx = 120f,
                nodeHeightPx = 56f,
                backdropWidthPx = 1080,
                backdropHeightPx = 2400,
            ),
        )
        assertFalse(
            canRenderLiveGlassSlice(
                enabled = false,
                tier = GlassRenderTier.HIGH,
                hasBackdrop = true,
                nodeWidthPx = 120f,
                nodeHeightPx = 56f,
                backdropWidthPx = 1080,
                backdropHeightPx = 2400,
            ),
        )
        assertFalse(
            canRenderLiveGlassSlice(
                enabled = true,
                tier = GlassRenderTier.STATIC_MATTE,
                hasBackdrop = true,
                nodeWidthPx = 120f,
                nodeHeightPx = 56f,
                backdropWidthPx = 1080,
                backdropHeightPx = 2400,
            ),
        )
        assertFalse(
            canRenderLiveGlassSlice(
                enabled = true,
                tier = GlassRenderTier.HIGH,
                hasBackdrop = false,
                nodeWidthPx = 120f,
                nodeHeightPx = 56f,
                backdropWidthPx = 1080,
                backdropHeightPx = 2400,
            ),
        )
        assertFalse(
            canRenderLiveGlassSlice(
                enabled = true,
                tier = GlassRenderTier.HIGH,
                hasBackdrop = true,
                nodeWidthPx = 1f,
                nodeHeightPx = 56f,
                backdropWidthPx = 1080,
                backdropHeightPx = 2400,
            ),
        )
        assertFalse(
            canRenderLiveGlassSlice(
                enabled = true,
                tier = GlassRenderTier.HIGH,
                hasBackdrop = true,
                nodeWidthPx = 120f,
                nodeHeightPx = 56f,
                backdropWidthPx = 0,
                backdropHeightPx = 2400,
            ),
        )

        assertEquals(0f, computeGlassOverscanMarginPx(0f))
        assertEquals(0f, computeGlassOverscanMarginPx(0.5f))
        assertEquals(27f, computeGlassOverscanMarginPx(18f))

        assertEquals(
            Offset(36f, 520f),
            computeGlassBackdropRelativeOrigin(
                nodeOriginInRoot = Offset(48f, 640f),
                backdropOriginInRoot = Offset(12f, 120f),
            ),
        )
    }

    @Test
    fun adaptiveGlassBlurScalesDynamicallyAcrossDensitiesAndTiersWithoutPixelCap() {
        // 18dp dock blur scales proportionally across mdpi (1x), xxhdpi (3x), and QHD+ xxxhdpi (4x)
        assertEquals(18f, resolveAdaptiveGlassBlurRadiusPx(18f, density = 1f, tier = GlassRenderTier.HIGH), 0.01f)
        assertEquals(54f, resolveAdaptiveGlassBlurRadiusPx(18f, density = 3f, tier = GlassRenderTier.HIGH), 0.01f)
        assertEquals(72f, resolveAdaptiveGlassBlurRadiusPx(18f, density = 4f, tier = GlassRenderTier.HIGH), 0.01f)

        // Thermal BALANCED and API 31-32 FROSTED_BLUR step down proportionally in dp-space
        val balancedAt4x = resolveAdaptiveGlassBlurRadiusPx(18f, density = 4f, tier = GlassRenderTier.BALANCED)
        val highAt4x = resolveAdaptiveGlassBlurRadiusPx(18f, density = 4f, tier = GlassRenderTier.HIGH)
        assertTrue(balancedAt4x > 0f && balancedAt4x < highAt4x)

        val frostedAt3x = resolveAdaptiveGlassBlurRadiusPx(18f, density = 3f, tier = GlassRenderTier.FROSTED_BLUR)
        assertTrue(frostedAt3x > 0f && frostedAt3x < resolveAdaptiveGlassBlurRadiusPx(18f, density = 3f, tier = GlassRenderTier.HIGH))

        // STATIC_MATTE and invalid/zero inputs resolve cleanly to 0px
        assertEquals(0f, resolveAdaptiveGlassBlurRadiusPx(18f, density = 3f, tier = GlassRenderTier.STATIC_MATTE))
        assertEquals(0f, resolveAdaptiveGlassBlurRadiusPx(0f, density = 3f, tier = GlassRenderTier.HIGH))
        assertEquals(0f, resolveAdaptiveGlassBlurRadiusPx(Float.NaN, density = 3f, tier = GlassRenderTier.HIGH))
    }

    @Test
    fun backdropDrawVersionPublishesOnFrameOneAndSkipsDuplicateScrollTick() {
        // Frame 1 (fromContentTick == 0, lastRecorded == -1) MUST publish so sibling glass renders immediately
        assertTrue(
            shouldPublishBackdropDrawVersion(
                fromContentTick = 0L,
                lastRecordedContentVersion = -1L,
                currentContentCount = 0L,
            ),
        )
        // Normal content redraw without scroll tick (fromContentTick == lastRecorded) publishes
        assertTrue(
            shouldPublishBackdropDrawVersion(
                fromContentTick = 0L,
                lastRecordedContentVersion = 0L,
                currentContentCount = 0L,
            ),
        )
        // Scroll tick already bumped drawVersion ahead of draw pass -> skip redundant second publish
        assertFalse(
            shouldPublishBackdropDrawVersion(
                fromContentTick = 1L,
                lastRecordedContentVersion = 0L,
                currentContentCount = 1L,
            ),
        )
        // Subsequent non-scroll redraw at same contentTick=1 publishes again
        assertTrue(
            shouldPublishBackdropDrawVersion(
                fromContentTick = 1L,
                lastRecordedContentVersion = 1L,
                currentContentCount = 1L,
            ),
        )
    }
}
