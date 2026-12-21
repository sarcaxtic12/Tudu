package com.hyder.tudu.tactile.compose.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.haptics.NoOpTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import com.hyder.tudu.tactile.tokens.SpringTokenSpec
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlinx.coroutines.launch

val LocalTactileReducedMotion = staticCompositionLocalOf { false }

val LocalTactileHaptics = staticCompositionLocalOf<TactileHapticsEngine> { NoOpTactileHapticsEngine }

@Immutable
data class ButtonMotionConfig(
    val pressedScale: Float = 0.96f,
    val pressGlowAlpha: Float = 0.10f,
    val releaseSpring: SpringTokenSpec = TactileTokens.Spring.spatialExpressiveFast,
    val glowSpring: SpringTokenSpec = TactileTokens.Spring.effectsFast,
    val pressHaptic: HapticToken = HapticToken.PRESS_GLASS,
)

@Immutable
data class PageMotionConfig(
    val contentFadeSpring: SpringTokenSpec = TactileTokens.Spring.effectsDefault,
    val navLensSpring: SpringTokenSpec = TactileTokens.Spring.spatialExpressiveDefault,
    val maxLiquidStretchX: Float = 1.06f,
    val tabChangeHaptic: HapticToken = HapticToken.DETENT_TICK,
)

@Immutable
data class PopupMotionConfig(
    val enterScaleFrom: Float = 0.92f,
    val enterOffsetYDp: Float = 16f,
    val enterSpatialSpring: SpringTokenSpec = TactileTokens.Spring.spatialExpressiveDefault,
    val exitSpatialSpring: SpringTokenSpec = TactileTokens.Spring.spatialStandardDefault,
    val enterFadeSpring: SpringTokenSpec = TactileTokens.Spring.effectsDefault,
    val exitFadeSpring: SpringTokenSpec = TactileTokens.Spring.effectsFast,
    val scrimAlphaSpring: SpringTokenSpec = TactileTokens.Spring.effectsDefault,
    val openHaptic: HapticToken = HapticToken.DETENT_TICK,
)

@Immutable
data class DockComposerMotionConfig(
    val expandSpring: SpringTokenSpec = TactileTokens.Spring.spatialExpressiveDefault,
    val collapseSpring: SpringTokenSpec = TactileTokens.Spring.spatialStandardDefault,
    val fadeSpring: SpringTokenSpec = TactileTokens.Spring.effectsFast,
    val detentHaptic: HapticToken = HapticToken.DETENT_TICK,
    val boundaryHaptic: HapticToken = HapticToken.BOUNDARY_SOFT,
)

@Immutable
data class CalendarMotionConfig(
    val monthSlideSpring: SpringTokenSpec = TactileTokens.Spring.spatialStandardDefault,
    val monthFadeSpring: SpringTokenSpec = TactileTokens.Spring.effectsFast,
    val monthEnterScale: Float = 0.97f,
    val daySelectionSpring: SpringTokenSpec = TactileTokens.Spring.spatialExpressiveFast,
    val selectHaptic: HapticToken = HapticToken.DETENT_TICK,
)

@Immutable
data class ListMotionConfig(
    val entryStaggerMs: Int = 30,
    val maxStaggeredItems: Int = 5,
    val unifiedExitDurationMs: Int = 150,
    val placementSpring: SpringTokenSpec = TactileTokens.Spring.spatialStandardDefault,
)

@Immutable
data class NumericMotionConfig(
    val rollSpatialSpring: SpringTokenSpec = TactileTokens.Spring.spatialStandardFast,
    val rollFadeSpring: SpringTokenSpec = TactileTokens.Spring.effectsFast,
)

@Immutable
data class FeedbackMotionConfig(
    val bannerSlideSpring: SpringTokenSpec = TactileTokens.Spring.spatialStandardFast,
    val shakeSpring: SpringTokenSpec = TactileTokens.Spring.spatialExpressiveFast,
    val shakeCycles: Int = 3,
    val shakeAmplitudeDp: Float = 6f,
    val loadingSuppressionDelayMs: Long = 1000L,
    val errorHaptic: HapticToken = HapticToken.REJECT_ERROR,
)

@Immutable
data class TuduAnimationEngine(
    val buttons: ButtonMotionConfig = ButtonMotionConfig(),
    val pages: PageMotionConfig = PageMotionConfig(),
    val popups: PopupMotionConfig = PopupMotionConfig(),
    val dockComposer: DockComposerMotionConfig = DockComposerMotionConfig(),
    val calendar: CalendarMotionConfig = CalendarMotionConfig(),
    val lists: ListMotionConfig = ListMotionConfig(),
    val numeric: NumericMotionConfig = NumericMotionConfig(),
    val feedback: FeedbackMotionConfig = FeedbackMotionConfig(),
) {
    companion object {
        val Default: TuduAnimationEngine = TuduAnimationEngine()
    }
}

fun <T> SpringTokenSpec.toComposeSpec(
    reducedMotion: Boolean,
    visibilityThreshold: T? = null,
): FiniteAnimationSpec<T> = if (reducedMotion) {
    snap()
} else {
    spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness,
        visibilityThreshold = visibilityThreshold,
    )
}

