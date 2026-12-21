package com.hyder.tudu.tactile.compose.glass

import androidx.compose.ui.graphics.RenderEffect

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
