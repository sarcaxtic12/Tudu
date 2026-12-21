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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.LiquidGlassBackdropState
import com.hyder.tudu.tactile.compose.glass.LiquidGlassRimProfile
import com.hyder.tudu.tactile.compose.glass.LocalGlassClarity
import com.hyder.tudu.tactile.compose.glass.LocalGlassRenderTier
import com.hyder.tudu.tactile.compose.glass.LocalLiquidGlassBackdropState
import com.hyder.tudu.tactile.compose.glass.liquidGlass
import com.hyder.tudu.tactile.compose.glass.resolveGlassScrimAlpha
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.haptics.NoOpTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import com.hyder.tudu.tactile.tokens.TactileTokens

/**
 * Legacy compatibility local for recorded backdrop [GraphicsLayer].
 * Prefer [LocalLiquidGlassBackdropState] and [com.hyder.tudu.tactile.compose.glass.liquidGlassBackdrop].
 */
val LocalGlassBackdropLayer = staticCompositionLocalOf<GraphicsLayer?> { null }

/**
 * Legacy compatibility modifier recording content into [layer] during the draw pass.
 * Prefer [com.hyder.tudu.tactile.compose.glass.liquidGlassBackdrop].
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
 * Pure APCA-verified tint alpha resolution for Liquid Glass surfaces backed by [resolveGlassScrimAlpha]:
 * - Light Porcelain: >= 0.82 regular / 0.86 adaptive / 0.90 tinted / 0.98 solid.
 * - Dark Charcoal: 0.68 regular / 0.82 tinted / 0.98 solid.
 */
fun resolveLiquidGlassTintAlpha(
    baseAlpha: Float,
    isDark: Boolean,
    hasLiveBackdropBlur: Boolean,
    reducedTransparency: Boolean,
    supportsGlassBlur: Boolean,
    blurRequested: Boolean = false,
    clarity: GlassClarity = GlassClarity.REGULAR,
    hasDarkBackdropBleed: Boolean = false,
): Float {
    if (baseAlpha < 0.35f) {
        return when {
            reducedTransparency -> (baseAlpha + 0.16f).coerceAtMost(0.45f)
            !supportsGlassBlur || (blurRequested && !hasLiveBackdropBlur) ->
                (baseAlpha + 0.14f).coerceAtMost(0.42f)
            else -> baseAlpha
        }
    }

    val effectiveTier = when {
        reducedTransparency || !supportsGlassBlur || clarity == GlassClarity.SOLID -> GlassRenderTier.STATIC_MATTE
        blurRequested && !hasLiveBackdropBlur -> GlassRenderTier.STATIC_MATTE
        else -> GlassRenderTier.HIGH
    }
    return resolveGlassScrimAlpha(
        isDarkTheme = isDark,
        clarity = if (reducedTransparency) GlassClarity.SOLID else clarity,
        tier = effectiveTier,
        hasDarkBackdropBleed = hasDarkBackdropBleed,
    )
}

/**
 * Tactile spring presets for universal [TuduPill] and interactive chrome surfaces.
 * Bound to [TactileTokens.Spring] and [LocalTuduAnimationEngine.current.buttons].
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
        BOUNCE -> spring(
            dampingRatio = TactileTokens.Spring.spatialExpressiveFast.dampingRatio,
            stiffness = TactileTokens.Spring.spatialExpressiveFast.stiffness,
        )
        SETTLE -> motion.standardFast
    }

    fun resolveScaleSpec(motion: AppMotionScheme): AnimationSpec<Float> =
        motion.resolve(springSpec(motion))
}

/**
 * Platform-agnostic haptic contract provided via [LocalTuduHaptics].
 * Defaults to a silent no-op on JVM/tests and bridges to [TactileHapticsEngine] when present.
 */
interface TuduHapticFeedback {
    fun lightTick() {}
    fun crispClick() {}
}

val LocalTuduHaptics = staticCompositionLocalOf<TuduHapticFeedback> {
    object : TuduHapticFeedback {}
}

