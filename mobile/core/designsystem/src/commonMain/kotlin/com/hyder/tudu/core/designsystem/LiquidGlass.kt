package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Shared recorded backdrop layer populated by [Modifier.glassBackdropSource] on the root
 * scrolling content container so floating Liquid Glass chrome (nav bar, FAB, sheets) can sample
 * and genuinely blur content behind it without blurring foreground icons or labels.
 */
val LocalGlassBackdropLayer = staticCompositionLocalOf<GraphicsLayer?> { null }

/**
 * Records the decorated content into [layer] during the draw pass and replays it immediately,
 * making the pixels behind floating glass chrome available for real backdrop frosting.
 */
fun Modifier.glassBackdropSource(layer: GraphicsLayer): Modifier = this.drawWithContent {
    if (size.width >= 1f && size.height >= 1f) {
        layer.record {
            this@drawWithContent.drawContent()
        }
        drawLayer(layer)
    } else {
        drawContent()
    }
}

/**
 * Pure tint alpha resolution for Liquid Glass surfaces:
 * - Live backdrop blur active: translucent ~0.58 dark / ~0.66 light so frosted content shines through.
 * - Reduced transparency: high-opacity solid fallback (>= 0.96).
 * - Blur requested but unavailable (no backdrop layer or blur unsupported): clean 0.94 fallback.
 */
fun resolveLiquidGlassTintAlpha(
    baseAlpha: Float,
    isDark: Boolean,
    hasLiveBackdropBlur: Boolean,
    reducedTransparency: Boolean,
    supportsGlassBlur: Boolean,
    blurRequested: Boolean = false,
): Float = when {
    hasLiveBackdropBlur -> if (baseAlpha < 0.35f) {
        baseAlpha
    } else {
        if (isDark) 0.58f else 0.66f
    }
    reducedTransparency -> if (baseAlpha < 0.35f) {
        (baseAlpha + 0.16f).coerceAtMost(0.45f)
    } else {
        baseAlpha.coerceAtLeast(0.96f)
    }
    blurRequested -> if (baseAlpha < 0.35f) {
        (baseAlpha + 0.14f).coerceAtMost(0.42f)
    } else {
        0.94f
    }
    !supportsGlassBlur -> if (baseAlpha < 0.35f) {
        (baseAlpha + 0.14f).coerceAtMost(0.42f)
    } else {
        baseAlpha.coerceAtLeast(0.92f).coerceAtMost(0.96f)
    }
    else -> if (baseAlpha < 0.35f) {
        baseAlpha
    } else {
        baseAlpha.coerceAtLeast(0.84f)
    }
}

/**
 * Tactile spring presets for universal [TuduPill] and interactive chrome surfaces.
 */
enum class PillAnimationPreset(
    val pressedScale: Float,
) {
    POP(pressedScale = 0.93f),
    BOUNCE(pressedScale = 0.92f),
    SETTLE(pressedScale = 0.97f),
    ;

    fun springSpec(motion: AppMotionScheme): SpringSpec<Float> = when (this) {
        POP -> motion.spatialFast
        BOUNCE -> BounceSpring
        SETTLE -> motion.standardFast
    }

    fun resolveScaleSpec(motion: AppMotionScheme): AnimationSpec<Float> =
        motion.resolve(springSpec(motion))

    companion object {
        val BounceSpring: SpringSpec<Float> = spring(dampingRatio = 0.55f, stiffness = 700f)
    }
}

/**
 * Platform-agnostic haptic contract provided via [LocalTuduHaptics].
 * Defaults to a silent no-op on JVM/tests and can be bound to platform haptics in app shells.
 */
interface TuduHapticFeedback {
    fun lightTick() {}
    fun crispClick() {}
}

val LocalTuduHaptics = staticCompositionLocalOf<TuduHapticFeedback> {
    object : TuduHapticFeedback {}
}

/**
 * Flat matte 2D content surface with 1dp hairline border and zero drop shadow.
 */
@Composable
fun Modifier.matteSurface(
    shape: Shape = AppTheme.shapes.card,
    containerColor: Color = AppTheme.colors.bgSurfaceLow,
    borderColor: Color = AppTheme.colors.borderHairline,
    borderWidth: Dp = 1.dp,
): Modifier = this
    .clip(shape)
    .background(containerColor, shape)
    .border(borderWidth, borderColor, shape)

