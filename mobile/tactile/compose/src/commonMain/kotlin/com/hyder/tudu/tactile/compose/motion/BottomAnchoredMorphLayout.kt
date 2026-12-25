package com.hyder.tudu.tactile.compose.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Resolved frame metrics for a bottom-anchored sheet morphing smoothly out of and packing
 * back down into a persistent bottom bar (zero vertical footer jump).
 */
@Immutable
data class BottomAnchoredMorphMetrics(
    val clampedProgress: Float,
    val containerHeightPx: Int,
    val footerOffsetYPx: Int,
    val bodyScaleX: Float,
    val bodyScaleY: Float,
    val bodyTranslationYPx: Float,
    val bodyAlpha: Float,
    val shellChromeAlpha: Float,
    val cornerRadiusDp: Dp,
)

/**
 * Draw/layer-phase body transform derived solely from [rawProgress] so Compose's `graphicsLayer`
 * subscribes directly to `morphProgress()` and updates reactively on every frame.
 */
@Immutable
data class BodyMorphTransform(
    val scaleX: Float,
    val scaleY: Float,
    val translationYPx: Float,
    val alpha: Float,
)

/**
 * Resolved horizontal layout coordinates for a unified dock footer bar transitioning continuously
 * between a centered resting dock (`morphProgress = 0f`) and a full-width inset composer footer
 * (`morphProgress = 1f`).
 */
@Immutable
data class DockFooterLayoutMetrics(
    val navX: Int,
    val actionX: Int,
    val submitX: Int,
    val fabX: Int,
    val actionAlpha: Float,
    val actionScale: Float,
    val fabAlpha: Float,
    val fabScale: Float,
    val bottomPaddingPx: Int,
)

private class MorphClipStateHolder {
    /**
     * Draw-phase observed container clip height. Written inside [Snapshot.withoutReadObservation]
     * during Measure and read strictly inside `drawWithContent` so draw clipping invalidates
     * reliably every frame with zero recomposition or relayout loops.
     */
    var containerHeightPx: Int by mutableIntStateOf(0)

    private var lastShape: Shape? = null
    private var lastWidthPx: Float = -1f
    private var lastHeightPx: Float = -1f
    private var lastDirection: LayoutDirection? = null
    private var lastDensity: Float = -1f
    private var cachedPath: Path? = null

    fun getClipPath(
        shape: Shape,
        widthPx: Float,
        heightPx: Float,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val existing = cachedPath
        if (existing != null &&
            lastShape == shape &&
            abs(lastWidthPx - widthPx) < 0.5f &&
            abs(lastHeightPx - heightPx) < 0.5f &&
            lastDirection == layoutDirection &&
            lastDensity == density.density
        ) {
            return existing
        }
        val outline = shape.createOutline(
            size = Size(widthPx, heightPx),
            layoutDirection = layoutDirection,
            density = density,
        )
        val path = when (outline) {
            is Outline.Generic -> outline.path
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        }
        lastShape = shape
        lastWidthPx = widthPx
        lastHeightPx = heightPx
        lastDirection = layoutDirection
        lastDensity = density.density
        cachedPath = path
        return path
    }
}

private fun morphSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Resolves draw-phase body transform (`alpha`, `scaleX`, `scaleY`, `translationY`) purely from
 * [rawProgress] and [maxPackTranslationPx].
 */
fun resolveBodyMorphTransform(
    rawProgress: Float,
    maxPackTranslationPx: Float = 0f,
): BodyMorphTransform {
    val p = rawProgress.coerceIn(0f, 1f)
    return BodyMorphTransform(
        scaleX = 0.96f + 0.04f * p,
        scaleY = 0.96f + 0.04f * p,
        translationYPx = (1f - p) * maxPackTranslationPx.coerceAtLeast(0f),
        alpha = morphSmoothstep(0.14f, 0.82f, p),
    )
}

