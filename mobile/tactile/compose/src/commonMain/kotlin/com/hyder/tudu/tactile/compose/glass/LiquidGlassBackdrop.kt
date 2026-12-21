package com.hyder.tudu.tactile.compose.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/**
 * Holds a root-level [GraphicsLayer] capturing live backdrop content for sibling
 * [Modifier.liquidGlass] surfaces without invalidating Composition.
 */
@Stable
class LiquidGlassBackdropState(
    val layer: GraphicsLayer,
) {
    private var rawDrawCount: Long = 0L

    /**
     * Draw-phase invalidation counter. Must ONLY be read inside Draw scopes (`drawWithContent`),
     * never inside Composition or Layout phases.
     */
    internal var drawVersion: Long by mutableLongStateOf(0L)
        private set

    internal fun notifyDrawn() {
        val next = ++rawDrawCount
        Snapshot.withoutReadObservation {
            drawVersion = next
        }
    }
}

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

val LocalLiquidGlassBackdropState = staticCompositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Records the decorated root content into [state.layer] during the Draw phase and
 * publishes a Draw-only invalidation tick for sibling liquid glass overlays.
 */
fun Modifier.liquidGlassBackdrop(state: LiquidGlassBackdropState): Modifier =
    this.drawWithContent {
        if (size.width <= 0f || size.height <= 0f) {
            drawContent()
            return@drawWithContent
        }
        state.layer.record {
            this@drawWithContent.drawContent()
        }
        state.notifyDrawn()
        drawLayer(state.layer)
    }
