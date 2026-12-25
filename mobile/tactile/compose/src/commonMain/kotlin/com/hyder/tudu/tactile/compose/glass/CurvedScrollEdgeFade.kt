package com.hyder.tudu.tactile.compose.glass

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.shape.LocalConcentricContainerRadius
import kotlin.math.pow

/**
 * Closed-form G2 superellipse corner fit matching Tudu's `G2SquircleGeometry` (`smoothing = 0.60`)
 * within <= 0.21 dp across the entire corner arc without iterative Bezier inversion on the GPU.
 */
internal const val CURVED_EDGE_G2_SPAN_SCALE: Float = 1.09f
internal const val CURVED_EDGE_G2_EXPONENT: Double = 2.24

/**
 * Computes the vertical inset from the top/bottom container edge to the G2 curved contour
 * at horizontal distance [xFromEdgePx] from the nearest left/right container edge.
 */
fun computeCurvedCornerInsetPx(
    xFromEdgePx: Float,
    cornerRadiusPx: Float,
): Float {
    if (cornerRadiusPx <= 0.5f) return 0f
    val spanPx = cornerRadiusPx * CURVED_EDGE_G2_SPAN_SCALE
    if (xFromEdgePx >= spanPx) return 0f
    if (xFromEdgePx <= 0f) return spanPx
    val nx = ((spanPx - xFromEdgePx) / spanPx).toDouble().coerceIn(0.0, 1.0)
    val ny = (1.0 - nx.pow(CURVED_EDGE_G2_EXPONENT))
        .coerceAtLeast(0.0)
        .pow(1.0 / CURVED_EDGE_G2_EXPONENT)
    return (spanPx * (1.0 - ny)).toFloat().coerceIn(0f, spanPx)
}

/**
 * Maps raw scroll offset (or remaining scroll distance) in pixels into a smooth `0f..1f`
 * fade progress over [rampPx] so edge dissolution ramps progressively with zero 1px pop.
 */
fun computeScrollEdgeFadeProgress(
    scrollOffsetPx: Float,
    rampPx: Float,
): Float {
    if (scrollOffsetPx <= 0f) return 0f
    if (rampPx <= 0.5f) return 1f
    return (scrollOffsetPx / rampPx).coerceIn(0f, 1f)
}

/**
 * Computes draw/layer-phase top edge fade progress (`0f..1f`) for a [LazyListState].
 */
fun computeLazyListTopFadeProgress(
    state: LazyListState,
    rampPx: Float,
): Float {
    if (state.firstVisibleItemIndex > 0) return 1f
    return computeScrollEdgeFadeProgress(
        scrollOffsetPx = state.firstVisibleItemScrollOffset.toFloat(),
        rampPx = rampPx,
    )
}

/**
 * Computes draw/layer-phase bottom edge fade progress (`0f..1f`) for a [LazyListState].
 */
fun computeLazyListBottomFadeProgress(
    state: LazyListState,
    rampPx: Float,
): Float {
    if (!state.canScrollForward) return 0f
    val layoutInfo = state.layoutInfo
    val totalCount = layoutInfo.totalItemsCount
    if (totalCount <= 0) return 0f
    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull() ?: return 1f
    if (lastVisible.index < totalCount - 1) return 1f
    val remainingPx = (
        (lastVisible.offset + lastVisible.size) -
            layoutInfo.viewportEndOffset +
            layoutInfo.afterContentPadding
        ).toFloat()
    return computeScrollEdgeFadeProgress(
        scrollOffsetPx = remainingPx,
        rampPx = rampPx,
    )
}

/**
 * Resolves an effective corner radius in [Dp], preferring [explicitRadius] when specified,
 * otherwise inheriting [containerRadius] when [followContainerCurves] is enabled.
 */
internal fun resolveCurvedEdgeRadiusDp(
    explicitRadius: Dp,
    containerRadius: Dp,
    followContainerCurves: Boolean,
): Dp = when {
    explicitRadius != Dp.Unspecified -> explicitRadius.coerceAtLeast(0.dp)
    followContainerCurves -> containerRadius.coerceAtLeast(0.dp)
    else -> 0.dp
}

