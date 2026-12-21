// GENERATED FILE — DO NOT EDIT DIRECTLY.
// Source of truth: tokens/tudu.tokens.json (W3C DTCG 2025.10).
// Regenerate via: npm run tokens:generate
package com.hyder.tudu.tactile.tokens

data class SpringTokenSpec(
    val dampingRatio: Float,
    val stiffness: Float,
)

data class HapticTokenSpec(
    val intensity: Float,
    val sharpness: Float,
)

object TactileTokens {
    object DarkColors {
        const val bgOuter: Long = 0xFF0B0B0DL
        const val bgCanvas: Long = 0xFF0B0B0DL
        const val bgSurfaceLow: Long = 0xFF121316L
        const val bgSurface1: Long = 0xFF18191CL
        const val bgSurface2: Long = 0xFF232429L
        const val bgSurface3: Long = 0xFF2C2E35L
        const val borderHairline: Long = 0xFF2C2E35L
        const val borderOutline: Long = 0xFF5C5D65L
        const val borderOutlineVariant: Long = 0xFF5C5D65L
        const val borderGlassRim: Long = 0xFF5C5D65L
        const val textPrimary: Long = 0xFFF4F5F7L
        const val textHero: Long = 0xFFFFFFFFL
        const val textSecondary: Long = 0xFFC4C7CEL
        const val textMuted: Long = 0xFF9B9EA6L
        const val primaryAction: Long = 0xFFECEEF2L
        const val onPrimaryAction: Long = 0xFF0B0B0DL
        const val accentPrimary: Long = 0xFFC4D0E0L
        const val priorityAccent: Long = 0xFFC4D0E0L
        const val priorityContainer: Long = 0xFF20252EL
        const val sagePositive: Long = 0xFF74B490L
        const val sageContainer: Long = 0xFF16261EL
        const val alertAccent: Long = 0xFFC2A6BCL
        const val alertContainer: Long = 0xFF261F25L
        const val slateFocus: Long = 0xFF849EC4L
        const val slateContainer: Long = 0xFF19212CL
        const val priorityPin: Long = 0xFFC4D0E0L
        const val priorityUrgent: Long = 0xFFC2A6BCL
        const val priorityUrgentContainer: Long = 0xFF261F25L
        const val timerActive: Long = 0xFF849EC4L
        const val financeSafe: Long = 0xFF74B490L
        const val financeWarn: Long = 0xFFC4D0E0L
        const val financeOver: Long = 0xFFC2A6BCL
        const val financeOverHatch: Long = 0x40C2A6BCL
        const val financeBanked: Long = 0xFF849EC4L
        const val glassDockBase: Long = 0xF218191CL
        const val glassActiveLens: Long = 0xFF232429L
    }

    object LightColors {
        const val bgOuter: Long = 0xFFF1F0F5L
        const val bgCanvas: Long = 0xFFF9F9FFL
        const val bgSurfaceLow: Long = 0xFFF4F4FAL
        const val bgSurface1: Long = 0xFFFFFFFFL
        const val bgSurface2: Long = 0xFFF1F0F5L
        const val bgSurface3: Long = 0xFFE6E4ECL
        const val borderHairline: Long = 0xFFE6E4ECL
        const val borderOutline: Long = 0xFFD5D3DAL
        const val borderOutlineVariant: Long = 0xFFD5D3DAL
        const val borderGlassRim: Long = 0xFFD5D3DAL
        const val textPrimary: Long = 0xFF1B1B1FL
        const val textHero: Long = 0xFF000000L
        const val textSecondary: Long = 0xFF444348L
        const val textMuted: Long = 0xFF5F5E62L
        const val primaryAction: Long = 0xFF1B1B1FL
        const val onPrimaryAction: Long = 0xFFFFFFFFL
        const val accentPrimary: Long = 0xFF566370L
        const val priorityAccent: Long = 0xFF566370L
        const val priorityContainer: Long = 0xFFEAEEF2L
        const val sagePositive: Long = 0xFF1F6B4CL
        const val sageContainer: Long = 0xFFE3F2ECL
        const val alertAccent: Long = 0xFF6C2847L
        const val alertContainer: Long = 0xFFF6E9EFL
        const val slateFocus: Long = 0xFF1F4D8FL
        const val slateContainer: Long = 0xFFE5EEFAL
        const val priorityPin: Long = 0xFF566370L
        const val priorityUrgent: Long = 0xFF6C2847L
        const val priorityUrgentContainer: Long = 0xFFF6E9EFL
        const val timerActive: Long = 0xFF1F4D8FL
        const val financeSafe: Long = 0xFF1F6B4CL
        const val financeWarn: Long = 0xFF566370L
        const val financeOver: Long = 0xFF6C2847L
        const val financeOverHatch: Long = 0x336C2847L
        const val financeBanked: Long = 0xFF1F4D8FL
        const val glassDockBase: Long = 0xF2FFFFFFL
        const val glassActiveLens: Long = 0xFFF1F0F5L
    }

    object RadiusDp {
        const val card: Float = 20.0f
        const val sheetOuter: Float = 36.0f
        const val sheetTop: Float = 28.0f
        const val nestedStrip: Float = 24.0f
        const val popover: Float = 16.0f
        const val subRow: Float = 14.0f
        const val subCard: Float = 12.0f
        const val segment: Float = 8.0f
        const val checkbox: Float = 6.0f
        const val dockOuter: Float = 28.0f
        const val dockInnerTab: Float = 20.0f
        const val pill: Float = 9999.0f
    }

