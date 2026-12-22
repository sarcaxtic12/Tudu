package com.hyder.tudu.tactile.compose.glass

import androidx.compose.runtime.staticCompositionLocalOf
import com.hyder.tudu.tactile.tokens.TactileTokens

enum class GlassClarity {
    REGULAR,
    TINTED,
    SOLID,
}

val LocalGlassClarity = staticCompositionLocalOf { GlassClarity.REGULAR }

enum class GlassRenderTier {
    HIGH,
    BALANCED,
    FROSTED_BLUR,
    STATIC_MATTE,
}

val LocalGlassRenderTier = staticCompositionLocalOf { GlassRenderTier.HIGH }

enum class LiquidGlassRimProfile {
    TORIC,
    SMOOTH,
    DROPLET,
}

private const val API_LEVEL_BLUR = 31
private const val API_LEVEL_AGSL = 33
private const val THERMAL_HEADROOM_BALANCED_THRESHOLD = 0.85f
private const val THERMAL_HEADROOM_SEVERE_THRESHOLD = 1.0f

/**
 * Deterministic 4-tier optical render matrix balancing fidelity, thermal headroom,
 * power saving, and accessibility guarantees.
 */
fun resolveEffectiveGlassTier(
    apiLevel: Int,
    supportsBlur: Boolean,
    thermalHeadroom: Float,
    isSevereThermal: Boolean,
    isModerateThermal: Boolean,
    isPowerSaveMode: Boolean,
    isHighContrastText: Boolean,
    reducedTransparency: Boolean,
    clarity: GlassClarity,
): GlassRenderTier {
    if (
        clarity == GlassClarity.SOLID ||
        reducedTransparency ||
        isHighContrastText ||
        isPowerSaveMode ||
        isSevereThermal ||
        !supportsBlur ||
        apiLevel < API_LEVEL_BLUR
    ) {
        return GlassRenderTier.STATIC_MATTE
    }

    if (thermalHeadroom.isFinite() && thermalHeadroom >= THERMAL_HEADROOM_SEVERE_THRESHOLD) {
        return GlassRenderTier.STATIC_MATTE
    }

    if (apiLevel >= API_LEVEL_AGSL) {
        val approachingThermalLimit =
            isModerateThermal ||
                (thermalHeadroom.isFinite() && thermalHeadroom >= THERMAL_HEADROOM_BALANCED_THRESHOLD)
        return if (approachingThermalLimit) {
            GlassRenderTier.BALANCED
        } else {
            GlassRenderTier.HIGH
        }
    }

    return GlassRenderTier.FROSTED_BLUR
}

/**
 * Resolves APCA-calibrated translucent tint scrim alpha (`|Lc| >= 75`) from [TactileTokens.Glass].
 */
fun resolveGlassScrimAlpha(
    isDarkTheme: Boolean,
    clarity: GlassClarity,
    tier: GlassRenderTier,
    hasDarkBackdropBleed: Boolean = false,
): Float {
    if (clarity == GlassClarity.SOLID || tier == GlassRenderTier.STATIC_MATTE) {
        return TactileTokens.Glass.solidAlpha
    }

    return if (isDarkTheme) {
        when (clarity) {
            GlassClarity.TINTED -> TactileTokens.Glass.darkTintedAlpha
            GlassClarity.REGULAR -> TactileTokens.Glass.darkRegularAlpha
            GlassClarity.SOLID -> TactileTokens.Glass.solidAlpha
        }
    } else {
        when (clarity) {
            GlassClarity.TINTED -> TactileTokens.Glass.lightTintedAlpha
            GlassClarity.REGULAR -> {
                if (hasDarkBackdropBleed) {
                    TactileTokens.Glass.lightAdaptiveDarkAlpha
                } else {
                    TactileTokens.Glass.lightRegularAlpha
                }
            }
            GlassClarity.SOLID -> TactileTokens.Glass.solidAlpha
        }
    }
}

private const val BALANCED_BLUR_SCALE: Float = 0.78f
private const val BALANCED_MAX_BLUR_DP: Float = 24f
private const val FROSTED_BLUR_SCALE: Float = 0.85f
private const val FROSTED_MAX_BLUR_DP: Float = 28f

/**
 * Resolves physical pixel blur radius dynamically from logical [requestedBlurDp], display
 * [density], and the active [GlassRenderTier] without a hardcoded physical-pixel cap.
 *
 * Preserves full design-token blur appearance identically across every bar-phone display
 * density (from 1.0x mdpi through 4.5x+ QHD+ xxxhdpi), while scaling down proportionally
 * in dp-space when thermal throttling or legacy API fallback drops the render tier.
 */
fun resolveAdaptiveGlassBlurRadiusPx(
    requestedBlurDp: Float,
    density: Float,
    tier: GlassRenderTier,
): Float {
    if (tier == GlassRenderTier.STATIC_MATTE || !requestedBlurDp.isFinite() || requestedBlurDp <= 0f) {
        return 0f
    }
    if (!density.isFinite() || density <= 0f) {
        return 0f
    }
    val safeDensity = density.coerceIn(0.75f, 6f)
    val effectiveDp = when (tier) {
        GlassRenderTier.HIGH -> requestedBlurDp.coerceAtMost(TactileTokens.Glass.sheetBlurRadiusDp)
        GlassRenderTier.BALANCED -> (requestedBlurDp * BALANCED_BLUR_SCALE).coerceAtMost(BALANCED_MAX_BLUR_DP)
        GlassRenderTier.FROSTED_BLUR -> (requestedBlurDp * FROSTED_BLUR_SCALE).coerceAtMost(FROSTED_MAX_BLUR_DP)
        GlassRenderTier.STATIC_MATTE -> 0f
    }
    val px = effectiveDp * safeDensity
    return if (px > 0.5f) px else 0f
}
