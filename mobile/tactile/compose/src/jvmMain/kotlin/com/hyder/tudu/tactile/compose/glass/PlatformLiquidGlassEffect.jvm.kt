package com.hyder.tudu.tactile.compose.glass

import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode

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
    -> if (blurRadiusPx > 0.5f) {
        BlurEffect(blurRadiusPx, blurRadiusPx, TileMode.Clamp)
    } else {
        null
    }

    GlassRenderTier.STATIC_MATTE -> null
}