    object SpacingDp {
        const val pageHorizontal: Float = 16.0f
        const val cardPadding: Float = 16.0f
        const val cardPaddingLarge: Float = 20.0f
        const val sectionGap: Float = 16.0f
        const val dockInternalPadding: Float = 4.0f
        const val dockNavHeight: Float = 56.0f
        const val composerNavHeight: Float = 48.0f
        const val dockTrayHeight: Float = 44.0f
        const val timelineGutter: Float = 48.0f
        const val minTouchTarget: Float = 48.0f
    }

    object TypographySp {
        const val timerHero: Float = 44.0f
        const val displayLg: Float = 32.0f
        const val headlineLg: Float = 24.0f
        const val headlineMd: Float = 20.0f
        const val headlineSm: Float = 18.0f
        const val titleLg: Float = 16.0f
        const val titleMd: Float = 15.0f
        const val bodyLg: Float = 16.0f
        const val bodyMd: Float = 14.0f
        const val bodySm: Float = 13.0f
        const val labelLg: Float = 13.0f
        const val labelMd: Float = 12.0f
        const val labelSm: Float = 11.0f
        const val monoSm: Float = 12.0f
    }

    object Glass {
        const val darkBlurRadiusDp: Float = 22.0f
        const val lightBlurRadiusDp: Float = 20.0f
        const val dockGlassBlurRadiusDp: Float = 18.0f
        const val sheetBlurRadiusDp: Float = 32.0f
        const val modalBackdropBlurRadiusDp: Float = 10.0f
        const val hairlineWidthDp: Float = 1.0f
        const val darkRegularAlpha: Float = 0.68f
        const val darkTintedAlpha: Float = 0.82f
        const val lightRegularAlpha: Float = 0.82f
        const val lightAdaptiveDarkAlpha: Float = 0.86f
        const val lightTintedAlpha: Float = 0.9f
        const val solidAlpha: Float = 0.98f
        const val rimBevelWidthDp: Float = 14.0f
        const val refractionIndex: Float = 1.5f
        const val dispersionMaxStrength: Float = 0.35f
        const val fresnelBaseReflectance: Float = 0.04f
        const val sminBlendRadiusDp: Float = 16.0f
    }

    object Shape {
        const val cornerSmoothing: Float = 0.6f
        const val concentricFallbackMinDp: Float = 12.0f
        const val dockOuterArchDp: Float = 28.0f
        const val dockInnerInsetDp: Float = 8.0f
        const val dockNavHeightDp: Float = 56.0f
        const val dockInternalPaddingDp: Float = 4.0f
        const val composerNavHeightDp: Float = 48.0f
    }

    object Spring {
        val spatialExpressiveFast: SpringTokenSpec = SpringTokenSpec(dampingRatio = 0.6f, stiffness = 800.0f)
        val spatialExpressiveDefault: SpringTokenSpec = SpringTokenSpec(dampingRatio = 0.8f, stiffness = 380.0f)
        val spatialExpressiveSlow: SpringTokenSpec = SpringTokenSpec(dampingRatio = 0.8f, stiffness = 200.0f)
        val spatialStandardFast: SpringTokenSpec = SpringTokenSpec(dampingRatio = 0.9f, stiffness = 1400.0f)
        val spatialStandardDefault: SpringTokenSpec = SpringTokenSpec(dampingRatio = 0.9f, stiffness = 700.0f)
        val spatialStandardSlow: SpringTokenSpec = SpringTokenSpec(dampingRatio = 0.9f, stiffness = 300.0f)
        val effectsFast: SpringTokenSpec = SpringTokenSpec(dampingRatio = 1.0f, stiffness = 3800.0f)
        val effectsDefault: SpringTokenSpec = SpringTokenSpec(dampingRatio = 1.0f, stiffness = 1600.0f)
        val effectsSlow: SpringTokenSpec = SpringTokenSpec(dampingRatio = 1.0f, stiffness = 800.0f)
        const val overdragMaxDp: Float = 48.0f
        const val overdragResistance: Float = 0.55f
        const val iosNormalDecayRate: Double = 0.998
        const val iosFastDecayRate: Double = 0.99
        const val iosNormalFrictionMultiplier: Float = 0.4767f
        const val iosFastFrictionMultiplier: Float = 2.3929f
    }

    object Haptic {
        const val minScrubCooldownMs: Long = 30L
        val pressGlass: HapticTokenSpec = HapticTokenSpec(intensity = 0.35f, sharpness = 0.45f)
        val detentTick: HapticTokenSpec = HapticTokenSpec(intensity = 0.65f, sharpness = 0.7f)
        val scrubMicro: HapticTokenSpec = HapticTokenSpec(intensity = 0.25f, sharpness = 0.75f)
        val thresholdArm: HapticTokenSpec = HapticTokenSpec(intensity = 0.7f, sharpness = 0.8f)
        val confirmCalm: HapticTokenSpec = HapticTokenSpec(intensity = 0.9f, sharpness = 0.85f)
        val timerZero: HapticTokenSpec = HapticTokenSpec(intensity = 1.0f, sharpness = 0.45f)
        val boundarySoft: HapticTokenSpec = HapticTokenSpec(intensity = 0.35f, sharpness = 0.15f)
        val rejectError: HapticTokenSpec = HapticTokenSpec(intensity = 0.85f, sharpness = 0.2f)
    }
}
