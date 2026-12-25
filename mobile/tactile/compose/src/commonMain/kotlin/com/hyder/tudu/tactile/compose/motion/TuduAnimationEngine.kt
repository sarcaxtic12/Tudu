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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.haptics.NoOpTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import com.hyder.tudu.tactile.tokens.SpringTokenSpec
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlinx.coroutines.Job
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
    val sizeSpring: SpringTokenSpec = SpringTokenSpec(
        dampingRatio = 1.0f,
        stiffness = TactileTokens.Spring.spatialStandardDefault.stiffness,
    ),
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
 * Phase-deferred `Modifier.Node` tactile press modifier (zero `Modifier.composed`).
 * Collects [PressInteraction] without recomposing and reads animated scale + optional ink wash
 * exclusively inside the GraphicsLayer / Draw phases.
 */
fun Modifier.tactilePress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    emitHaptic: Boolean = true,
    pressedScaleOverride: Float? = null,
    releaseSpringOverride: SpringTokenSpec? = null,
    inkShape: Shape? = null,
    inkColor: Color = Color.Unspecified,
): Modifier = this.then(
    TactilePressElement(
        interactionSource = interactionSource,
        enabled = enabled,
        emitHaptic = emitHaptic,
        pressedScaleOverride = pressedScaleOverride,
        releaseSpringOverride = releaseSpringOverride,
        inkShape = inkShape,
        inkColor = inkColor,
    ),
)

private class TactilePressElement(
    private val interactionSource: InteractionSource,
    private val enabled: Boolean,
    private val emitHaptic: Boolean,
    private val pressedScaleOverride: Float?,
    private val releaseSpringOverride: SpringTokenSpec?,
    private val inkShape: Shape?,
    private val inkColor: Color,
) : ModifierNodeElement<TactilePressNode>() {
    override fun create(): TactilePressNode = TactilePressNode(
        interactionSource = interactionSource,
        enabled = enabled,
        emitHaptic = emitHaptic,
        pressedScaleOverride = pressedScaleOverride,
        releaseSpringOverride = releaseSpringOverride,
        inkShape = inkShape,
        inkColor = inkColor,
    )

    override fun update(node: TactilePressNode) {
        val needsRestart = node.interactionSource != interactionSource || node.enabled != enabled
        node.interactionSource = interactionSource
        node.enabled = enabled
        node.emitHaptic = emitHaptic
        node.pressedScaleOverride = pressedScaleOverride
        node.releaseSpringOverride = releaseSpringOverride
        node.inkShape = inkShape
        node.inkColor = inkColor
        if (needsRestart) {
            node.restartCollection()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tactilePress"
        properties["enabled"] = enabled
        properties["emitHaptic"] = emitHaptic
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TactilePressElement) return false
        return interactionSource == other.interactionSource &&
            enabled == other.enabled &&
            emitHaptic == other.emitHaptic &&
            pressedScaleOverride == other.pressedScaleOverride &&
            releaseSpringOverride == other.releaseSpringOverride &&
            inkShape == other.inkShape &&
            inkColor == other.inkColor
    }

    override fun hashCode(): Int {
        var result = interactionSource.hashCode()
        result = 31 * result + enabled.hashCode()
        result = 31 * result + emitHaptic.hashCode()
        result = 31 * result + (pressedScaleOverride?.hashCode() ?: 0)
        result = 31 * result + (releaseSpringOverride?.hashCode() ?: 0)
        result = 31 * result + (inkShape?.hashCode() ?: 0)
        result = 31 * result + inkColor.hashCode()
        return result
    }
}