/**
 * Resolves the circular glass shell alpha of the Add/Close FAB pill:
 * - `1f` at rest (`p = 0f`, full frosted circular `+` pill).
 * - Fades cleanly to `0f` as the composer opens (`p: 0.04 -> 0.48`) so the `x` close button
 *   inside the popup renders as a clean circle-free glyph.
 */
fun resolveFabCircleChromeAlpha(rawProgress: Float): Float {
    val p = rawProgress.coerceIn(0f, 1f)
    return 1f - morphSmoothstep(0.04f, 0.48f, p)
}

/**
 * Pure frame solver enforcing the bottom-lock anti-jump invariant:
 * `footerOffsetYPx + safeFooterHeightPx == containerHeightPx` for every `rawProgress`.
 *
 * - Keeps the outer frosted shell solid through bulk compression (`p: 1.0 -> 0.36`) and dissolves
 *   cleanly into the resting nav pill only in the final merge band (`p: 0.36 -> 0.02`).
 * - Compresses and packs sheet body content gently downward toward the nav bar while fading
 *   cleanly before colliding with footer controls.
 */
fun resolveBottomAnchoredMorphMetrics(
    rawProgress: Float,
    footerHeightPx: Int,
    openHeightPx: Int,
    closedCornerRadiusDp: Dp,
    openCornerRadiusDp: Dp,
    maxPackTranslationPx: Float = 0f,
): BottomAnchoredMorphMetrics {
    val p = rawProgress.coerceIn(0f, 1f)
    val safeFooterH = footerHeightPx.coerceAtLeast(0)
    val safeOpenH = openHeightPx.coerceAtLeast(safeFooterH)
    val containerH = (safeFooterH + (safeOpenH - safeFooterH) * p)
        .roundToInt()
        .coerceAtLeast(safeFooterH)
    val footerOffsetY = (containerH - safeFooterH).coerceAtLeast(0)

    val bodyTransform = resolveBodyMorphTransform(
        rawProgress = p,
        maxPackTranslationPx = maxPackTranslationPx,
    )
    val shellChromeAlpha = morphSmoothstep(0.02f, 0.36f, p)
    val cornerRadius = closedCornerRadiusDp + (openCornerRadiusDp - closedCornerRadiusDp) * p

    return BottomAnchoredMorphMetrics(
        clampedProgress = p,
        containerHeightPx = containerH,
        footerOffsetYPx = footerOffsetY,
        bodyScaleX = bodyTransform.scaleX,
        bodyScaleY = bodyTransform.scaleY,
        bodyTranslationYPx = bodyTransform.translationYPx,
        bodyAlpha = bodyTransform.alpha,
        shellChromeAlpha = shellChromeAlpha,
        cornerRadiusDp = cornerRadius,
    )
}

/**
 * Pure horizontal footer placement solver unifying resting (`p = 0f`) and open-composer (`p = 1f`)
 * dock geometries without layout branch swaps or horizontal pops.
 */