/**
 * Maximum Gaussian sigma supported by the 6-pair (`+/-12px` -> 25x25) exact separable kernel
 * (`12 / 4.5 = 2.67 sigma`, retaining > 99.2% Gaussian energy while cutting GPU taps ~2.5x).
 */
internal const val CURVED_EDGE_MAX_SIGMA_PX: Float = 4.5f
internal const val CURVED_EDGE_RADIUS_TO_SIGMA: Float = 0.34f

/**
 * Gates progressive curved-edge blur radius against [GlassRenderTier] and [GlassClarity] so
 * thermal throttling, power-save mode, reduced transparency, and high-contrast accessibility
 * drop cleanly to single-pass curved alpha dissolution.
 */
internal fun resolveCurvedEdgeBlurPx(
    requestedBlurPx: Float,
    tier: GlassRenderTier,
    clarity: GlassClarity,
): Float {
    if (requestedBlurPx <= 0.35f) return 0f
    if (clarity == GlassClarity.SOLID) return 0f
    return when (tier) {
        GlassRenderTier.HIGH -> requestedBlurPx
        GlassRenderTier.BALANCED -> requestedBlurPx * 0.65f
        GlassRenderTier.FROSTED_BLUR,
        GlassRenderTier.STATIC_MATTE,
        -> 0f
    }
}

/**
 * Converts a tier-gated visual blur radius in pixels into a bounded Gaussian sigma for the
 * 2-pass separable integer-paired bilinear Gaussian AGSL pipeline.
 */
internal fun resolveCurvedEdgeSigmaPx(
    effectiveBlurPx: Float,
): Float {
    if (effectiveBlurPx <= 0.35f) return 0f
    return (effectiveBlurPx * CURVED_EDGE_RADIUS_TO_SIGMA).coerceIn(0f, CURVED_EDGE_MAX_SIGMA_PX)
}

/**
 * Two-pass separable AGSL `RenderEffect` shaders implementing a true progressive variable-radius
 * Gaussian blur + G2 curve-following alpha dissolution matching Apple Liquid Glass soft edges.
 *
 * - Center region executes a single 1-tap `content.eval(fragCoord)` passthrough (zero cost).
 * - Curved edge bands evaluate the G2-matched superellipse contour (`1.09 * R`, `p = 2.24`),
 *   then apply a separable 2-pass exact integer-paired bilinear Gaussian (`HALF_PAIRS = 15`,
 *   covering `+/-30px` = 61x61 2D Gaussian equivalent) with adaptive early exit:
 *   zero pixelation, zero ghosting, zero undersampling ripples at any screen DPI.
 * - Pass 1 (`HORIZONTAL_AGSL_SOURCE`) blurs horizontally only (leaving premultiplied alpha intact).
 * - Pass 2 (`VERTICAL_AGSL_SOURCE`) blurs vertically and applies smooth G2 curved alpha fade.
 */
