package com.hyder.tudu.tactile.compose.glass

import androidx.compose.ui.graphics.RenderEffect

/**
 * Stateful per-node holder that reuses compiled platform shader programs (e.g. Android API 33+
 * `RuntimeShader`) and cached blur stages across frames so morphing or animating glass surfaces
 * never recompile AGSL shaders on every frame.
 */
interface PlatformLiquidGlassEffectHolder {
    fun getOrCreate(
        tier: GlassRenderTier,
        blurRadiusPx: Float,
        widthPx: Float,
        heightPx: Float,
        marginPx: Float,
        cornerRadiusPx: Float,
        bevelWidthPx: Float,
        rimProfile: LiquidGlassRimProfile,
        dispersionStrength: Float,
        isDarkTheme: Boolean,
    ): RenderEffect?
}

expect fun createPlatformLiquidGlassEffectHolder(): PlatformLiquidGlassEffectHolder

expect fun createPlatformBlurRenderEffect(
    blurRadiusPx: Float,
    edgeTreatmentClamp: Boolean = true,
): RenderEffect?

expect fun createPlatformLiquidGlassRenderEffect(
    tier: GlassRenderTier,
    blurRadiusPx: Float,
    widthPx: Float,
    heightPx: Float,
    marginPx: Float,
    cornerRadiusPx: Float,
    bevelWidthPx: Float,
    rimProfile: LiquidGlassRimProfile,
    dispersionStrength: Float,
    isDarkTheme: Boolean,
): RenderEffect?