fun resolveDockFooterLayout(
    totalWidthPx: Int,
    navWidthPx: Int,
    actionWidthPx: Int,
    submitWidthPx: Int,
    fabWidthPx: Int,
    hasAction: Boolean,
    hasSubmit: Boolean,
    showRestingFab: Boolean,
    morphProgress: Float,
    openHorizontalInsetPx: Int,
    openBottomInsetPx: Int,
    restingGapPx: Int,
    openGapPx: Int,
    actionTuckOffsetPx: Int,
    restingFabPresence: Float = if (showRestingFab) 1f else 0f,
): DockFooterLayoutMetrics {
    val p = morphProgress.coerceIn(0f, 1f)
    val restFabP = restingFabPresence.coerceIn(0f, 1f)
    val safeTotalW = totalWidthPx.coerceAtLeast(0)
    val safeNavW = navWidthPx.coerceAtLeast(0)
    val safeFabW = fabWidthPx.coerceAtLeast(0)
    val safeActionW = actionWidthPx.coerceAtLeast(0)
    val safeSubmitW = submitWidthPx.coerceAtLeast(0)
    val inset = openHorizontalInsetPx.coerceAtLeast(0)

    val effectiveRestingFabSpan = if (safeFabW > 0) (restingGapPx + safeFabW) * restFabP else 0f
    val restClusterW = safeNavW + effectiveRestingFabSpan
    val restNavX = ((safeTotalW - restClusterW) * 0.5f).coerceAtLeast(0f)
    val restFabX = (restNavX + safeNavW + restingGapPx)
        .coerceAtMost((safeTotalW - safeFabW).coerceAtLeast(0).toFloat())

    val openNavX = inset.toFloat()
    val openFabX = (safeTotalW - inset - safeFabW).coerceAtLeast(inset).toFloat()

    var rightCursor = openFabX
    var openSubmitX = rightCursor
    if (hasSubmit && safeSubmitW > 0) {
        rightCursor -= (openGapPx + safeSubmitW)
        openSubmitX = rightCursor
    }
    var openActionX = rightCursor
    if (hasAction && safeActionW > 0) {
        rightCursor -= (openGapPx + safeActionW)
        openActionX = rightCursor
    }

    val minAuxX = openNavX + safeNavW + 4f
    if (hasAction && openActionX < minAuxX) {
        openActionX = minAuxX
    }

    val navX = (restNavX + (openNavX - restNavX) * p).roundToInt()
    val fabX = (restFabX + (openFabX - restFabX) * p).roundToInt()
    val tuckShift = (1f - p) * actionTuckOffsetPx.coerceAtLeast(0)
    val actionX = (openActionX + tuckShift).roundToInt()
    val submitX = (openSubmitX + tuckShift).roundToInt()

    val actionAlpha = morphSmoothstep(0.42f, 0.90f, p)
    val actionScale = 0.82f + 0.18f * actionAlpha
    val openFabAlpha = morphSmoothstep(0.15f, 0.75f, p)
    val fabAlpha = (restFabP + (1f - restFabP) * openFabAlpha).coerceIn(0f, 1f)
    val fabScale = 0.76f + 0.24f * fabAlpha
    val bottomPaddingPx = (openBottomInsetPx.coerceAtLeast(0) * p).roundToInt()

    return DockFooterLayoutMetrics(
        navX = navX,
        actionX = actionX,
        submitX = submitX,
        fabX = fabX,
        actionAlpha = actionAlpha,
        actionScale = actionScale,
        fabAlpha = fabAlpha,
        fabScale = fabScale,
        bottomPaddingPx = bottomPaddingPx,
    )
}

/**
 * Foundational bottom-anchored morphing sheet container powered by [TuduAnimationEngine.dockComposer].
 *
 * Guarantees:
 * - Zero vertical jump on open, Basic <-> Advanced resize, IME resize, or close: [footerContent]
 *   is always placed at `y = containerHeightPx - footerHeightPx` while bottom-aligned, and
 *   `containerHeightPx` never exceeds bounded viewport height constraints.
 * - Direct Snapshot-state reads (`morphProgress()` and [MorphClipStateHolder.containerHeightPx])
 *   inside `graphicsLayer` and `drawWithContent` keep body visibility, scale, translation, and
 *   strict curved shell clipping 100% reactive on every frame with zero recomposition.
 * - 4-layer draw order (`shellBackground` -> clipped `bodyContent` -> bottom-locked `footerContent`
 *   -> `shellRimOverlay`) preserves crisp rim-over-content optics and smooth shell fade without
 *   disposing live backdrop glass layers mid-transition.
 */
