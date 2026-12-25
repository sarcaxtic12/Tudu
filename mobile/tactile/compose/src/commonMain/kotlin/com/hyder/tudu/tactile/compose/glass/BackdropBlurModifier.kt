package com.hyder.tudu.tactile.compose.glass

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import kotlin.math.abs

/**
 * Draw-phase cache for root viewport and floating dock modal backdrop [RenderEffect] instances so
 * opening/closing modals or scrolling never allocates redundant platform blur effects.
 */
class CachedBackdropBlurHolder(
    private val edgeTreatmentClamp: Boolean,
) {
    private var lastBlurPx: Float = -1f
    private var cachedEffect: RenderEffect? = null

    fun get(blurPx: Float): RenderEffect? {
        if (blurPx <= 0.5f) {
            if (lastBlurPx != 0f) {
                lastBlurPx = 0f
                cachedEffect = null
            }
            return null
        }
        val existing = cachedEffect
        if (existing != null && abs(lastBlurPx - blurPx) < 0.5f) {
            return existing
        }
        lastBlurPx = blurPx
        val created = createPlatformBlurRenderEffect(
            blurRadiusPx = blurPx,
            edgeTreatmentClamp = edgeTreatmentClamp,
        )
        cachedEffect = created
        return created
    }
}

/**
 * Engine-level draw-phase modal backdrop blur modifier driven by [LocalTuduAnimationEngine.current.popups]
 * and [LocalGlassRenderTier]. Wrap this OUTSIDE [Modifier.liquidGlassBackdrop] so modal blur never
 * double-blurs recorded glass slices and never recomposes screen roots during transitions.
 */
@Composable
fun Modifier.liquidGlassBackdropBlur(
    active: Boolean,
    blurRadius: Dp,
    enabled: Boolean = true,
    edgeTreatmentClamp: Boolean = true,
): Modifier {
    val tier = LocalGlassRenderTier.current
    val reducedMotion = LocalTactileReducedMotion.current
    val animEngine = LocalTuduAnimationEngine.current
    val blurRadiusState = animateDpAsState(
        targetValue = if (active && enabled) blurRadius else 0.dp,
        animationSpec = animEngine.popups.scrimAlphaSpring.toComposeSpec(reducedMotion),
        label = if (edgeTreatmentClamp) "viewportBackdropBlur" else "dockBackdropBlur",
    )
    val blurCache = remember(edgeTreatmentClamp) {
        CachedBackdropBlurHolder(edgeTreatmentClamp = edgeTreatmentClamp)
    }
    return this.graphicsLayer {
        val blurPx = resolveAdaptiveGlassBlurRadiusPx(
            requestedBlurDp = blurRadiusState.value.value,
            density = density,
            tier = tier,
        )
        renderEffect = blurCache.get(blurPx)
    }
}

/**
 * Creates a remembered [NestedScrollConnection] that notifies [this] [LiquidGlassBackdropState]
 * whenever nested scrollable children move while [isBlocked] is `false`.
 */
@Composable
fun LiquidGlassBackdropState.rememberScrollNotifier(
    isBlocked: Boolean,
): NestedScrollConnection {
    val blockedState by rememberUpdatedState(isBlocked)
    return remember(this) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed != Offset.Zero && !blockedState) {
                    notifyContentChanged()
                }
                return Offset.Zero
            }
        }
    }
}
