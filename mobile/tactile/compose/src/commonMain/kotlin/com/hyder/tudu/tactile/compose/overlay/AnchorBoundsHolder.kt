package com.hyder.tudu.tactile.compose.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Zero-recomposition anchor bounds tracker for dropdowns, help popovers, and anchored menus.
 *
 * Unlike `mutableStateOf(Rect.Zero)` updated inside `Modifier.onGloballyPositioned`, this holder
 * stores a plain [LayoutCoordinates] reference without touching Compose Snapshot state. Scrolling
 * a form with 6+ dropdowns causes **zero** recompositions; exact root bounds are resolved on demand
 * via [resolveBoundsInRoot] only when the user actually taps to open the menu.
 */
@Stable
class AnchorBoundsHolder {
    internal var coordinates: LayoutCoordinates? = null
    internal var lastValidBounds: Rect = Rect.Zero

    /**
     * Resolves the anchor's current bounds in root coordinates on demand (safe to call from click
     * handlers or when an anchored overlay opens).
     */
    fun resolveBoundsInRoot(): Rect {
        val coords = coordinates
        if (coords != null && coords.isAttached) {
            val fresh = coords.boundsInRoot()
            if (fresh != Rect.Zero) {
                lastValidBounds = fresh
                return fresh
            }
        }
        return lastValidBounds
    }
}

@Composable
fun rememberAnchorBoundsHolder(): AnchorBoundsHolder = remember { AnchorBoundsHolder() }

/**
 * Attaches a lightweight `Modifier.Node` ([GlobalPositionAwareModifierNode]) that tracks the node's
 * [LayoutCoordinates] inside [holder] with zero Snapshot state writes and zero recomposition cost
 * during scrolling or layout animations.
 */
fun Modifier.trackAnchorBounds(holder: AnchorBoundsHolder): Modifier =
    this.then(TrackAnchorBoundsElement(holder))

private class TrackAnchorBoundsElement(
    private val holder: AnchorBoundsHolder,
) : ModifierNodeElement<TrackAnchorBoundsNode>() {
    override fun create(): TrackAnchorBoundsNode = TrackAnchorBoundsNode(holder)

    override fun update(node: TrackAnchorBoundsNode) {
        node.holder = holder
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "trackAnchorBounds"
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is TrackAnchorBoundsElement && holder === other.holder)

    override fun hashCode(): Int = holder.hashCode()
}

private class TrackAnchorBoundsNode(
    var holder: AnchorBoundsHolder,
) : Modifier.Node(), GlobalPositionAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            holder.coordinates = coordinates
        }
    }

    override fun onDetach() {
        holder.coordinates = null
    }
}
