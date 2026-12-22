package com.hyder.tudu.tactile.compose.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

internal fun shouldPublishBackdropDrawVersion(
    fromContentTick: Long,
    lastRecordedContentVersion: Long,
    currentContentCount: Long,
): Boolean {
    val alreadyNotified = fromContentTick > 0L &&
        fromContentTick != lastRecordedContentVersion &&
        currentContentCount == fromContentTick
    return !alreadyNotified
}

/**
 * Holds a root-level [GraphicsLayer] capturing live backdrop content for sibling
 * [Modifier.liquidGlass] surfaces without invalidating Composition.
 */
@Stable
class LiquidGlassBackdropState(
    val layer: GraphicsLayer,
) {
    private var rawDrawCount: Long = 0L
    private var rawContentCount: Long = 0L
    internal var lastRecordedContentVersion: Long = -1L

    /**
     * Draw-phase invalidation counter for sibling glass surfaces.
     * Must ONLY be read inside Draw scopes (`drawWithContent`), never inside Composition or Layout.
     */
    internal var drawVersion: Long by mutableLongStateOf(0L)
        private set

    /**
     * Draw-phase invalidation counter for the backdrop capture itself.
     * Updated via [notifyContentChanged] when nested scrollable layers (`LazyColumn`, `HorizontalPager`)
     * scroll without invalidating their ancestor draw scope directly.
     */
    internal var contentVersion: Long by mutableLongStateOf(0L)
        private set

    /**
     * Root-coordinate origin of the backdrop container. Updated in `onGloballyPositioned` and
     * MUST only be read inside Draw scopes (`drawWithContent`) to avoid Composition/Layout churn.
     */
    var backdropOriginInRoot: Offset by mutableStateOf(Offset.Zero)
        internal set

    internal fun updateOriginInRoot(origin: Offset) {
        Snapshot.withoutReadObservation {
            if (backdropOriginInRoot != origin) {
                backdropOriginInRoot = origin
            }
        }
    }

    internal fun notifyDrawn(fromContentTick: Long) {
        val shouldPublish = shouldPublishBackdropDrawVersion(
            fromContentTick = fromContentTick,
            lastRecordedContentVersion = lastRecordedContentVersion,
            currentContentCount = rawContentCount,
        )
        lastRecordedContentVersion = fromContentTick
        if (!shouldPublish) return
        val next = ++rawDrawCount
        Snapshot.withoutReadObservation {
            drawVersion = next
        }
    }

    /**
     * Triggers a Draw-phase backdrop recapture and glass slice refresh when nested scrollable
     * children (`LazyColumn`, `HorizontalPager`) move inside separate render layers.
     */
    fun notifyContentChanged() {
        val nextContent = ++rawContentCount
        val nextDraw = ++rawDrawCount
        Snapshot.withoutReadObservation {
            contentVersion = nextContent
            drawVersion = nextDraw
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
 *
 * Pass an opaque [canvasColor] (such as the active theme's `bgCanvas`) so the recorded
 * backdrop [GraphicsLayer] always contains 100% opaque pixels behind content and never
 * leaks unblurred pixels through transparent gaps.
 */
fun Modifier.liquidGlassBackdrop(
    state: LiquidGlassBackdropState,
    canvasColor: Color = Color.Transparent,
): Modifier = this
    .onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) {
            state.updateOriginInRoot(coordinates.positionInRoot())
        }
    }
    .drawWithContent {
        // Draw-phase read only: subscribes backdrop capture to nested scroll invalidations.
        val contentTick = state.contentVersion
        if (size.width <= 0f || size.height <= 0f || contentTick < 0L) {
            drawContent()
            return@drawWithContent
        }
        val recorded = runCatching {
            state.layer.record {
                if (canvasColor.alpha > 0f) {
                    drawRect(color = canvasColor)
                }
                this@drawWithContent.drawContent()
            }
            state.notifyDrawn(fromContentTick = contentTick)
            drawLayer(state.layer)
        }.isSuccess
        if (!recorded) {
            drawContent()
        }
    }
