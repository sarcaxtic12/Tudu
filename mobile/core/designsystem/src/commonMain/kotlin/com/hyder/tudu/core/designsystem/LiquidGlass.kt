package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
 * Translucent frosted-glass backdrop paired with a subtle diagonal frost sheen and a crisp 1dp
 * lighter outer outline (zero top highlight line).
 * Degrades cleanly under [reducedTransparency] and when backdrop blur is unavailable.
 * Uses state-safe [background] + [border] so Dark <-> Light polarity switches redraw immediately
 * with zero stale cache.
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape = AppTheme.shapes.dockOuter,
    baseColor: Color = AppTheme.colors.glassDockBase,
    rimColor: Color = AppTheme.colors.borderGlassRim,
    borderWidth: Dp = 1.dp,
    isDark: Boolean = AppTheme.colors.isDark,
    reducedTransparency: Boolean = LocalReducedTransparency.current,
    supportsGlassBlur: Boolean = LocalSupportsGlassBlur.current,
): Modifier {
    val effectiveAlpha = when {
        reducedTransparency -> if (baseColor.alpha < 0.35f) {
            (baseColor.alpha + 0.16f).coerceAtMost(0.45f)
        } else {
            baseColor.alpha.coerceAtLeast(0.96f)
        }
        !supportsGlassBlur -> if (baseColor.alpha < 0.35f) {
            (baseColor.alpha + 0.14f).coerceAtMost(0.42f)
        } else {
            baseColor.alpha.coerceAtLeast(0.92f).coerceAtMost(0.96f)
        }
        else -> if (baseColor.alpha < 0.35f) {
            baseColor.alpha
        } else {
            baseColor.alpha.coerceAtLeast(0.84f)
        }
    }
    val resolvedBase = baseColor.copy(alpha = effectiveAlpha)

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
