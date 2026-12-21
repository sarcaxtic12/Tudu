package com.hyder.tudu.tactile.compose.glass

import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.math.abs
import kotlin.math.ceil

private class GlassNodeBoundsHolder {
    var positionInRoot: Offset = Offset.Zero
}

private class CachedGlassRenderEffectHolder {
    private var lastTier: GlassRenderTier? = null
    private var lastBlurPx: Float = -1f
    private var lastWidthPx: Float = -1f
    private var lastHeightPx: Float = -1f
    private var lastMarginPx: Float = -1f
    private var lastCornerRadiusPx: Float = -1f
    private var lastBevelWidthPx: Float = -1f
    private var lastRimProfile: LiquidGlassRimProfile? = null
    private var lastDispersion: Float = -1f
    private var lastIsDark: Boolean = false
    private var cachedEffect: RenderEffect? = null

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
    ): RenderEffect? {
        val matches = lastTier == tier &&
            abs(lastBlurPx - blurRadiusPx) < 0.01f &&
            abs(lastWidthPx - widthPx) < 0.5f &&
            abs(lastHeightPx - heightPx) < 0.5f &&
            abs(lastMarginPx - marginPx) < 0.5f &&
            abs(lastCornerRadiusPx - cornerRadiusPx) < 0.01f &&
            abs(lastBevelWidthPx - bevelWidthPx) < 0.01f &&
            lastRimProfile == rimProfile &&
            abs(lastDispersion - dispersionStrength) < 0.001f &&
            lastIsDark == isDarkTheme

        if (matches) {
            return cachedEffect
        }

        lastTier = tier
        lastBlurPx = blurRadiusPx
        lastWidthPx = widthPx
        lastHeightPx = heightPx
        lastMarginPx = marginPx
        lastCornerRadiusPx = cornerRadiusPx
        lastBevelWidthPx = bevelWidthPx
        lastRimProfile = rimProfile
        lastDispersion = dispersionStrength
        lastIsDark = isDarkTheme

        val created = createPlatformLiquidGlassRenderEffect(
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
        cachedEffect = created
        return created
    }
}

private fun Outline.toClipPath(): Path = when (this) {
    is Outline.Generic -> path
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Rectangle -> Path().apply { addRect(rect) }
}

/**
 * Renders a real optical Liquid Glass surface by sampling a cropped overscan slice from
 * [backdropState] (or [LocalLiquidGlassBackdropState]), chaining platform blur + AGSL lens
 * refraction, applying an APCA-calibrated tint scrim, and stroking a crisp hairline rim.
 *
 * Falls back cleanly to crisp matte fill + border when `tier == STATIC_MATTE` or no backdrop
 * state is available.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    tintColor: Color,
    borderColor: Color,
    blurRadius: Dp,
    rimProfile: LiquidGlassRimProfile = LiquidGlassRimProfile.SMOOTH,
    cornerRadius: Dp = 20.dp,
    isDarkTheme: Boolean = true,
    borderWidth: Dp = 1.dp,
    activeMotionProgress: () -> Float = { 0f },
    backdropState: LiquidGlassBackdropState? = null,
): Modifier = composed {
    val tier = LocalGlassRenderTier.current
    val clarity = LocalGlassClarity.current
    val resolvedBackdrop = backdropState ?: LocalLiquidGlassBackdropState.current
    val boundsHolder = remember { GlassNodeBoundsHolder() }
    val sliceLayer = rememberGraphicsLayer()
    val effectCache = remember { CachedGlassRenderEffectHolder() }

    this
        .onGloballyPositioned { coordinates ->
            boundsHolder.positionInRoot = coordinates.positionInRoot()
        }
        .drawWithContent {
            val outline = shape.createOutline(size, layoutDirection, this)
            val scrimAlpha = resolveGlassScrimAlpha(
                isDarkTheme = isDarkTheme,
                clarity = clarity,
                tier = tier,
            )
            val effectiveTint = if (tintColor.alpha > 0f) {
                tintColor.copy(alpha = scrimAlpha)
            } else {
                Color.Transparent
            }

            if (
                tier != GlassRenderTier.STATIC_MATTE &&
                resolvedBackdrop != null &&
                size.width > 0f &&
                size.height > 0f
            ) {
                // Draw-phase read only: subscribes this glass node's draw scope to backdrop updates.
                val _backdropVersion = resolvedBackdrop.drawVersion
                if (_backdropVersion >= 0L) {
                    val blurPx = blurRadius.toPx().coerceAtLeast(0f)
                    val marginPx = if (blurPx > 0.5f) ceil(blurPx * 1.5f) else 0f
                    val sliceWidth = ceil(size.width + 2f * marginPx).toInt().coerceAtLeast(1)
                    val sliceHeight = ceil(size.height + 2f * marginPx).toInt().coerceAtLeast(1)
                    val nodeOrigin = boundsHolder.positionInRoot

                    sliceLayer.record(size = IntSize(sliceWidth, sliceHeight)) {
                        translate(
                            left = -(nodeOrigin.x - marginPx),
                            top = -(nodeOrigin.y - marginPx),
                        ) {
                            drawLayer(resolvedBackdrop.layer)
                        }
                    }

                    val motion = activeMotionProgress().coerceIn(0f, 1f)
                    val dispersion = if (tier == GlassRenderTier.HIGH) {
                        motion * TactileTokens.Glass.dispersionMaxStrength
                    } else {
                        0f
                    }
                    val bevelWidthPx = TactileTokens.Glass.rimBevelWidthDp.dp.toPx()
                    val cornerRadiusPx = cornerRadius.toPx().coerceAtLeast(0f)

                    sliceLayer.renderEffect = effectCache.getOrCreate(
                        tier = tier,
                        blurRadiusPx = blurPx,
                        widthPx = size.width,
                        heightPx = size.height,
                        marginPx = marginPx,
                        cornerRadiusPx = cornerRadiusPx,
                        bevelWidthPx = bevelWidthPx,
                        rimProfile = rimProfile,
                        dispersionStrength = dispersion,
                        isDarkTheme = isDarkTheme,
                    )

                    val clip = outline.toClipPath()
                    clipPath(clip) {
                        translate(left = -marginPx, top = -marginPx) {
                            drawLayer(sliceLayer)
                        }
                        if (effectiveTint.alpha > 0f) {
                            drawOutline(outline = outline, color = effectiveTint)
                        }
                    }
                }
            } else {
                if (effectiveTint.alpha > 0f) {
                    drawOutline(outline = outline, color = effectiveTint)
                }
            }

            if (borderWidth > 0.dp && borderColor.alpha > 0f) {
                drawOutline(
                    outline = outline,
                    color = borderColor,
                    style = Stroke(width = borderWidth.toPx()),
                )
            }

            drawContent()
        }
}