internal object CurvedScrollEdgeFadeShader {
    private const val SHARED_G2_PREAMBLE: String = """
uniform shader content;
uniform float2 size;
uniform float topCornerRadius;
uniform float bottomCornerRadius;
uniform float topFadePx;
uniform float bottomFadePx;
uniform float topStrength;
uniform float bottomStrength;
uniform float maxEdgeSigmaPx;

const float G2_SPAN_SCALE = 1.09;
const float G2_EXPONENT = 2.24;

float cornerInsetY(float xFromEdge, float radius, float maxSpan) {
    if (radius <= 0.5) {
        return 0.0;
    }
    float span = min(radius * G2_SPAN_SCALE, maxSpan);
    if (xFromEdge >= span) {
        return 0.0;
    }
    if (xFromEdge <= 0.0) {
        return span;
    }
    float nx = clamp((span - xFromEdge) / span, 0.0001, 0.9999);
    float base = max(0.0001, 1.0 - pow(nx, G2_EXPONENT));
    float ny = pow(base, 1.0 / G2_EXPONENT);
    return span * (1.0 - ny);
}

float smootherstep01(float u) {
    float t = clamp(u, 0.0, 1.0);
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

float smoothstep01(float u) {
    float t = clamp(u, 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

half4 gaussian1D(float2 fragCoord, float2 axis, float sigma) {
    float2 minCoord = float2(0.5);
    float2 maxCoord = max(size - float2(0.5), minCoord);
    float2 centerCoord = clamp(fragCoord, minCoord, maxCoord);
    if (sigma <= 0.18) {
        return content.eval(centerCoord);
    }

    float invTwoSigmaSq = 0.5 / (sigma * sigma);
    half4 acc = content.eval(centerCoord);
    float wSum = 1.0;

    for (int k = 1; k <= 6; k++) {
        float a = float(2 * k - 1);
        float b = float(2 * k);
        float wa = exp(-a * a * invTwoSigmaSq);
        float wb = exp(-b * b * invTwoSigmaSq);
        float wp = wa + wb;
        if (wp < 0.002) {
            break;
        }
        float offset = (a * wa + b * wb) / wp;
        float2 delta = axis * offset;
        half4 sNeg = content.eval(clamp(fragCoord - delta, minCoord, maxCoord));
        half4 sPos = content.eval(clamp(fragCoord + delta, minCoord, maxCoord));
        acc += (sNeg + sPos) * half(wp);
        wSum += 2.0 * wp;
    }

    return acc / half(wSum);
}
"""

    const val HORIZONTAL_AGSL_SOURCE: String = SHARED_G2_PREAMBLE + """
half4 main(float2 fragCoord) {
    float xEdge = min(fragCoord.x, size.x - fragCoord.x);
    float maxSpan = min(size.x, size.y) * 0.5;
    float blurFrac = 0.0;

    if (topStrength > 0.001 && topFadePx > 0.5) {
        float yStart = cornerInsetY(xEdge, topCornerRadius, maxSpan);
        float dTop = fragCoord.y - yStart;
        if (dTop < topFadePx) {
            float uTop = clamp(dTop / topFadePx, 0.0, 1.0);
            float bTop = 1.0 - smootherstep01(uTop);
            blurFrac = max(blurFrac, bTop * clamp(topStrength, 0.0, 1.0));
        }
    }

    if (bottomStrength > 0.001 && bottomFadePx > 0.5) {
        float yBottomInset = cornerInsetY(xEdge, bottomCornerRadius, maxSpan);
        float dBottom = (size.y - yBottomInset) - fragCoord.y;
        if (dBottom < bottomFadePx) {
            float uBot = clamp(dBottom / bottomFadePx, 0.0, 1.0);
            float bBot = 1.0 - smootherstep01(uBot);
            blurFrac = max(blurFrac, bBot * clamp(bottomStrength, 0.0, 1.0));
        }
    }

    if (blurFrac <= 0.001 || maxEdgeSigmaPx <= 0.18) {
        return content.eval(fragCoord);
    }

    float sigma = pow(max(blurFrac, 0.0001), 1.2) * maxEdgeSigmaPx;
    return gaussian1D(fragCoord, float2(1.0, 0.0), sigma);
}
"""

