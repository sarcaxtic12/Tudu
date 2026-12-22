package com.hyder.tudu.tactile.compose.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.math.abs
import kotlin.math.ceil

private class GlassNodeBoundsHolder {
    /**
     * Draw-phase observed position in root coordinates.
     * Written in `onGloballyPositioned` and read ONLY inside `drawWithContent`.
     */
    var positionInRoot: Offset by mutableStateOf(Offset.Zero)
}

internal fun canRenderLiveGlassSlice(
    enabled: Boolean,
    tier: GlassRenderTier,
    hasBackdrop: Boolean,
    nodeWidthPx: Float,
    nodeHeightPx: Float,
    backdropWidthPx: Int,
    backdropHeightPx: Int,
): Boolean =
    enabled &&
        tier != GlassRenderTier.STATIC_MATTE &&
        hasBackdrop &&
        nodeWidthPx > 1f &&
        nodeHeightPx > 1f &&
        backdropWidthPx > 0 &&
        backdropHeightPx > 0

internal fun computeGlassOverscanMarginPx(blurRadiusPx: Float): Float =
    if (blurRadiusPx > 0.5f) ceil(blurRadiusPx * 1.5f) else 0f

internal fun computeGlassBackdropRelativeOrigin(
    nodeOriginInRoot: Offset,
    backdropOriginInRoot: Offset,
): Offset = nodeOriginInRoot - backdropOriginInRoot

private class CachedGlassGeometryHolder {
    private var lastShape: Shape? = null
    private var lastSize: Size = Size.Unspecified
    private var lastLayoutDirection: LayoutDirection? = null
    private var lastDensity: Float = -1f
    private var cachedOutline: Outline? = null
    private var cachedClipPath: Path? = null

    private var lastBrushSize: Size = Size.Unspecified
    private var lastBorderColor: Color = Color.Unspecified
    private var lastIsDark: Boolean = false
    private var cachedRimBrush: Brush? = null

