package com.hyder.tudu.tactile.compose.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalGraphicsContext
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
     * Written in `onGloballyPositioned` and read ONLY inside `draw`.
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

private class CachedGlassRenderEffectHolder {
    private val platformHolder: PlatformLiquidGlassEffectHolder = createPlatformLiquidGlassEffectHolder()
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
    private var hasComputed: Boolean = false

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
        if (hasComputed &&
            lastTier == tier &&
            abs(lastBlurPx - blurRadiusPx) < 0.25f &&
            abs(lastWidthPx - widthPx) < 0.5f &&
            abs(lastHeightPx - heightPx) < 0.5f &&
            abs(lastMarginPx - marginPx) < 0.5f &&
            abs(lastCornerRadiusPx - cornerRadiusPx) < 0.25f &&
            abs(lastBevelWidthPx - bevelWidthPx) < 0.25f &&
            lastRimProfile == rimProfile &&
            abs(lastDispersion - dispersionStrength) < 0.005f &&
            lastIsDark == isDarkTheme
        ) {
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
        hasComputed = true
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
 * Zero-`Modifier.composed` `Modifier.Node` optical Liquid Glass surface.
 * Samples a cropped overscan slice from [backdropState] (or [LocalLiquidGlassBackdropState]),
 * chains platform blur + AGSL lens refraction, applies an APCA-calibrated tint scrim, clips
 * child content to the G2 contour, and strokes a crisp hairline rim on top.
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
): Modifier = this.then(
    LiquidGlassElement(
        shape = shape,
        tintColor = tintColor,
        borderColor = borderColor,
        blurRadius = blurRadius,
        rimProfile = rimProfile,
        cornerRadius = cornerRadius,
        isDarkTheme = isDarkTheme,
        borderWidth = borderWidth,
        activeMotionProgress = activeMotionProgress,
        backdropState = backdropState,
        enabled = enabled,
    ),
)

private class LiquidGlassElement(
    private val shape: Shape,
    private val tintColor: Color,
    private val borderColor: Color,
    private val blurRadius: Dp,
    private val rimProfile: LiquidGlassRimProfile,
    private val cornerRadius: Dp,
    private val isDarkTheme: Boolean,
    private val borderWidth: Dp,
    private val activeMotionProgress: () -> Float,
    private val backdropState: LiquidGlassBackdropState?,
    private val enabled: Boolean,
) : ModifierNodeElement<LiquidGlassNode>() {
    override fun create(): LiquidGlassNode = LiquidGlassNode(
        shape = shape,
        tintColor = tintColor,
        borderColor = borderColor,
        blurRadius = blurRadius,
        rimProfile = rimProfile,
        cornerRadius = cornerRadius,
        isDarkTheme = isDarkTheme,
        borderWidth = borderWidth,
        activeMotionProgress = activeMotionProgress,
        backdropState = backdropState,
        enabled = enabled,
    )

    override fun update(node: LiquidGlassNode) {
        val visualChanged = node.shape != shape ||
            node.tintColor != tintColor ||
            node.borderColor != borderColor ||
            node.blurRadius != blurRadius ||
            node.rimProfile != rimProfile ||
            node.cornerRadius != cornerRadius ||
            node.isDarkTheme != isDarkTheme ||
            node.borderWidth != borderWidth ||
            node.backdropState !== backdropState ||
            node.enabled != enabled
        node.shape = shape
        node.tintColor = tintColor
        node.borderColor = borderColor
        node.blurRadius = blurRadius
        node.rimProfile = rimProfile
        node.cornerRadius = cornerRadius
        node.isDarkTheme = isDarkTheme
        node.borderWidth = borderWidth
        node.activeMotionProgress = activeMotionProgress
        node.backdropState = backdropState
        node.enabled = enabled
        if (visualChanged) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlass"
        properties["blurRadius"] = blurRadius
        properties["rimProfile"] = rimProfile
        properties["cornerRadius"] = cornerRadius
        properties["enabled"] = enabled
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiquidGlassElement) return false
        return shape == other.shape &&
            tintColor == other.tintColor &&
            borderColor == other.borderColor &&
            blurRadius == other.blurRadius &&
            rimProfile == other.rimProfile &&
            cornerRadius == other.cornerRadius &&
            isDarkTheme == other.isDarkTheme &&
            borderWidth == other.borderWidth &&
            backdropState === other.backdropState &&
            enabled == other.enabled
    }

    override fun hashCode(): Int {
        var result = shape.hashCode()
        result = 31 * result + tintColor.hashCode()
        result = 31 * result + borderColor.hashCode()
        result = 31 * result + blurRadius.hashCode()
        result = 31 * result + rimProfile.hashCode()
        result = 31 * result + cornerRadius.hashCode()
        result = 31 * result + isDarkTheme.hashCode()
        result = 31 * result + borderWidth.hashCode()
        result = 31 * result + (backdropState?.hashCode() ?: 0)
        result = 31 * result + enabled.hashCode()
        return result
    }
}

private class LiquidGlassNode(
    var shape: Shape,
    var tintColor: Color,
    var borderColor: Color,
    var blurRadius: Dp,
    var rimProfile: LiquidGlassRimProfile,
    var cornerRadius: Dp,
    var isDarkTheme: Boolean,
    var borderWidth: Dp,
    var activeMotionProgress: () -> Float,
    var backdropState: LiquidGlassBackdropState?,
    var enabled: Boolean,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private val boundsHolder = GlassNodeBoundsHolder()
    private val effectCache = CachedGlassRenderEffectHolder()
    private val geometryCache = CachedGlassGeometryHolder()
    private var sliceLayer: GraphicsLayer? = null

    override fun onDetach() {
        releaseSliceLayer()
    }

    private fun ensureSliceLayer(): GraphicsLayer? {
        val existing = sliceLayer
        if (existing != null) return existing
        if (!isAttached) return null
        return runCatching {
            currentValueOf(LocalGraphicsContext).createGraphicsLayer().also { sliceLayer = it }
        }.getOrNull()
    }

    private fun releaseSliceLayer() {
        val layer = sliceLayer ?: return
        sliceLayer = null
        runCatching {
            if (isAttached) {
                currentValueOf(LocalGraphicsContext).releaseGraphicsLayer(layer)
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            val origin = coordinates.positionInRoot()
            Snapshot.withoutReadObservation {
                if (boundsHolder.positionInRoot != origin) {
                    boundsHolder.positionInRoot = origin
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        if (!enabled) {
            drawContent()
            return
        }

        val tier = currentValueOf(LocalGlassRenderTier)
        val clarity = currentValueOf(LocalGlassClarity)
        val resolvedBackdrop = backdropState ?: currentValueOf(LocalLiquidGlassBackdropState)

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
            val activeSliceLayer = ensureSliceLayer()
            val backdropVersion = resolvedBackdrop.drawVersion
            val nodeOrigin = boundsHolder.positionInRoot
            val backdropOrigin = resolvedBackdrop.backdropOriginInRoot
            if (activeSliceLayer != null && backdropVersion >= 0L) {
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
                    activeSliceLayer.clip = true
                    activeSliceLayer.record(size = IntSize(sliceWidth, sliceHeight)) {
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

                    activeSliceLayer.renderEffect = effectCache.getOrCreate(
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
                            drawLayer(activeSliceLayer)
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

        clipPath(clip) {
            this@draw.drawContent()
        }

        if (borderWidth > 0.dp && borderColor.alpha > 0f) {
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