/**
 * Emits a semantic [HapticToken] via [tactile] when bound, falling back to [legacy] only when
 * [tactile] is [NoOpTactileHapticsEngine] so shells never double-fire haptics.
 */
internal fun performTactileOrLegacyHaptic(
    tactile: TactileHapticsEngine,
    legacy: TuduHapticFeedback,
    token: HapticToken,
) {
    if (tactile !== NoOpTactileHapticsEngine) {
        tactile.perform(token)
    } else {
        when (token) {
            HapticToken.PRESS_GLASS,
            HapticToken.SCRUB_MICRO,
            HapticToken.BOUNDARY_SOFT,
            -> legacy.lightTick()
            HapticToken.DETENT_TICK,
            HapticToken.THRESHOLD_ARM,
            HapticToken.CONFIRM_CALM,
            HapticToken.TIMER_ZERO,
            HapticToken.REJECT_ERROR,
            -> legacy.crispClick()
        }
    }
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
 * Reusable Liquid Glass container built on `:tactile:compose`'s [Modifier.liquidGlass].
 * Samples [LocalLiquidGlassBackdropState] (with automatic fallback to legacy [LocalGlassBackdropLayer]),
 * honors [LocalGlassRenderTier] and [LocalGlassClarity], enforces APCA-verified scrim opacity via
 * [resolveGlassScrimAlpha], and degrades cleanly under [reducedTransparency] or unsupported blur.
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
    rimProfile: LiquidGlassRimProfile = LiquidGlassRimProfile.SMOOTH,
    cornerRadius: Dp = TactileTokens.RadiusDp.dockOuter.dp,
    activeMotionProgress: () -> Float = { 0f },
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val clarity = LocalGlassClarity.current
    val currentTier = LocalGlassRenderTier.current
    val effectiveTier = if (reducedTransparency || !supportsGlassBlur || clarity == GlassClarity.SOLID) {
        GlassRenderTier.STATIC_MATTE
    } else {
        currentTier
    }
    val effectiveClarity = if (reducedTransparency) GlassClarity.SOLID else clarity

    CompositionLocalProvider(
        LocalGlassRenderTier provides effectiveTier,
        LocalGlassClarity provides effectiveClarity,
    ) {
        Box(
            modifier = modifier.liquidGlassSurface(
                shape = shape,
                baseColor = baseColor,
                rimColor = rimColor,
                borderWidth = borderWidth,
                blurRadius = blurRadius,
                isDark = isDark,
                reducedTransparency = reducedTransparency,
                supportsGlassBlur = supportsGlassBlur,
                rimProfile = rimProfile,
                cornerRadius = cornerRadius,
                activeMotionProgress = activeMotionProgress,
                enabled = enabled,
            ),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}

/**
 * Translucent Liquid Glass modifier built on `:tactile:compose`'s [Modifier.liquidGlass].
 * Applies live backdrop blur + AGSL rim refraction when [LocalLiquidGlassBackdropState] (or legacy
 * [LocalGlassBackdropLayer]) is available and [blurRadius] > 0.dp, enforces APCA-calibrated scrim
 * opacity via [resolveGlassScrimAlpha], and degrades cleanly to a crisp matte fill + rim otherwise.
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
    rimProfile: LiquidGlassRimProfile = LiquidGlassRimProfile.SMOOTH,
    cornerRadius: Dp = TactileTokens.RadiusDp.card.dp,
    activeMotionProgress: () -> Float = { 0f },
    enabled: Boolean = true,
): Modifier {
    val backdropState = LocalLiquidGlassBackdropState.current
    val legacyBackdropLayer = LocalGlassBackdropLayer.current
    val resolvedBackdrop = backdropState ?: remember(legacyBackdropLayer) {
        legacyBackdropLayer?.let { LiquidGlassBackdropState(it) }
    }
    val clarity = if (reducedTransparency) GlassClarity.SOLID else LocalGlassClarity.current
    val currentTier = LocalGlassRenderTier.current
    val effectiveTier = if (reducedTransparency || !supportsGlassBlur || clarity == GlassClarity.SOLID) {
        GlassRenderTier.STATIC_MATTE
    } else {
        currentTier
    }
    val liveBlurActive = resolvedBackdrop != null &&
        effectiveTier != GlassRenderTier.STATIC_MATTE &&
        blurRadius > 0.dp

    if (!enabled || liveBlurActive) {
        val glassMod = this.liquidGlass(
            shape = shape,
            tintColor = baseColor,
            borderColor = rimColor,
            blurRadius = blurRadius,
            rimProfile = rimProfile,
            cornerRadius = cornerRadius,
            isDarkTheme = isDark,
            borderWidth = borderWidth,
            activeMotionProgress = activeMotionProgress,
            backdropState = resolvedBackdrop,
            enabled = enabled,
        )
        return if (enabled) glassMod.clip(shape) else glassMod
    }

    val effectiveAlpha = resolveLiquidGlassTintAlpha(
        baseAlpha = baseColor.alpha,
        isDark = isDark,
        hasLiveBackdropBlur = false,
        reducedTransparency = reducedTransparency,
        supportsGlassBlur = supportsGlassBlur,
        blurRequested = blurRadius > 0.dp,
        clarity = clarity,
    )
    val resolvedBase = baseColor.copy(alpha = effectiveAlpha)

    val frostSheenMod = if (!reducedTransparency && effectiveTier != GlassRenderTier.STATIC_MATTE) {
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

    val rimMod = if (borderWidth > 0.dp && rimColor != Color.Transparent) {
        val rimHighlight = if (isDark) {
            Color.White.copy(alpha = (rimColor.alpha * 0.30f).coerceIn(0.08f, 0.32f))
        } else {
            Color.White.copy(alpha = (rimColor.alpha * 0.75f).coerceIn(0.24f, 0.82f))
        }
        val rimMid = rimColor.copy(alpha = (rimColor.alpha * 0.72f).coerceIn(0.20f, 0.85f))
        val rimBounce = rimColor.copy(alpha = (rimColor.alpha * 0.90f).coerceIn(0.24f, 0.92f))
        Modifier.border(
            width = borderWidth,
            brush = Brush.linearGradient(colors = listOf(rimHighlight, rimMid, rimBounce)),
            shape = shape,
        )
    } else {
        Modifier
    }

    return this
        .clip(shape)
        .background(resolvedBase, shape)
        .then(frostSheenMod)
        .then(rimMod)
}

/**
 * Tactile pill motion physics ([PillAnimationPreset]) + ink-wash strictly deferred to
 * Layout/Draw phases via [graphicsLayer] and [drawWithCache], driven by [LocalTuduAnimationEngine].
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
    val buttonsConfig = LocalTuduAnimationEngine.current.buttons
    val reducedMotion = LocalTactileReducedMotion.current || motion.reducedMotion
    val inkColor = if (AppTheme.colors.isDark) Color.White else Color.Black

    val scaleSpec: AnimationSpec<Float> = when (preset) {
        PillAnimationPreset.BOUNCE -> if (isPressed) {
            buttonsConfig.glowSpring.toComposeSpec(reducedMotion)
        } else {
            buttonsConfig.releaseSpring.toComposeSpec(reducedMotion)
        }
        PillAnimationPreset.POP -> buttonsConfig.releaseSpring.toComposeSpec(reducedMotion)
        PillAnimationPreset.SETTLE -> motion.resolve(motion.standardFast)
    }

    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) preset.pressedScale else 1f,
        animationSpec = scaleSpec,
        label = "pillMotionScale",
    )
    val inkAlphaState = animateFloatAsState(
        targetValue = if (isPressed) buttonsConfig.pressGlowAlpha else 0f,
        animationSpec = buttonsConfig.glowSpring.toComposeSpec(reducedMotion),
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
