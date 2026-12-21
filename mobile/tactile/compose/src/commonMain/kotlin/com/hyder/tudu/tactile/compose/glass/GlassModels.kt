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