/**
 * Reusable Liquid Glass container that renders a genuine frosted-backdrop sibling layer behind
 * [content] when [LocalGlassBackdropLayer.current] is available, [supportsGlassBlur] is true,
 * [reducedTransparency] is false, and [blurRadius] > 0.dp.
 *
 * Content behind this surface is sampled from the root [GraphicsLayer], translated by
 * `(-rootX, -rootY)` inside a clipped sibling layer blurred with [BlurEffect], and overlaid with
 * a translucent tinted fill + diagonal frost sheen + crisp outer rim while keeping all foreground
 * icons and text inside [content] razor-sharp.
 */
@Composable
fun TuduFrostedGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = AppTheme.shapes.dockOuter,
    baseColor: Color = AppTheme.colors.glassDockBase,
    rimColor: Color = AppTheme.colors.borderGlassRim,
    borderWidth: Dp = 1.dp,
    blurRadius: Dp = AppTheme.spacing.dockGlassBlurRadius,
    isDark: Boolean = AppTheme.colors.isDark,
    reducedTransparency: Boolean = LocalReducedTransparency.current,
    supportsGlassBlur: Boolean = LocalSupportsGlassBlur.current,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdropLayer = LocalGlassBackdropLayer.current
    val density = LocalDensity.current
    val blurRequested = blurRadius > 0.dp
    val liveBlurActive = backdropLayer != null && supportsGlassBlur && !reducedTransparency && blurRequested

    // Stored in mutableFloatStateOf and read strictly inside Draw phase -> zero recompositions.
    val rootX = remember { mutableFloatStateOf(0f) }
    val rootY = remember { mutableFloatStateOf(0f) }

    val effectiveAlpha = resolveLiquidGlassTintAlpha(
        baseAlpha = baseColor.alpha,
        isDark = isDark,
        hasLiveBackdropBlur = liveBlurActive,
        reducedTransparency = reducedTransparency,
        supportsGlassBlur = supportsGlassBlur,
        blurRequested = blurRequested,
    )
    val resolvedTint = baseColor.copy(alpha = effectiveAlpha)

    val frostSheenMod = if (!reducedTransparency) {
        val sheenTopLeft = Color.White.copy(alpha = if (isDark) 0.05f else 0.24f)
        val sheenBottomRight = Color.White.copy(alpha = if (isDark) 0.015f else 0.07f)
        Modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(sheenTopLeft, Color.Transparent, sheenBottomRight),
            ),
            shape = shape,
        )
    } else {
        Modifier
    }

    val positionTrackMod = if (liveBlurActive) {
        Modifier.onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            if (rootX.floatValue != pos.x) rootX.floatValue = pos.x
            if (rootY.floatValue != pos.y) rootY.floatValue = pos.y
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(positionTrackMod)
            .clip(shape),
        contentAlignment = contentAlignment,
    ) {
        if (liveBlurActive && backdropLayer != null) {
            val blurPx = with(density) { blurRadius.toPx() }.coerceAtLeast(1f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    }
                    .drawBehind {
                        if (backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
                            translate(left = -rootX.floatValue, top = -rootY.floatValue) {
                                drawLayer(backdropLayer)
                            }
                        }
                    },
            )
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .background(resolvedTint, shape)
                .then(frostSheenMod),
        )

        content()

        if (borderWidth > 0.dp && rimColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(borderWidth, rimColor, shape),
            )
        }
    }
}