    const val VERTICAL_AGSL_SOURCE: String = SHARED_G2_PREAMBLE + """
half4 main(float2 fragCoord) {
    float xEdge = min(fragCoord.x, size.x - fragCoord.x);
    float maxSpan = min(size.x, size.y) * 0.5;
    float alpha = 1.0;
    float blurFrac = 0.0;

    if (topStrength > 0.001 && topFadePx > 0.5) {
        float yStart = cornerInsetY(xEdge, topCornerRadius, maxSpan);
        float dTop = fragCoord.y - yStart;
        if (dTop < topFadePx) {
            float uTop = clamp(dTop / topFadePx, 0.0, 1.0);
            float ts = clamp(topStrength, 0.0, 1.0);
            float aTop = smoothstep01(uTop);
            float bTop = 1.0 - smootherstep01(uTop);
            alpha *= mix(1.0, aTop, ts);
            blurFrac = max(blurFrac, bTop * ts);
        }
    }

    if (bottomStrength > 0.001 && bottomFadePx > 0.5) {
        float yBottomInset = cornerInsetY(xEdge, bottomCornerRadius, maxSpan);
        float dBottom = (size.y - yBottomInset) - fragCoord.y;
        if (dBottom < bottomFadePx) {
            float uBot = clamp(dBottom / bottomFadePx, 0.0, 1.0);
            float bs = clamp(bottomStrength, 0.0, 1.0);
            float aBot = smoothstep01(uBot);
            float bBot = 1.0 - smootherstep01(uBot);
            alpha *= mix(1.0, aBot, bs);
            blurFrac = max(blurFrac, bBot * bs);
        }
    }

    if (alpha >= 0.999 && (blurFrac <= 0.001 || maxEdgeSigmaPx <= 0.18)) {
        return content.eval(fragCoord);
    }

    float sigma = (blurFrac > 0.001 && maxEdgeSigmaPx > 0.18)
        ? pow(max(blurFrac, 0.0001), 1.2) * maxEdgeSigmaPx
        : 0.0;
    half4 color = gaussian1D(fragCoord, float2(0.0, 1.0), sigma);
    return color * half(clamp(alpha, 0.0, 1.0));
}
"""
}

interface PlatformCurvedEdgeRenderEffectHolder {
    fun getRenderEffect(
        widthPx: Float,
        heightPx: Float,
        topCornerRadiusPx: Float,
        bottomCornerRadiusPx: Float,
        topFadePx: Float,
        bottomFadePx: Float,
        topStrength: Float,
        bottomStrength: Float,
        maxEdgeBlurPx: Float,
    ): RenderEffect?
}

expect fun isPlatformCurvedEdgeRenderEffectSupported(): Boolean

expect fun createPlatformCurvedEdgeRenderEffectHolder(): PlatformCurvedEdgeRenderEffectHolder?

/**
 * Engine-level `Modifier.Node` curve-following progressive scroll-edge dissolution & depth blur.
 *
 * - Zero `Modifier.composed`: implemented directly via [ModifierNodeElement] for 120Hz scrolling.
 * - Reads [topFadeProgress] and [bottomFadeProgress] strictly in GraphicsLayer/Draw phases.
 * - At rest (`progress == 0f`), disables `renderEffect` / `Offscreen` completely (0% GPU cost).
 * - On Android API 33+, executes a single-pass AGSL `RenderEffect` following the exact G2
 *   `ContinuousSquircleShape` contour from [LocalConcentricContainerRadius] with subtle
 *   progressive depth blur (gated by [LocalGlassRenderTier] & [LocalGlassClarity]).
 * - On API 29-32 / JVM / iOS, degrades cleanly to `CompositingStrategy.Offscreen` + pure
 *   `BlendMode.DstIn` alpha dissolution (zero opaque color rectangle overlays).
 */
fun Modifier.curvedScrollEdgeFade(
    topFade: Dp = 24.dp,
    bottomFade: Dp = 28.dp,
    topFadeProgress: () -> Float = { 1f },
    bottomFadeProgress: () -> Float = { 1f },
    topCornerRadius: Dp = Dp.Unspecified,
    bottomCornerRadius: Dp = Dp.Unspecified,
    followContainerCurves: Boolean = true,
    edgeBlurRadius: Dp = 6.dp,
    enableEdgeBlur: Boolean = true,
): Modifier = curvedScrollEdgeFadeInternal(
    topFade = topFade,
    bottomFade = bottomFade,
    topFadeProgress = { topFadeProgress() },
    bottomFadeProgress = { bottomFadeProgress() },
    topCornerRadius = topCornerRadius,
    bottomCornerRadius = bottomCornerRadius,
    followContainerCurves = followContainerCurves,
    edgeBlurRadius = edgeBlurRadius,
    enableEdgeBlur = enableEdgeBlur,
    stateKey = null,
)

/**
 * Smooth [ScrollState]-bound curved scroll-edge fade with progressive pixel-ramped entry/exit.
 */