    fun getOutlineAndPath(
        shape: Shape,
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Pair<Outline, Path> {
        val existingOutline = cachedOutline
        val existingPath = cachedClipPath
        if (existingOutline != null &&
            existingPath != null &&
            lastShape == shape &&
            lastSize == size &&
            lastLayoutDirection == layoutDirection &&
            lastDensity == density.density
        ) {
            return existingOutline to existingPath
        }
        val outline = shape.createOutline(size, layoutDirection, density)
        val path = when (outline) {
            is Outline.Generic -> outline.path
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        }
        lastShape = shape
        lastSize = size
        lastLayoutDirection = layoutDirection
        lastDensity = density.density
        cachedOutline = outline
        cachedClipPath = path
        return outline to path
    }

    fun getRimBrush(
        size: Size,
        borderColor: Color,
        isDarkTheme: Boolean,
    ): Brush {
        val existing = cachedRimBrush
        if (existing != null &&
            lastBrushSize == size &&
            lastBorderColor == borderColor &&
            lastIsDark == isDarkTheme
        ) {
            return existing
        }
        val rimHighlight = if (isDarkTheme) {
            Color.White.copy(alpha = (borderColor.alpha * 0.34f).coerceIn(0.08f, 0.36f))
        } else {
            Color.White.copy(alpha = (borderColor.alpha * 0.78f).coerceIn(0.25f, 0.85f))
        }
        val rimMid = borderColor.copy(alpha = (borderColor.alpha * 0.72f).coerceIn(0.18f, 0.85f))
        val rimBounce = if (isDarkTheme) {
            borderColor.copy(alpha = (borderColor.alpha * 0.92f).coerceIn(0.22f, 0.92f))
        } else {
            borderColor.copy(alpha = (borderColor.alpha * 0.88f).coerceIn(0.22f, 0.90f))
        }
        val brush = Brush.linearGradient(
            colors = listOf(rimHighlight, rimMid, rimBounce),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        lastBrushSize = size
        lastBorderColor = borderColor
        lastIsDark = isDarkTheme
        cachedRimBrush = brush
        return brush
    }
}

private class CachedGlassRenderEffectHolder(
    private val platformHolder: PlatformLiquidGlassEffectHolder = createPlatformLiquidGlassEffectHolder(),
) {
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
        val dispersionBoundaryMatch = (dispersionStrength <= 0.001f) == (lastDispersion <= 0.001f)
        val matches = lastTier == tier &&
            dispersionBoundaryMatch &&
            abs(lastBlurPx - blurRadiusPx) < 0.25f &&
            abs(lastWidthPx - widthPx) < 2f &&
            abs(lastHeightPx - heightPx) < 2f &&
            abs(lastMarginPx - marginPx) < 1f &&
            abs(lastCornerRadiusPx - cornerRadiusPx) < 0.25f &&
            abs(lastBevelWidthPx - bevelWidthPx) < 0.25f &&
            lastRimProfile == rimProfile &&
            abs(lastDispersion - dispersionStrength) < 0.04f &&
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

        val created = platformHolder.getOrCreate(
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

/**
 * Renders a real optical Liquid Glass surface by sampling a cropped overscan slice from
 * [backdropState] (or [LocalLiquidGlassBackdropState]), chaining platform blur + AGSL lens
 * refraction, applying an APCA-calibrated tint scrim, and stroking a crisp hairline rim.
 *
 * Keep this modifier permanently attached and toggle [enabled] instead of removing it during
 * exit animations so the remembered [androidx.compose.ui.graphics.layer.GraphicsLayer] is never
 * disposed mid-transition. When [enabled] is `false`, this draws content directly with zero
 * background, border, or blur overhead.
 *
 * Falls back cleanly to crisp matte fill + border when `tier == STATIC_MATTE`, no backdrop
 * state is available, or a layer teardown frame is encountered.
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
    enabled: Boolean = true,
): Modifier = composed {
    val tier = LocalGlassRenderTier.current
    val clarity = LocalGlassClarity.current
    val resolvedBackdrop = backdropState ?: LocalLiquidGlassBackdropState.current
    val boundsHolder = remember { GlassNodeBoundsHolder() }
    val sliceLayer = rememberGraphicsLayer()
    val effectCache = remember { CachedGlassRenderEffectHolder() }
    val geometryCache = remember { CachedGlassGeometryHolder() }

    this
        .onGloballyPositioned { coordinates ->
            if (coordinates.isAttached) {
                val origin = coordinates.positionInRoot()
                Snapshot.withoutReadObservation {
                    if (boundsHolder.positionInRoot != origin) {
                        boundsHolder.positionInRoot = origin
                    }
                }
            }
        }
        .drawWithContent {
            if (!enabled) {
                drawContent()
                return@drawWithContent
            }

            val (outline, clip) = geometryCache.getOutlineAndPath(
                shape = shape,
                size = size,
                layoutDirection = layoutDirection,
                density = this,
            )
            val blurPx = resolveAdaptiveGlassBlurRadiusPx(
                requestedBlurDp = blurRadius.value,
                density = density,
                tier = tier,
            )
            val backdropSize = resolvedBackdrop?.layer?.size ?: IntSize.Zero
            val canSampleSlice = canRenderLiveGlassSlice(
                enabled = enabled,
                tier = tier,
                hasBackdrop = resolvedBackdrop != null,
                nodeWidthPx = size.width,
                nodeHeightPx = size.height,
                backdropWidthPx = backdropSize.width,
                backdropHeightPx = backdropSize.height,
            )
            val liveBlurActive = canSampleSlice && blurRadius > 0.dp && blurPx > 0.5f

            val scrimAlpha = resolveGlassScrimAlpha(
                isDarkTheme = isDarkTheme,
                clarity = clarity,
                tier = if (liveBlurActive) tier else GlassRenderTier.STATIC_MATTE,
            )
            val effectiveTint = if (tintColor.alpha > 0f) {
                tintColor.copy(alpha = scrimAlpha)
            } else {
                Color.Transparent
            }

            var renderedLiveSlice = false
            if (liveBlurActive && resolvedBackdrop != null) {
                // Draw-phase reads only: subscribe this glass node's draw scope to backdrop
                // updates and animated layout movement without causing recomposition.
                val backdropVersion = resolvedBackdrop.drawVersion
                val nodeOrigin = boundsHolder.positionInRoot
                val backdropOrigin = resolvedBackdrop.backdropOriginInRoot
                if (backdropVersion >= 0L) {
                    val relativeOrigin = computeGlassBackdropRelativeOrigin(
                        nodeOriginInRoot = nodeOrigin,
                        backdropOriginInRoot = backdropOrigin,
                    )
                    val marginPx = computeGlassOverscanMarginPx(blurPx)
                    val sliceWidth = ceil(size.width + 2f * marginPx).toInt().coerceAtLeast(1)
                    val sliceHeight = ceil(size.height + 2f * marginPx).toInt().coerceAtLeast(1)

                    val motion = activeMotionProgress().coerceIn(0f, 1f)
                    val dispersion = if (tier == GlassRenderTier.HIGH) {
                        motion * TactileTokens.Glass.dispersionMaxStrength
                    } else {
                        0f
                    }
                    val bevelWidthPx = TactileTokens.Glass.rimBevelWidthDp.dp.toPx()
                    val cornerRadiusPx = cornerRadius.toPx().coerceAtLeast(0f)

                    renderedLiveSlice = runCatching {
                        sliceLayer.clip = true
                        sliceLayer.record(size = IntSize(sliceWidth, sliceHeight)) {
                            // Fill full slice with opaque base so backdrop gaps or scroll ends
                            // never bleed transparent pixels into the bottom of blurred popups.
                            if (tintColor.alpha > 0f) {
                                drawRect(color = tintColor.copy(alpha = 1f))
                            }
                            translate(
                                left = -(relativeOrigin.x - marginPx),
                                top = -(relativeOrigin.y - marginPx),
                            ) {
                                drawLayer(resolvedBackdrop.layer)
                            }
                        }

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

                        clipPath(clip) {
                            translate(left = -marginPx, top = -marginPx) {
                                drawLayer(sliceLayer)
                            }
                            if (effectiveTint.alpha > 0f) {
                                drawOutline(outline = outline, color = effectiveTint)
                            }
                        }
                    }.isSuccess
                }
            }

            if (!renderedLiveSlice && effectiveTint.alpha > 0f) {
                val fallbackAlpha = resolveGlassScrimAlpha(
                    isDarkTheme = isDarkTheme,
                    clarity = clarity,
                    tier = GlassRenderTier.STATIC_MATTE,
                )
                clipPath(clip) {
                    drawOutline(outline = outline, color = tintColor.copy(alpha = fallbackAlpha))
                }
            }

            // Clip all child content strictly to the container's continuous squircle / pill contour
            // BEFORE stroking the optical rim so scrolling/nested content glides cleanly underneath.
            clipPath(clip) {
                this@drawWithContent.drawContent()
            }

            if (borderWidth > 0.dp && borderColor.alpha > 0f) {
                // Inner-clipped double-width stroke yields a razor-sharp anti-aliased hairline rim
                // that hugs continuous squircles and pill curves cleanly with zero outer halo bleed.
                val rimStrokePx = (borderWidth.toPx() * 2f).coerceAtLeast(1.5f)
                val rimBrush = geometryCache.getRimBrush(
                    size = size,
                    borderColor = borderColor,
                    isDarkTheme = isDarkTheme,
                )
                clipPath(clip) {
                    drawOutline(
                        outline = outline,
                        brush = rimBrush,
                        style = Stroke(width = rimStrokePx),
                    )
                }
            }
        }
}
