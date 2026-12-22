package com.hyder.tudu.tactile.compose.glass

import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode

actual fun createPlatformLiquidGlassEffectHolder(): PlatformLiquidGlassEffectHolder =
    object : PlatformLiquidGlassEffectHolder {
        override fun getOrCreate(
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
        ): RenderEffect? = createPlatformLiquidGlassRenderEffect(
            tier = tier,
            blurRadiusPx = blurRadiusPx,
            widthPx = widthPx,
            heightPx = heightPx,
            marginPx = marginPx,
            cornerRadiusPx = cornerRadiusPx,
            bevelWidthPx = bevelWidthPx,
            rimProfile = rimProfile,
            dispersionStrength = dispersionStrength,
            isDarkTheme = isDarkTheme,
        )
    }

actual fun createPlatformBlurRenderEffect(
    blurRadiusPx: Float,
    edgeTreatmentClamp: Boolean,
): RenderEffect? {
    val safeBlur = if (blurRadiusPx.isFinite()) blurRadiusPx.coerceAtLeast(0f) else 0f
    val tileMode = if (edgeTreatmentClamp) TileMode.Clamp else TileMode.Decal
    return if (safeBlur > 0.5f) {
        BlurEffect(safeBlur, safeBlur, tileMode)
    } else {
        null
    }
}

actual fun createPlatformLiquidGlassRenderEffect(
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
): RenderEffect? = when (tier) {
    GlassRenderTier.HIGH,
    GlassRenderTier.BALANCED,
    GlassRenderTier.FROSTED_BLUR,
    -> createPlatformBlurRenderEffect(blurRadiusPx)

    GlassRenderTier.STATIC_MATTE -> null
}