/**
 * Translucent frosted-glass backdrop paired with a subtle diagonal frost sheen and a crisp 1dp
 * lighter outer outline (zero top highlight line).
 * When [blurRadius] > 0.dp and [LocalGlassBackdropLayer.current] is present, samples and blurs
 * content behind the surface in an offscreen background [GraphicsLayer] so foreground children
 * remain razor-sharp.
 * Degrades cleanly under [reducedTransparency] and when backdrop blur is unavailable.
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape = AppTheme.shapes.dockOuter,
    baseColor: Color = AppTheme.colors.glassDockBase,
    rimColor: Color = AppTheme.colors.borderGlassRim,
    borderWidth: Dp = 1.dp,
    blurRadius: Dp = 0.dp,
    isDark: Boolean = AppTheme.colors.isDark,
    reducedTransparency: Boolean = LocalReducedTransparency.current,
    supportsGlassBlur: Boolean = LocalSupportsGlassBlur.current,
): Modifier {
    val backdropLayer = LocalGlassBackdropLayer.current
    val density = LocalDensity.current
    val blurRequested = blurRadius > 0.dp
    val liveBlurActive = backdropLayer != null && supportsGlassBlur && !reducedTransparency && blurRequested

    val effectiveAlpha = resolveLiquidGlassTintAlpha(
        baseAlpha = baseColor.alpha,
        isDark = isDark,
        hasLiveBackdropBlur = liveBlurActive,
        reducedTransparency = reducedTransparency,
        supportsGlassBlur = supportsGlassBlur,
        blurRequested = blurRequested,
    )
    val resolvedBase = baseColor.copy(alpha = effectiveAlpha)

    val liveBackdropMod = if (liveBlurActive && backdropLayer != null) {
        val rootX = remember { mutableFloatStateOf(0f) }
        val rootY = remember { mutableFloatStateOf(0f) }
        val blurredSliceLayer = rememberGraphicsLayer()
        val blurPx = with(density) { blurRadius.toPx() }.coerceAtLeast(1f)

        Modifier
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (rootX.floatValue != pos.x) rootX.floatValue = pos.x
                if (rootY.floatValue != pos.y) rootY.floatValue = pos.y
            }
            .drawBehind {
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                if (w > 0 && h > 0 && backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
                    blurredSliceLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    blurredSliceLayer.record(size = IntSize(w, h)) {
                        translate(left = -rootX.floatValue, top = -rootY.floatValue) {
                            drawLayer(backdropLayer)
                        }
                    }
                    drawLayer(blurredSliceLayer)
                }
            }
    } else {
        Modifier
    }

    val frostSheenMod = if (!reducedTransparency) {
        val sheenTopLeft = Color.White.copy(alpha = if (isDark) 0.04f else 0.22f)
        val sheenBottomRight = Color.White.copy(alpha = if (isDark) 0.01f else 0.06f)
        Modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(sheenTopLeft, Color.Transparent, sheenBottomRight),
            ),
            shape = shape,
        )
    } else {
        Modifier
    }

    return this
        .clip(shape)
        .then(liveBackdropMod)
        .background(resolvedBase, shape)
        .then(frostSheenMod)
        .border(borderWidth, rimColor, shape)
}

/**
 * Tactile pill motion physics ([PillAnimationPreset]) + 8% ink-wash strictly deferred to
 * Layout/Draw phases via [graphicsLayer] and [drawWithCache].
 */
fun Modifier.pillMotionFeedback(
    interactionSource: InteractionSource,
    preset: PillAnimationPreset = PillAnimationPreset.SETTLE,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
): Modifier = composed {
    if (!enabled) return@composed this

    val isPressed by interactionSource.collectIsPressedAsState()
    val motion = AppTheme.motion
    val inkColor = if (AppTheme.colors.isDark) Color.White else Color.Black

    val scaleSpec = when (preset) {
        PillAnimationPreset.BOUNCE -> if (isPressed) {
            motion.resolve(motion.standardFast)
        } else {
            preset.resolveScaleSpec(motion)
        }
        else -> preset.resolveScaleSpec(motion)
    }

    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) preset.pressedScale else 1f,
        animationSpec = scaleSpec,
        label = "pillMotionScale",
    )
    val inkAlphaState = animateFloatAsState(
        targetValue = if (isPressed) 0.08f else 0f,
        animationSpec = motion.resolve(motion.effectsFast),
        label = "pillMotionInk",
    )

    this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            onDrawWithContent {
                drawContent()
                val alpha = inkAlphaState.value
                if (alpha > 0.001f) {
                    drawOutline(outline = outline, color = inkColor.copy(alpha = alpha))
                }
            }
        }
}

/**
 * Compatibility delegate to [pillMotionFeedback] for existing callers.
 */
fun Modifier.pillPressFeedback(
    interactionSource: InteractionSource,
    pressedScale: Float = PillAnimationPreset.SETTLE.pressedScale,
): Modifier {
    val preset = when {
        pressedScale <= PillAnimationPreset.BOUNCE.pressedScale -> PillAnimationPreset.BOUNCE
        pressedScale <= PillAnimationPreset.POP.pressedScale -> PillAnimationPreset.POP
        else -> PillAnimationPreset.SETTLE
    }
    return pillMotionFeedback(
        interactionSource = interactionSource,
        preset = preset,
    )
}