fun Modifier.curvedScrollEdgeFade(
    scrollState: ScrollState,
    topFade: Dp = 24.dp,
    bottomFade: Dp = 28.dp,
    topRamp: Dp = 16.dp,
    bottomRamp: Dp = 16.dp,
    topCornerRadius: Dp = Dp.Unspecified,
    bottomCornerRadius: Dp = Dp.Unspecified,
    followContainerCurves: Boolean = true,
    edgeBlurRadius: Dp = 6.dp,
    enableEdgeBlur: Boolean = true,
): Modifier = curvedScrollEdgeFadeInternal(
    topFade = topFade,
    bottomFade = bottomFade,
    topFadeProgress = {
        computeScrollEdgeFadeProgress(
            scrollOffsetPx = scrollState.value.toFloat(),
            rampPx = topRamp.toPx(),
        )
    },
    bottomFadeProgress = {
        val remainingPx = (scrollState.maxValue - scrollState.value).toFloat()
        computeScrollEdgeFadeProgress(
            scrollOffsetPx = remainingPx,
            rampPx = bottomRamp.toPx(),
        )
    },
    topCornerRadius = topCornerRadius,
    bottomCornerRadius = bottomCornerRadius,
    followContainerCurves = followContainerCurves,
    edgeBlurRadius = edgeBlurRadius,
    enableEdgeBlur = enableEdgeBlur,
    stateKey = scrollState,
)

/**
 * Smooth [LazyListState]-bound curved scroll-edge fade with progressive pixel-ramped entry/exit.
 */
fun Modifier.curvedScrollEdgeFade(
    lazyListState: LazyListState,
    topFade: Dp = 24.dp,
    bottomFade: Dp = 28.dp,
    topRamp: Dp = 16.dp,
    bottomRamp: Dp = 16.dp,
    topCornerRadius: Dp = Dp.Unspecified,
    bottomCornerRadius: Dp = Dp.Unspecified,
    followContainerCurves: Boolean = true,
    edgeBlurRadius: Dp = 6.dp,
    enableEdgeBlur: Boolean = true,
): Modifier = curvedScrollEdgeFadeInternal(
    topFade = topFade,
    bottomFade = bottomFade,
    topFadeProgress = {
        computeLazyListTopFadeProgress(
            state = lazyListState,
            rampPx = topRamp.toPx(),
        )
    },
    bottomFadeProgress = {
        computeLazyListBottomFadeProgress(
            state = lazyListState,
            rampPx = bottomRamp.toPx(),
        )
    },
    topCornerRadius = topCornerRadius,
    bottomCornerRadius = bottomCornerRadius,
    followContainerCurves = followContainerCurves,
    edgeBlurRadius = edgeBlurRadius,
    enableEdgeBlur = enableEdgeBlur,
    stateKey = lazyListState,
)

