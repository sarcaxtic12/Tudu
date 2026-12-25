package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.LiquidGlassRimProfile
import com.hyder.tudu.tactile.compose.glass.LocalGlassClarity
import com.hyder.tudu.tactile.compose.glass.LocalGlassRenderTier
import com.hyder.tudu.tactile.compose.glass.LocalLiquidGlassBackdropState
import com.hyder.tudu.tactile.compose.glass.liquidGlass
import com.hyder.tudu.tactile.compose.glass.resolveGlassScrimAlpha
import com.hyder.tudu.tactile.compose.motion.tactilePress
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.haptics.NoOpTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import com.hyder.tudu.tactile.tokens.SpringTokenSpec
import com.hyder.tudu.tactile.tokens.TactileTokens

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
    val apcaFloor = resolveGlassScrimAlpha(
        isDarkTheme = isDark,
        clarity = if (reducedTransparency) GlassClarity.SOLID else clarity,
        tier = effectiveTier,
        hasDarkBackdropBleed = hasDarkBackdropBleed,
    )
    return if (!hasLiveBackdropBlur && !blurRequested) {
        maxOf(apcaFloor, baseAlpha.coerceIn(0f, 1f))
    } else {
        apcaFloor
    }
}

/**
 * Tactile spring presets for universal [TuduPill] and interactive chrome surfaces.
 * Bound to [TactileTokens.Spring] and [com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine].
 */
enum class PillAnimationPreset(
    val pressedScale: Float,
    val releaseToken: SpringTokenSpec,
) {
    POP(
        pressedScale = 0.93f,
        releaseToken = TactileTokens.Spring.spatialExpressiveFast,
    ),
    BOUNCE(
        pressedScale = 0.92f,
        releaseToken = TactileTokens.Spring.spatialExpressiveFast,
    ),
    SETTLE(
        pressedScale = 0.97f,
        releaseToken = TactileTokens.Spring.spatialStandardFast,
    ),
    ;

    fun springSpec(motion: AppMotionScheme): SpringSpec<Float> = when (this) {
        POP, BOUNCE -> motion.spatialFast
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
 * Universal Frosted Liquid Glass container powered by `:tactile:compose`'s [Modifier.liquidGlass].
 */
@Composable
fun TuduFrostedGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = AppTheme.shapes.dockOuter,
    baseColor: Color = AppTheme.colors.glassDockBase,
    rimColor: Color = AppTheme.colors.borderGlassRim,
    borderWidth: Dp = 1.dp,
    blurRadius: Dp = AppTheme.spacing.dockGlassBlurRadius,
    rimProfile: LiquidGlassRimProfile = LiquidGlassRimProfile.SMOOTH,
    cornerRadius: Dp = TactileTokens.RadiusDp.dockOuter.dp,
    activeMotionProgress: () -> Float = { 0f },
    opaque: Boolean = false,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val isDark = AppTheme.colors.isDark
    val effectiveClarity = if (opaque) GlassClarity.SOLID else LocalGlassClarity.current
    val effectiveTier = if (opaque) GlassRenderTier.STATIC_MATTE else LocalGlassRenderTier.current
    CompositionLocalProvider(
        LocalGlassClarity provides effectiveClarity,
        LocalGlassRenderTier provides effectiveTier,
    ) {
        Box(
            modifier = modifier.liquidGlassSurface(
                shape = shape,
                baseColor = baseColor,
                rimColor = rimColor,
                borderWidth = borderWidth,
                blurRadius = if (opaque) 0.dp else blurRadius,
                isDark = isDark,
                rimProfile = rimProfile,
                cornerRadius = cornerRadius,
                activeMotionProgress = activeMotionProgress,
                opaque = opaque,
            ),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}

/**
 * Translucent Liquid Glass modifier built on `:tactile:compose`'s `Modifier.Node` [Modifier.liquidGlass].
 * Applies live backdrop blur + AGSL rim refraction when [LocalLiquidGlassBackdropState] is available
 * and [blurRadius] > 0.dp, enforces APCA-calibrated scrim opacity via [resolveGlassScrimAlpha], and
 * degrades cleanly to a crisp matte fill + rim otherwise.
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
    opaque: Boolean = false,
): Modifier {
    val resolvedBackdrop = LocalLiquidGlassBackdropState.current
    val clarity = if (opaque || reducedTransparency) GlassClarity.SOLID else LocalGlassClarity.current
    val currentTier = LocalGlassRenderTier.current
    val effectiveTier = if (opaque || reducedTransparency || !supportsGlassBlur || clarity == GlassClarity.SOLID) {
        GlassRenderTier.STATIC_MATTE
    } else {
        currentTier
    }
    val liveBlurActive = !opaque &&
        resolvedBackdrop != null &&
        effectiveTier != GlassRenderTier.STATIC_MATTE &&
        blurRadius > 0.dp

    if (liveBlurActive) {
        return this.liquidGlass(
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
    }

    if (!enabled) {
        return this
    }

    val effectiveAlpha = if (opaque) {
        1f
    } else {
        resolveLiquidGlassTintAlpha(
            baseAlpha = baseColor.alpha,
            isDark = isDark,
            hasLiveBackdropBlur = false,
            reducedTransparency = reducedTransparency,
            supportsGlassBlur = supportsGlassBlur,
            blurRequested = blurRadius > 0.dp,
            clarity = clarity,
        )
    }
    val resolvedBase = baseColor.copy(alpha = effectiveAlpha)

    val rimMod = if (borderWidth > 0.dp && rimColor != Color.Transparent) {
        Modifier.border(borderWidth, rimColor, shape)
    } else {
        Modifier
    }

    return this
        .clip(shape)
        .background(resolvedBase, shape)
        .then(rimMod)
}

/**
 * Zero-`Modifier.composed` tactile pill motion physics ([PillAnimationPreset]) + ink-wash,
 * delegating directly to `:tactile:compose`'s `Modifier.Node` [Modifier.tactilePress].
 */
@Composable
fun Modifier.pillMotionFeedback(
    interactionSource: InteractionSource,
    preset: PillAnimationPreset = PillAnimationPreset.SETTLE,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
): Modifier {
    val inkColor = if (AppTheme.colors.isDark) Color.White else Color.Black
    return this.tactilePress(
        interactionSource = interactionSource,
        enabled = enabled,
        emitHaptic = false,
        pressedScaleOverride = preset.pressedScale,
        releaseSpringOverride = preset.releaseToken,
        inkShape = shape,
        inkColor = inkColor,
    )
}