@Composable
fun TuduBottomAnchoredMorphLayout(
    isExpanded: Boolean,
    isFullHeight: Boolean,
    morphProgress: () -> Float,
    shellShape: Shape,
    closedCornerRadius: Dp,
    openCornerRadius: Dp,
    modifier: Modifier = Modifier,
    fullHeightFraction: Float = 0.92f,
    maxPackTranslation: Dp = 14.dp,
    onResizingChanged: ((Boolean) -> Unit)? = null,
    shellBackground: @Composable () -> Unit,
    shellRimOverlay: @Composable () -> Unit,
    bodyContent: (@Composable () -> Unit)?,
    footerContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val reducedMotion = LocalTactileReducedMotion.current
    val dockMotion = LocalTuduAnimationEngine.current.dockComposer
    val scope = rememberCoroutineScope()
    val maxPackPx = with(density) { maxPackTranslation.toPx() }
    val resizeSpec: FiniteAnimationSpec<Float> = dockMotion.sizeSpring.toComposeSpec(reducedMotion)

    val openHeightAnim = remember { Animatable(0f) }
    val clipHolder = remember { MorphClipStateHolder() }
    var openHeightInitialized by remember { mutableStateOf(false) }
    var lastEffectiveOpenHeightPx by remember { mutableIntStateOf(0) }
    var frozenCloseHeightPx by remember { mutableIntStateOf(0) }
    var wasExpanded by remember { mutableStateOf(isExpanded) }

    LaunchedEffect(openHeightAnim.isRunning) {
        onResizingChanged?.invoke(openHeightAnim.isRunning)
    }

    if (isExpanded && !wasExpanded) {
        // Opening (or reversing mid-close): unfreeze close height so new body drives target height.
        frozenCloseHeightPx = 0
        wasExpanded = true
    } else if (!isExpanded && wasExpanded) {
        // Closing: freeze exact pixel height at the instant of close so compression is strictly monotonic.
        val snapshotH = when {
            lastEffectiveOpenHeightPx > 0 -> lastEffectiveOpenHeightPx
            openHeightAnim.value > 1f -> openHeightAnim.value.roundToInt()
            else -> 0
        }
        if (snapshotH > 0) {
            frozenCloseHeightPx = snapshotH
        }
        wasExpanded = false
    }

    LaunchedEffect(isExpanded, bodyContent == null) {
        if (!isExpanded && bodyContent == null) {
            openHeightInitialized = false
            frozenCloseHeightPx = 0
            lastEffectiveOpenHeightPx = 0
            openHeightAnim.snapTo(0f)
        }
    }

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            // 0: Background glass shell (fades smoothly via shellChromeAlpha in Draw phase)
            Box(modifier = Modifier.fillMaxWidth()) {
                shellBackground()
            }

            // 1: Stationary clip host sized to bodyContent, reading Snapshot-backed clipHeight
            // and morphProgress() directly inside Draw & GraphicsLayer phases so body visibility
            // and strict curved shell clipping update reactively on every frame (including during
            // Basic <-> Advanced height transitions).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        val rawP = morphProgress()
                        val bodyTransform = resolveBodyMorphTransform(
                            rawProgress = rawP,
                            maxPackTranslationPx = maxPackPx,
                        )
                        val clipH = clipHolder.containerHeightPx.toFloat()
                        if (clipH <= 1f || size.width <= 1f || bodyTransform.alpha <= 0.001f) {
                            return@drawWithContent
                        }
                        val clip = clipHolder.getClipPath(
                            shape = shellShape,
                            widthPx = size.width,
                            heightPx = clipH,
                            layoutDirection = layoutDirection,
                            density = this,
                        )
                        clipPath(clip) {
                            this@drawWithContent.drawContent()
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { bodySize ->
                            if (isExpanded && bodySize.height > 0) {
                                val targetH = bodySize.height.toFloat()
                                if (!openHeightInitialized || morphProgress() < 0.15f) {
                                    openHeightInitialized = true
                                    scope.launch { openHeightAnim.snapTo(targetH) }
                                } else if (abs(openHeightAnim.targetValue - targetH) > 1f) {
                                    scope.launch {
                                        openHeightAnim.animateTo(
                                            targetValue = targetH,
                                            animationSpec = resizeSpec,
                                        )
                                    }
                                }
                            }
                        }
                        .graphicsLayer {
                            val bodyTransform = resolveBodyMorphTransform(
                                rawProgress = morphProgress(),
                                maxPackTranslationPx = maxPackPx,
                            )
                            alpha = bodyTransform.alpha
                            scaleX = bodyTransform.scaleX
                            scaleY = bodyTransform.scaleY
                            translationY = bodyTransform.translationYPx
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        },
                ) {
                    bodyContent?.invoke()
                }
            }

            // 2: Persistent bottom-locked footer (FloatingNavPill + actions + Add/Close pill)
            Box(modifier = Modifier.fillMaxWidth()) {
                footerContent()
            }

            // 3: Optical rim overlay stroked on top of clipped body
            Box(modifier = Modifier.fillMaxWidth()) {
                shellRimOverlay()
            }
        },
    ) { measurables, constraints ->
        val rawP = morphProgress()
        val maxSheetH = if (constraints.hasBoundedHeight) {
            (constraints.maxHeight * fullHeightFraction).roundToInt().coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val width = constraints.maxWidth

        // Measure footer first so its exact height anchors container floor
        val footerPlaceable = measurables[2].measure(
            constraints.copy(minWidth = width, maxWidth = width, minHeight = 0),
        )
        val footerH = footerPlaceable.height
        val maxAllowedH = if (constraints.hasBoundedHeight) {
            constraints.maxHeight.coerceAtLeast(footerH)
        } else {
            Int.MAX_VALUE
        }

        val bodyConstraints = if (bodyContent != null) {
            val maxBodyH = if (maxSheetH == Constraints.Infinity) {
                Constraints.Infinity
            } else {
                maxSheetH.coerceAtLeast(footerH)
            }
            val minBodyH = if (isFullHeight && maxBodyH != Constraints.Infinity) maxBodyH else 0
            Constraints(
                minWidth = width,
                maxWidth = width,
                minHeight = minBodyH,
                maxHeight = maxBodyH,
            )
        } else {
            Constraints.fixed(width, 0)
        }
        val bodyPlaceable = measurables[1].measure(bodyConstraints)

        val measuredOpenH = maxOf(footerH, bodyPlaceable.height)
        val animOpenH = openHeightAnim.value
        val effectiveOpenH = when {
            bodyContent == null -> footerH
            !isExpanded && frozenCloseHeightPx > 0 -> frozenCloseHeightPx
            animOpenH > 1f -> animOpenH.roundToInt()
            else -> measuredOpenH
        }.coerceIn(footerH, maxAllowedH)

        if (isExpanded && effectiveOpenH > 0) {
            lastEffectiveOpenHeightPx = effectiveOpenH
        }

        val metrics = resolveBottomAnchoredMorphMetrics(
            rawProgress = rawP,
            footerHeightPx = footerH,
            openHeightPx = effectiveOpenH,
            closedCornerRadiusDp = closedCornerRadius,
            openCornerRadiusDp = openCornerRadius,
            maxPackTranslationPx = maxPackPx,
        )

        val containerH = metrics.containerHeightPx.coerceIn(footerH, maxAllowedH)
        Snapshot.withoutReadObservation {
            if (clipHolder.containerHeightPx != containerH) {
                clipHolder.containerHeightPx = containerH
            }
        }

        val exactBoxConstraints = Constraints.fixed(width, containerH)
        val bgPlaceable = measurables[0].measure(exactBoxConstraints)
        val rimPlaceable = measurables[3].measure(exactBoxConstraints)

        layout(width, containerH) {
            if (metrics.shellChromeAlpha > 0.001f) {
                bgPlaceable.placeWithLayer(0, 0) {
                    alpha = metrics.shellChromeAlpha
                }
            }

            if (bodyContent != null && (isExpanded || metrics.bodyAlpha > 0.001f)) {
                bodyPlaceable.place(0, 0)
            }

            footerPlaceable.place(0, metrics.footerOffsetYPx)

            if (metrics.shellChromeAlpha > 0.001f) {
                rimPlaceable.placeWithLayer(0, 0) {
                    alpha = metrics.shellChromeAlpha
                }
            }
        }
    }
}