val LocalTuduAnimationEngine = staticCompositionLocalOf { TuduAnimationEngine.Default }

/**
 * Phase-deferred tactile press modifier.
 * Collects [PressInteraction] without recomposing and reads animated scale exclusively
 * inside [Modifier.graphicsLayer].
 */
fun Modifier.tactilePress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    emitHaptic: Boolean = true,
): Modifier = composed {
    val config = LocalTuduAnimationEngine.current.buttons
    val reducedMotion = LocalTactileReducedMotion.current
    val haptics = LocalTactileHaptics.current
    val scale = remember { Animatable(1f) }

    LaunchedEffect(interactionSource, enabled, config, reducedMotion, emitHaptic, haptics) {
        if (!enabled) {
            if (scale.value != 1f) {
                scale.snapTo(1f)
            }
            return@LaunchedEffect
        }

        var activePresses = 0
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    activePresses += 1
                    if (activePresses == 1) {
                        if (emitHaptic) {
                            haptics.perform(config.pressHaptic)
                        }
                        launch {
                            scale.animateTo(
                                targetValue = config.pressedScale,
                                animationSpec = config.glowSpring.toComposeSpec(reducedMotion),
                            )
                        }
                    }
                }

                is PressInteraction.Release,
                is PressInteraction.Cancel,
                -> {
                    activePresses = (activePresses - 1).coerceAtLeast(0)
                    if (activePresses == 0) {
                        launch {
                            scale.animateTo(
                                targetValue = 1f,
                                animationSpec = config.releaseSpring.toComposeSpec(reducedMotion),
                            )
                        }
                    }
                }
            }
        }
    }

    this.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Discrete directional numeric roll with tabular figures (`tnum`) enforced.
 *
 * @param numericDirection > 0 rolls upward (incrementing), < 0 rolls downward (decrementing), 0 crossfades.
 */
@Composable
fun TuduRollingNumberText(
    value: String,
    numericDirection: Int = 0,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val config = LocalTuduAnimationEngine.current.numeric
    val reducedMotion = LocalTactileReducedMotion.current
    val tabularStyle = remember(style, color) {
        style.copy(
            color = color,
            fontFeatureSettings = "tnum",
        )
    }

    AnimatedContent(
        targetState = value,
        modifier = modifier,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(animationSpec = snap()) togetherWith fadeOut(animationSpec = snap())
            } else {
                val spatialSpec = config.rollSpatialSpring.toComposeSpec<IntOffset>(reducedMotion = false)
                val fadeSpec = config.rollFadeSpring.toComposeSpec<Float>(reducedMotion = false)
                val contentTransform = when {
                    numericDirection > 0 -> {
                        (slideInVertically(spatialSpec) { height -> height / 2 } + fadeIn(fadeSpec)) togetherWith
                            (slideOutVertically(spatialSpec) { height -> -height / 2 } + fadeOut(fadeSpec))
                    }

                    numericDirection < 0 -> {
                        (slideInVertically(spatialSpec) { height -> -height / 2 } + fadeIn(fadeSpec)) togetherWith
                            (slideOutVertically(spatialSpec) { height -> height / 2 } + fadeOut(fadeSpec))
                    }

                    else -> {
                        fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec)
                    }
                }
                contentTransform.using(SizeTransform(clip = true))
            }
        },
        label = "TuduRollingNumberText",
    ) { targetText ->
        BasicText(
            text = targetText,
            style = tabularStyle,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 3-cycle horizontal validation shake deferred strictly to [Modifier.graphicsLayer].
 * Completely skipped when [LocalTactileReducedMotion] is true.
 */
fun Modifier.tactileValidationShake(triggerKey: Int): Modifier = composed {
    val config = LocalTuduAnimationEngine.current.feedback
    val reducedMotion = LocalTactileReducedMotion.current
    val haptics = LocalTactileHaptics.current
    val density = LocalDensity.current
    val translationXAnim = remember { Animatable(0f) }
    val lastHandledKey = remember { mutableIntStateOf(triggerKey) }

    LaunchedEffect(triggerKey, reducedMotion, config, density, haptics) {
        if (triggerKey <= 0 || triggerKey == lastHandledKey.intValue) {
            return@LaunchedEffect
        }
        lastHandledKey.intValue = triggerKey

        if (reducedMotion) {
            if (translationXAnim.value != 0f) {
                translationXAnim.snapTo(0f)
            }
            return@LaunchedEffect
        }

        haptics.perform(config.errorHaptic)

        val baseAmplitudePx = with(density) { config.shakeAmplitudeDp.dp.toPx() }
        val cycles = config.shakeCycles.coerceAtLeast(1)
        val springSpec = config.shakeSpring.toComposeSpec<Float>(reducedMotion = false)

        for (cycle in 0 until cycles) {
            val decay = 1f - (cycle.toFloat() / (cycles + 1).toFloat())
            val amplitude = baseAmplitudePx * decay
            translationXAnim.animateTo(-amplitude, animationSpec = springSpec)
            translationXAnim.animateTo(amplitude, animationSpec = springSpec)
        }
        translationXAnim.animateTo(0f, animationSpec = springSpec)
    }

    this.graphicsLayer {
        translationX = translationXAnim.value
    }
}
