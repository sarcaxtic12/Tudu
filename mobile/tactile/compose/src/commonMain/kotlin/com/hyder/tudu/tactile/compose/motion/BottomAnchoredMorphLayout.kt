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
import androidx.compose.ui.unit.Dp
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

private class MorphFrameStateHolder {
    var containerHeightPx: Int = 0
    var bodyScaleX: Float = 1f
    var bodyScaleY: Float = 1f
    var bodyTranslationYPx: Float = 0f
    var bodyAlpha: Float = 0f
}

private fun morphSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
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

    val bodyScaleX = 0.96f + 0.04f * p
    val bodyScaleY = 0.96f + 0.04f * p
    val bodyTranslationY = (1f - p) * maxPackTranslationPx.coerceAtLeast(0f)
    val bodyAlpha = morphSmoothstep(0.14f, 0.82f, p)
    val shellChromeAlpha = morphSmoothstep(0.02f, 0.36f, p)
    val cornerRadius = closedCornerRadiusDp + (openCornerRadiusDp - closedCornerRadiusDp) * p

    return BottomAnchoredMorphMetrics(
        clampedProgress = p,
        containerHeightPx = containerH,
        footerOffsetYPx = footerOffsetY,
        bodyScaleX = bodyScaleX,
        bodyScaleY = bodyScaleY,
        bodyTranslationYPx = bodyTranslationY,
        bodyAlpha = bodyAlpha,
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
): DockFooterLayoutMetrics {
    val p = morphProgress.coerceIn(0f, 1f)
    val safeTotalW = totalWidthPx.coerceAtLeast(0)
    val safeNavW = navWidthPx.coerceAtLeast(0)
    val safeFabW = fabWidthPx.coerceAtLeast(0)
    val safeActionW = actionWidthPx.coerceAtLeast(0)
    val safeSubmitW = submitWidthPx.coerceAtLeast(0)
    val inset = openHorizontalInsetPx.coerceAtLeast(0)

    val restNavX: Float
    val restFabX: Float
    if (showRestingFab && safeFabW > 0) {
        val restClusterW = safeNavW + restingGapPx + safeFabW
        restNavX = ((safeTotalW - restClusterW) * 0.5f).coerceAtLeast(0f)
        restFabX = restNavX + safeNavW + restingGapPx
    } else {
        restNavX = ((safeTotalW - safeNavW) * 0.5f).coerceAtLeast(0f)
        restFabX = (restNavX + safeNavW + restingGapPx)
            .coerceAtMost((safeTotalW - safeFabW).coerceAtLeast(0).toFloat())
    }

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
    val fabAlpha = if (showRestingFab) 1f else morphSmoothstep(0.15f, 0.75f, p)
    val fabScale = if (showRestingFab) 1f else (0.76f + 0.24f * fabAlpha)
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
 * - Zero vertical jump on open, Basic <-> Advanced resize, or close: [footerContent] is always
 *   placed at `y = containerHeightPx - footerHeightPx` while the container sits bottom-aligned.
 * - Single unified spring progression (`morphProgress: 0f <-> 1f`) compresses and packs
 *   [bodyContent] downward strictly inside the shrinking `(width x containerHeightPx)` [shellShape]
 *   clip contour without ever clipping [footerContent] at rest.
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
    shellBackground: @Composable () -> Unit,
    shellRimOverlay: @Composable () -> Unit,
    bodyContent: (@Composable () -> Unit)?,
    footerContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val reducedMotion = LocalTactileReducedMotion.current
    val scope = rememberCoroutineScope()
    val maxPackPx = with(density) { maxPackTranslation.toPx() }
    val resizeSpec: FiniteAnimationSpec<Float> = if (reducedMotion) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 520f)
    }

    val openHeightAnim = remember { Animatable(0f) }
    val frameHolder = remember { MorphFrameStateHolder() }
    var openHeightInitialized by remember { mutableStateOf(false) }
    var lastEffectiveOpenHeightPx by remember { mutableIntStateOf(0) }
    var frozenCloseHeightPx by remember { mutableIntStateOf(0) }
    var wasExpanded by remember { mutableStateOf(isExpanded) }

    if (isExpanded && !wasExpanded) {
        // Opening (or reversing mid-close): unfreeze close height so new body drives target height.
        frozenCloseHeightPx = 0
        wasExpanded = true
    } else if (!isExpanded && wasExpanded) {
        // Closing: freeze exact pixel height at the instant of close so compression is strictly monotonic.
        val snapshotH = when {
            openHeightAnim.value > 1f -> openHeightAnim.value.roundToInt()
            lastEffectiveOpenHeightPx > 0 -> lastEffectiveOpenHeightPx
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

            // 1: Stationary clip host sized to bodyContent, clipping draw output strictly to
            // the shrinking (width x containerHeightPx) shellShape so body packs down inside
            // the glass shell without overflowing below the footer or reflowing text.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        val clipH = frameHolder.containerHeightPx.toFloat()
                        if (clipH <= 1f || size.width <= 1f || frameHolder.bodyAlpha <= 0.001f) {
                            return@drawWithContent
                        }
                        val clipOutline = shellShape.createOutline(
                            size = Size(size.width, clipH),
                            layoutDirection = layoutDirection,
                            density = this,
                        )
                        val clip = when (clipOutline) {
                            is Outline.Generic -> clipOutline.path
                            is Outline.Rounded -> Path().apply { addRoundRect(clipOutline.roundRect) }
                            is Outline.Rectangle -> Path().apply { addRect(clipOutline.rect) }
                        }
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
                            alpha = frameHolder.bodyAlpha
                            scaleX = frameHolder.bodyScaleX
                            scaleY = frameHolder.bodyScaleY
                            translationY = frameHolder.bodyTranslationYPx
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
        }.coerceAtLeast(footerH)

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

        frameHolder.containerHeightPx = metrics.containerHeightPx
        frameHolder.bodyScaleX = metrics.bodyScaleX
        frameHolder.bodyScaleY = metrics.bodyScaleY
        frameHolder.bodyTranslationYPx = metrics.bodyTranslationYPx
        frameHolder.bodyAlpha = metrics.bodyAlpha

        val containerH = metrics.containerHeightPx
        val exactBoxConstraints = Constraints.fixed(width, containerH)
        val bgPlaceable = measurables[0].measure(exactBoxConstraints)
        val rimPlaceable = measurables[3].measure(exactBoxConstraints)

        layout(width, containerH) {
            if (metrics.shellChromeAlpha > 0.001f) {
                bgPlaceable.placeWithLayer(0, 0) {
                    alpha = metrics.shellChromeAlpha
                }
            }

            if (bodyContent != null && metrics.bodyAlpha > 0.001f) {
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