private class TactilePressNode(
    var interactionSource: InteractionSource,
    var enabled: Boolean,
    var emitHaptic: Boolean,
    var pressedScaleOverride: Float?,
    var releaseSpringOverride: SpringTokenSpec?,
    var inkShape: Shape?,
    var inkColor: Color,
) : Modifier.Node(), LayoutModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean = false

    private val scale = Animatable(1f)
    private val inkAlpha = Animatable(0f)
    private var collectJob: Job? = null

    private var cachedShape: Shape? = null
    private var cachedSize: Size = Size.Unspecified
    private var cachedDirection: LayoutDirection? = null
    private var cachedDensity: Float = -1f
    private var cachedOutline: Outline? = null

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        val s = scale.value
        scaleX = s
        scaleY = s
    }

    override fun onAttach() {
        restartCollection()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
    }

    fun restartCollection() {
        collectJob?.cancel()
        collectJob = null
        if (!isAttached) return
        if (!enabled) {
            collectJob = coroutineScope.launch {
                if (scale.value != 1f) scale.snapTo(1f)
                if (inkAlpha.value != 0f) inkAlpha.snapTo(0f)
            }
            return
        }
        val activeSource = interactionSource
        collectJob = coroutineScope.launch {
            if (scale.value != 1f) scale.snapTo(1f)
            if (inkAlpha.value != 0f) inkAlpha.snapTo(0f)
            var activePresses = 0
            activeSource.interactions.collect { interaction ->
                if (!isAttached) return@collect
                val config = currentValueOf(LocalTuduAnimationEngine).buttons
                val reducedMotion = currentValueOf(LocalTactileReducedMotion)
                val haptics = currentValueOf(LocalTactileHaptics)
                val targetPressedScale = pressedScaleOverride ?: config.pressedScale
                val releaseSpec = (releaseSpringOverride ?: config.releaseSpring).toComposeSpec<Float>(reducedMotion)
                val glowSpec = config.glowSpring.toComposeSpec<Float>(reducedMotion)
                when (interaction) {
                    is PressInteraction.Press -> {
                        activePresses += 1
                        if (activePresses == 1) {
                            if (emitHaptic) {
                                haptics.perform(config.pressHaptic)
                            }
                            launch {
                                scale.animateTo(
                                    targetValue = targetPressedScale,
                                    animationSpec = glowSpec,
                                )
                            }
                            if (inkShape != null && inkColor != Color.Unspecified) {
                                launch {
                                    inkAlpha.animateTo(
                                        targetValue = config.pressGlowAlpha,
                                        animationSpec = glowSpec,
                                    )
                                }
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
                                    animationSpec = releaseSpec,
                                )
                            }
                            if (inkAlpha.value > 0f || inkAlpha.targetValue > 0f) {
                                launch {
                                    inkAlpha.animateTo(
                                        targetValue = 0f,
                                        animationSpec = glowSpec,
                                    )
                                }
                            }
                        }
                    }
                }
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

    override fun ContentDrawScope.draw() {
        drawContent()
        val shape = inkShape ?: return
        if (inkColor == Color.Unspecified) return
        val alpha = inkAlpha.value
        if (alpha <= 0.001f) return
        val outline = if (
            cachedOutline != null &&
            cachedShape == shape &&
            cachedSize == size &&
            cachedDirection == layoutDirection &&
            cachedDensity == density
        ) {
            cachedOutline!!
        } else {
            shape.createOutline(size, layoutDirection, this).also {
                cachedShape = shape
                cachedSize = size
                cachedDirection = layoutDirection
                cachedDensity = density
                cachedOutline = it
            }
        }
        drawOutline(outline = outline, color = inkColor.copy(alpha = alpha))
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
 * 3-cycle horizontal validation shake implemented via `Modifier.Node` (zero `Modifier.composed`)
 * and deferred strictly to the GraphicsLayer phase. Completely skipped when
 * [LocalTactileReducedMotion] is true.
 */
fun Modifier.tactileValidationShake(triggerKey: Int): Modifier = this.then(
    TactileValidationShakeElement(triggerKey = triggerKey),
)

private class TactileValidationShakeElement(
    private val triggerKey: Int,
) : ModifierNodeElement<TactileValidationShakeNode>() {
    override fun create(): TactileValidationShakeNode = TactileValidationShakeNode(
        initialTriggerKey = triggerKey,
    )

    override fun update(node: TactileValidationShakeNode) {
        node.onTriggerKeyUpdated(triggerKey)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tactileValidationShake"
        properties["triggerKey"] = triggerKey
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TactileValidationShakeElement) return false
        return triggerKey == other.triggerKey
    }

    override fun hashCode(): Int = triggerKey.hashCode()
}

private class TactileValidationShakeNode(
    initialTriggerKey: Int,
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean = false

    private val translationXAnim = Animatable(0f)
    private var lastHandledKey: Int = initialTriggerKey
    private var shakeJob: Job? = null

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        translationX = translationXAnim.value
    }

    override fun onAttach() {
        if (translationXAnim.value != 0f) {
            shakeJob?.cancel()
            shakeJob = coroutineScope.launch {
                translationXAnim.snapTo(0f)
            }
        }
    }

    override fun onDetach() {
        shakeJob?.cancel()
        shakeJob = null
    }

    fun onTriggerKeyUpdated(triggerKey: Int) {
        if (triggerKey <= 0 || triggerKey == lastHandledKey) return
        lastHandledKey = triggerKey
        if (!isAttached) return

        val config = currentValueOf(LocalTuduAnimationEngine).feedback
        val reducedMotion = currentValueOf(LocalTactileReducedMotion)
        val haptics = currentValueOf(LocalTactileHaptics)
        val density = currentValueOf(LocalDensity)

        shakeJob?.cancel()
        shakeJob = coroutineScope.launch {
            if (reducedMotion) {
                if (translationXAnim.value != 0f) {
                    translationXAnim.snapTo(0f)
                }
                return@launch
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