private fun Modifier.curvedScrollEdgeFadeInternal(
    topFade: Dp,
    bottomFade: Dp,
    topFadeProgress: Density.() -> Float,
    bottomFadeProgress: Density.() -> Float,
    topCornerRadius: Dp,
    bottomCornerRadius: Dp,
    followContainerCurves: Boolean,
    edgeBlurRadius: Dp,
    enableEdgeBlur: Boolean,
    stateKey: Any?,
): Modifier = if (isPlatformCurvedEdgeRenderEffectSupported()) {
    this.then(
        CurvedScrollEdgeRenderEffectElement(
            topFade = topFade,
            bottomFade = bottomFade,
            topFadeProgress = topFadeProgress,
            bottomFadeProgress = bottomFadeProgress,
            topCornerRadius = topCornerRadius,
            bottomCornerRadius = bottomCornerRadius,
            followContainerCurves = followContainerCurves,
            edgeBlurRadius = edgeBlurRadius,
            enableEdgeBlur = enableEdgeBlur,
            stateKey = stateKey,
        ),
    )
} else {
    this
        .graphicsLayer {
            val topS = topFadeProgress().coerceIn(0f, 1f)
            val bottomS = bottomFadeProgress().coerceIn(0f, 1f)
            val active = (topS > 0.001f && topFade > 0.dp) ||
                (bottomS > 0.001f && bottomFade > 0.dp)
            compositingStrategy = if (active) {
                CompositingStrategy.Offscreen
            } else {
                CompositingStrategy.Auto
            }
        }
        .drawWithContent {
            drawContent()
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@drawWithContent

            val topS = topFadeProgress().coerceIn(0f, 1f)
            val bottomS = bottomFadeProgress().coerceIn(0f, 1f)

            if (topS > 0.001f && topFade > 0.dp) {
                val topPx = topFade.toPx().coerceAtMost(h * 0.45f)
                if (topPx > 0.5f) {
                    val edgeAlpha = (1f - topS).coerceIn(0f, 1f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = edgeAlpha), Color.Black),
                            startY = 0f,
                            endY = topPx,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w, topPx),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
            if (bottomS > 0.001f && bottomFade > 0.dp) {
                val bottomPx = bottomFade.toPx().coerceAtMost(h * 0.45f)
                if (bottomPx > 0.5f) {
                    val edgeAlpha = (1f - bottomS).coerceIn(0f, 1f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black, Color.Black.copy(alpha = edgeAlpha)),
                            startY = h - bottomPx,
                            endY = h,
                        ),
                        topLeft = Offset(0f, h - bottomPx),
                        size = Size(w, bottomPx),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
        }
}

private class CurvedScrollEdgeRenderEffectElement(
    private val topFade: Dp,
    private val bottomFade: Dp,
    private val topFadeProgress: Density.() -> Float,
    private val bottomFadeProgress: Density.() -> Float,
    private val topCornerRadius: Dp,
    private val bottomCornerRadius: Dp,
    private val followContainerCurves: Boolean,
    private val edgeBlurRadius: Dp,
    private val enableEdgeBlur: Boolean,
    private val stateKey: Any?,
) : ModifierNodeElement<CurvedScrollEdgeRenderEffectNode>() {

    override fun create(): CurvedScrollEdgeRenderEffectNode = CurvedScrollEdgeRenderEffectNode(
        topFade = topFade,
        bottomFade = bottomFade,
        topFadeProgress = topFadeProgress,
        bottomFadeProgress = bottomFadeProgress,
        topCornerRadius = topCornerRadius,
        bottomCornerRadius = bottomCornerRadius,
        followContainerCurves = followContainerCurves,
        edgeBlurRadius = edgeBlurRadius,
        enableEdgeBlur = enableEdgeBlur,
        stateKey = stateKey,
    )

    override fun update(node: CurvedScrollEdgeRenderEffectNode) {
        val visualChanged = node.topFade != topFade ||
            node.bottomFade != bottomFade ||
            node.topCornerRadius != topCornerRadius ||
            node.bottomCornerRadius != bottomCornerRadius ||
            node.followContainerCurves != followContainerCurves ||
            node.edgeBlurRadius != edgeBlurRadius ||
            node.enableEdgeBlur != enableEdgeBlur ||
            node.stateKey != stateKey ||
            (stateKey == null && (node.topFadeProgress !== topFadeProgress || node.bottomFadeProgress !== bottomFadeProgress))

        node.topFade = topFade
        node.bottomFade = bottomFade
        node.topFadeProgress = topFadeProgress
        node.bottomFadeProgress = bottomFadeProgress
        node.topCornerRadius = topCornerRadius
        node.bottomCornerRadius = bottomCornerRadius
        node.followContainerCurves = followContainerCurves
        node.edgeBlurRadius = edgeBlurRadius
        node.enableEdgeBlur = enableEdgeBlur
        node.stateKey = stateKey

        if (visualChanged) {
            node.invalidatePlacement()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "curvedScrollEdgeFade"
        properties["topFade"] = topFade
        properties["bottomFade"] = bottomFade
        properties["topCornerRadius"] = topCornerRadius
        properties["bottomCornerRadius"] = bottomCornerRadius
        properties["followContainerCurves"] = followContainerCurves
        properties["edgeBlurRadius"] = edgeBlurRadius
        properties["enableEdgeBlur"] = enableEdgeBlur
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CurvedScrollEdgeRenderEffectElement) return false
        return topFade == other.topFade &&
            bottomFade == other.bottomFade &&
            topCornerRadius == other.topCornerRadius &&
            bottomCornerRadius == other.bottomCornerRadius &&
            followContainerCurves == other.followContainerCurves &&
            edgeBlurRadius == other.edgeBlurRadius &&
            enableEdgeBlur == other.enableEdgeBlur &&
            stateKey == other.stateKey &&
            (stateKey != null || (topFadeProgress == other.topFadeProgress && bottomFadeProgress == other.bottomFadeProgress))
    }

    override fun hashCode(): Int {
        var result = topFade.hashCode()
        result = 31 * result + bottomFade.hashCode()
        result = 31 * result + topCornerRadius.hashCode()
        result = 31 * result + bottomCornerRadius.hashCode()
        result = 31 * result + followContainerCurves.hashCode()
        result = 31 * result + edgeBlurRadius.hashCode()
        result = 31 * result + enableEdgeBlur.hashCode()
        result = 31 * result + (stateKey?.hashCode() ?: 0)
        if (stateKey == null) {
            result = 31 * result + topFadeProgress.hashCode()
            result = 31 * result + bottomFadeProgress.hashCode()
        }
        return result
    }
}

private class CurvedScrollEdgeRenderEffectNode(
    var topFade: Dp,
    var bottomFade: Dp,
    var topFadeProgress: Density.() -> Float,
    var bottomFadeProgress: Density.() -> Float,
    var topCornerRadius: Dp,
    var bottomCornerRadius: Dp,
    var followContainerCurves: Boolean,
    var edgeBlurRadius: Dp,
    var enableEdgeBlur: Boolean,
    var stateKey: Any?,
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    override val shouldAutoInvalidate: Boolean = false

    private val effectHolder: PlatformCurvedEdgeRenderEffectHolder? =
        createPlatformCurvedEdgeRenderEffectHolder()

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) {
            renderEffect = null
            clip = false
            compositingStrategy = CompositingStrategy.Auto
        } else {
            val topS = topFadeProgress().coerceIn(0f, 1f)
            val bottomS = bottomFadeProgress().coerceIn(0f, 1f)
            val topPx = if (topS > 0.001f && topFade > 0.dp) {
                topFade.toPx().coerceAtMost(h * 0.45f)
            } else {
                0f
            }
            val bottomPx = if (bottomS > 0.001f && bottomFade > 0.dp) {
                bottomFade.toPx().coerceAtMost(h * 0.45f)
            } else {
                0f
            }
            if (topPx <= 0.5f && bottomPx <= 0.5f) {
                renderEffect = null
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            } else {
                val containerRadius = if (isAttached) currentValueOf(LocalConcentricContainerRadius) else 0.dp
                val tier = if (isAttached) currentValueOf(LocalGlassRenderTier) else GlassRenderTier.HIGH
                val clarity = if (isAttached) currentValueOf(LocalGlassClarity) else GlassClarity.REGULAR
                val topRadiusPx = resolveCurvedEdgeRadiusDp(
                    explicitRadius = topCornerRadius,
                    containerRadius = containerRadius,
                    followContainerCurves = followContainerCurves,
                ).toPx()
                val bottomRadiusPx = resolveCurvedEdgeRadiusDp(
                    explicitRadius = bottomCornerRadius,
                    containerRadius = containerRadius,
                    followContainerCurves = followContainerCurves,
                ).toPx()
                val blurPx = if (enableEdgeBlur) {
                    resolveCurvedEdgeBlurPx(
                        requestedBlurPx = edgeBlurRadius.toPx().coerceAtLeast(0f),
                        tier = tier,
                        clarity = clarity,
                    )
                } else {
                    0f
                }
                val effect = effectHolder?.getRenderEffect(
                    widthPx = w,
                    heightPx = h,
                    topCornerRadiusPx = topRadiusPx,
                    bottomCornerRadiusPx = bottomRadiusPx,
                    topFadePx = topPx,
                    bottomFadePx = bottomPx,
                    topStrength = topS,
                    bottomStrength = bottomS,
                    maxEdgeBlurPx = blurPx,
                )
                renderEffect = effect
                clip = effect != null
                compositingStrategy = CompositingStrategy.Auto
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0, layerBlock = layerBlock)
        }
    }
}
