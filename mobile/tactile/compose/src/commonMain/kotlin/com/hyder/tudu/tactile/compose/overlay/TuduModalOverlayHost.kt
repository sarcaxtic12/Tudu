package com.hyder.tudu.tactile.compose.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.tactile.compose.glass.LocalLiquidGlassBackdropState
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import kotlin.math.roundToInt

private const val ANCHORED_DROPDOWN_ENTER_SCALE = 0.94f
private val ANCHORED_DROPDOWN_MARGIN_DP = 12.dp
private val ANCHORED_DROPDOWN_GAP_DP = 6.dp

internal data class TuduOverlayEntry(
    val id: Long,
    val onDismissRequest: () -> Unit,
    val content: @Composable () -> Unit,
    val dimBackdrop: Boolean = true,
    val anchorBoundsInRoot: Rect? = null,
)

internal data class AnchoredDropdownPlacement(
    val offset: IntOffset,
    val placedAbove: Boolean,
)

/**
 * Pure placement solver for anchored dropdowns: places directly below [anchorBounds],
 * automatically flips above if it would overflow the bottom of [viewportSize], and clamps
 * horizontally within [horizontalMarginPx].
 */
internal fun resolveAnchoredDropdownPosition(
    anchorBounds: Rect,
    popupSize: IntSize,
    viewportSize: IntSize,
    horizontalMarginPx: Int,
    verticalGapPx: Int = 0,
    verticalMarginPx: Int = horizontalMarginPx,
): AnchoredDropdownPlacement {
    val maxX = (viewportSize.width - popupSize.width - horizontalMarginPx)
        .coerceAtLeast(horizontalMarginPx)
    val x = anchorBounds.left.roundToInt().coerceIn(horizontalMarginPx, maxX)

    val maxBottom = viewportSize.height - verticalMarginPx
    val belowY = anchorBounds.bottom.roundToInt() + verticalGapPx
    val aboveY = anchorBounds.top.roundToInt() - verticalGapPx - popupSize.height

    val overflowsBottom = belowY + popupSize.height > maxBottom
    val fitsAbove = aboveY >= verticalMarginPx
    val spaceBelow = (maxBottom - belowY).coerceAtLeast(0)
    val spaceAbove = (anchorBounds.top.roundToInt() - verticalGapPx - verticalMarginPx).coerceAtLeast(0)
    val placeAbove = overflowsBottom && (fitsAbove || spaceAbove > spaceBelow)

    val maxY = (maxBottom - popupSize.height).coerceAtLeast(verticalMarginPx)
    val rawY = if (placeAbove) aboveY else belowY
    val y = rawY.coerceIn(verticalMarginPx, maxY)

    return AnchoredDropdownPlacement(
        offset = IntOffset(x, y),
        placedAbove = placeAbove,
    )
}

/**
 * Manages the stack of root-scoped modal and anchored dropdown overlays rendered as siblings
 * inside the main window (above [com.hyder.tudu.tactile.compose.glass.liquidGlassBackdrop]).
 */
@Stable
class TuduModalOverlayController {
    private val _entries = mutableStateListOf<TuduOverlayEntry>()
    private var nextId: Long = 1L

    internal val entries: List<TuduOverlayEntry>
        get() = _entries

    /**
     * True when any overlay (centered modal or anchored dropdown) is open.
     * Used for predictive back handling.
     */
    val hasActiveOverlay: Boolean by derivedStateOf { _entries.isNotEmpty() }

    /**
     * True only when at least one active overlay requests a dimmed/blurred root backdrop.
     * Lightweight anchored dropdowns (`dimBackdrop = false`) keep this false so their own
     * [com.hyder.tudu.tactile.compose.glass.liquidGlass] blurs directly over live content.
     */
    val hasDimmedOverlay: Boolean by derivedStateOf { _entries.any { it.dimBackdrop } }

    internal fun allocateId(): Long = nextId++

    internal fun upsert(entry: TuduOverlayEntry) {
        val index = _entries.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            if (_entries[index] != entry) {
                _entries[index] = entry
            }
        } else {
            _entries.add(entry)
        }
    }

    internal fun ensurePresent(entry: TuduOverlayEntry) {
        val index = _entries.indexOfFirst { it.id == entry.id }
        if (index < 0) {
            _entries.add(entry)
        } else if (_entries[index] != entry) {
            _entries[index] = entry
        }
    }

    internal fun remove(id: Long) {
        val index = _entries.indexOfFirst { it.id == id }
        if (index >= 0) {
            _entries.removeAt(index)
        }
    }

    fun dismissTop() {
        _entries.lastOrNull()?.onDismissRequest?.invoke()
    }
}

val LocalTuduModalOverlayHost = staticCompositionLocalOf<TuduModalOverlayController?> { null }

@Composable
fun rememberTuduModalOverlayController(): TuduModalOverlayController =
    remember { TuduModalOverlayController() }

/**
 * Root-scoped overlay host rendering dimmed modals and lightweight anchored dropdowns with
 * [com.hyder.tudu.tactile.compose.motion.TuduAnimationEngine.popups] physics and predictive back.
 */
@Composable
fun TuduModalOverlayHost(
    controller: TuduModalOverlayController,
    modifier: Modifier = Modifier,
) {
    val popups = LocalTuduAnimationEngine.current.popups
    val reducedMotion = LocalTactileReducedMotion.current
    val haptics = LocalTactileHaptics.current
    val density = LocalDensity.current

    val navBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = navBackState,
        isBackEnabled = controller.hasActiveOverlay,
        onBackCompleted = { controller.dismissTop() },
    )

    val entryCount = controller.entries.size
    val previousEntryCount = remember { mutableIntStateOf(entryCount) }
    val backdropState = LocalLiquidGlassBackdropState.current
    LaunchedEffect(entryCount, haptics, popups, backdropState) {
        if (entryCount > previousEntryCount.intValue) {
            backdropState?.notifyContentChanged()
            haptics.perform(popups.openHaptic)
        }
        previousEntryCount.intValue = entryCount
    }

    val modalEntries = controller.entries.filter { it.anchorBoundsInRoot == null }
    val anchoredEntries = controller.entries.filter { it.anchorBoundsInRoot != null }

    val scrimVisibleState = remember { MutableTransitionState(false) }
    scrimVisibleState.targetState = controller.hasDimmedOverlay

    val modalVisibleState = remember { MutableTransitionState(false) }
    modalVisibleState.targetState = modalEntries.isNotEmpty()

    var retainedModalEntries by remember { mutableStateOf<List<TuduOverlayEntry>>(emptyList()) }
    if (modalEntries.isNotEmpty()) {
        retainedModalEntries = modalEntries
    } else if (!modalVisibleState.currentState && !modalVisibleState.targetState && retainedModalEntries.isNotEmpty()) {
        retainedModalEntries = emptyList()
    }

    val anchoredVisibleState = remember { MutableTransitionState(false) }
    anchoredVisibleState.targetState = anchoredEntries.isNotEmpty()

    var retainedAnchoredEntries by remember { mutableStateOf<List<TuduOverlayEntry>>(emptyList()) }
    if (anchoredEntries.isNotEmpty()) {
        retainedAnchoredEntries = anchoredEntries
    } else if (!anchoredVisibleState.currentState && !anchoredVisibleState.targetState && retainedAnchoredEntries.isNotEmpty()) {
        retainedAnchoredEntries = emptyList()
    }

    val offsetYPx = with(density) { popups.enterOffsetYDp.dp.roundToPx() }
    val anchoredMarginPx = with(density) { ANCHORED_DROPDOWN_MARGIN_DP.roundToPx() }
    val anchoredGapPx = with(density) { ANCHORED_DROPDOWN_GAP_DP.roundToPx() }
    val scrimInteractionSource = remember { MutableInteractionSource() }
    val anchoredDismissInteractionSource = remember { MutableInteractionSource() }

    var hostOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                if (coordinates.isAttached) {
                    val origin = coordinates.positionInRoot()
                    if (hostOriginInRoot != origin) {
                        hostOriginInRoot = origin
                    }
                    if (hostSize != coordinates.size) {
                        hostSize = coordinates.size
                    }
                }
            },
    ) {
        // Dimmed scrim for centered modals / sheets (`dimBackdrop = true`)
        AnimatedVisibility(
            visibleState = scrimVisibleState,
            enter = fadeIn(
                animationSpec = popups.scrimAlphaSpring.toComposeSpec(reducedMotion),
            ),
            exit = fadeOut(
                animationSpec = popups.exitFadeSpring.toComposeSpec(reducedMotion),
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = scrimInteractionSource,
                        indication = null,
                        onClick = { controller.dismissTop() },
                    ),
            )
        }

        // Transparent dismiss surface when a non-dimmed centered modal is active
        if (modalEntries.isNotEmpty() && !controller.hasDimmedOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = scrimInteractionSource,
                        indication = null,
                        onClick = { controller.dismissTop() },
                    ),
            )
        }

        // Centered modal / sheet stack — flows smoothly up from / back down toward the nav bar
        AnimatedVisibility(
            visibleState = modalVisibleState,
            enter = fadeIn(
                animationSpec = popups.enterFadeSpring.toComposeSpec(reducedMotion),
            ) + scaleIn(
                animationSpec = popups.enterSpatialSpring.toComposeSpec(reducedMotion),
                initialScale = if (reducedMotion) 1f else 0.96f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) + slideInVertically(
                animationSpec = popups.enterSpatialSpring.toComposeSpec<IntOffset>(reducedMotion),
            ) { fullHeight -> if (reducedMotion) 0 else (fullHeight / 8).coerceAtLeast(offsetYPx) },
            exit = fadeOut(
                animationSpec = popups.exitFadeSpring.toComposeSpec(reducedMotion),
            ) + scaleOut(
                animationSpec = popups.exitSpatialSpring.toComposeSpec(reducedMotion),
                targetScale = if (reducedMotion) 1f else 0.96f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) + slideOutVertically(
                animationSpec = popups.exitSpatialSpring.toComposeSpec<IntOffset>(reducedMotion),
            ) { fullHeight -> if (reducedMotion) 0 else (fullHeight / 8).coerceAtLeast(offsetYPx) },
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                for (entry in retainedModalEntries) {
                    key(entry.id) {
                        entry.content()
                    }
                }
            }
        }

        // Transparent outside-tap catcher for anchored dropdowns (no dimming / no root blur)
        if (anchoredEntries.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = anchoredDismissInteractionSource,
                        indication = null,
                        onClick = { controller.dismissTop() },
                    ),
            )
        }

        // Anchored dropdown layer (positioned directly below/above anchor, clamped to 12.dp margins)
        for (entry in retainedAnchoredEntries) {
            val anchor = entry.anchorBoundsInRoot ?: continue
            key(entry.id) {
                val localAnchor = anchor.translate(-hostOriginInRoot.x, -hostOriginInRoot.y)
                val pivotY = if (hostSize.height > 0 && localAnchor.bottom > hostSize.height * 0.65f) {
                    1f
                } else {
                    0f
                }
                val contentInteractionSource = remember { MutableInteractionSource() }

                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        Box {
                            AnimatedVisibility(
                                visibleState = anchoredVisibleState,
                                enter = fadeIn(
                                    animationSpec = popups.enterFadeSpring.toComposeSpec(reducedMotion),
                                ) + scaleIn(
                                    animationSpec = popups.enterSpatialSpring.toComposeSpec(reducedMotion),
                                    initialScale = if (reducedMotion) 1f else ANCHORED_DROPDOWN_ENTER_SCALE,
                                    transformOrigin = TransformOrigin(0.5f, pivotY),
                                ),
                                exit = fadeOut(
                                    animationSpec = popups.exitFadeSpring.toComposeSpec(reducedMotion),
                                ) + scaleOut(
                                    animationSpec = popups.exitSpatialSpring.toComposeSpec(reducedMotion),
                                    targetScale = if (reducedMotion) 1f else ANCHORED_DROPDOWN_ENTER_SCALE,
                                    transformOrigin = TransformOrigin(0.5f, pivotY),
                                ),
                            ) {
                                Box(
                                    modifier = Modifier.clickable(
                                        interactionSource = contentInteractionSource,
                                        indication = null,
                                        onClick = {},
                                    ),
                                ) {
                                    entry.content()
                                }
                            }
                        }
                    },
                ) { measurables, constraints ->
                    val maxPopupWidth = (constraints.maxWidth - anchoredMarginPx * 2).coerceAtLeast(0)
                    val maxPopupHeight = (constraints.maxHeight - anchoredMarginPx * 2).coerceAtLeast(0)
                    val childConstraints = Constraints(
                        minWidth = 0,
                        maxWidth = maxPopupWidth,
                        minHeight = 0,
                        maxHeight = maxPopupHeight,
                    )
                    val placeable = measurables.first().measure(childConstraints)
                    val placement = resolveAnchoredDropdownPosition(
                        anchorBounds = localAnchor,
                        popupSize = IntSize(placeable.width, placeable.height),
                        viewportSize = IntSize(constraints.maxWidth, constraints.maxHeight),
                        horizontalMarginPx = anchoredMarginPx,
                        verticalGapPx = anchoredGapPx,
                        verticalMarginPx = anchoredMarginPx,
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(placement.offset)
                    }
                }
            }
        }
    }
}

/**
 * Registers modal/picker content into [LocalTuduModalOverlayHost] so it renders in the root
 * overlay layer above the live Liquid Glass backdrop.
 */
@Composable
fun TuduOverlayModal(
    onDismissRequest: () -> Unit,
    dimBackdrop: Boolean = true,
    content: @Composable () -> Unit,
) {
    val host = LocalTuduModalOverlayHost.current
    if (host == null) {
        content()
        return
    }

    val entryId = remember(host) { host.allocateId() }
    val currentOnDismiss = rememberUpdatedState(onDismissRequest)
    val currentContent = rememberUpdatedState(content)
    val entry = remember(host, entryId, dimBackdrop) {
        TuduOverlayEntry(
            id = entryId,
            onDismissRequest = { currentOnDismiss.value() },
            content = { currentContent.value() },
            dimBackdrop = dimBackdrop,
            anchorBoundsInRoot = null,
        )
    }

    SideEffect {
        host.ensurePresent(entry)
    }

    DisposableEffect(host, entryId) {
        host.upsert(entry)
        onDispose {
            host.remove(entryId)
        }
    }
}

/**
 * Registers a lightweight anchored dropdown menu into [LocalTuduModalOverlayHost] positioned
 * directly below [anchorBoundsInRoot] (automatically flipping above when near the bottom edge
 * and clamping horizontally within `12.dp` viewport margins).
 *
 * Does NOT dim or blur the full screen (`dimBackdrop = false`), allowing the dropdown's own
 * [com.hyder.tudu.tactile.compose.glass.liquidGlass] modifier to blur live content directly
 * behind the menu. Dismisses on outside tap or predictive back.
 */
@Composable
fun TuduAnchoredDropdownOverlay(
    anchorBoundsInRoot: Rect,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val host = LocalTuduModalOverlayHost.current
    if (host == null) {
        content()
        return
    }

    val entryId = remember(host) { host.allocateId() }
    val currentOnDismiss = rememberUpdatedState(onDismissRequest)
    val currentContent = rememberUpdatedState(content)
    val entry = remember(host, entryId, anchorBoundsInRoot) {
        TuduOverlayEntry(
            id = entryId,
            onDismissRequest = { currentOnDismiss.value() },
            content = { currentContent.value() },
            dimBackdrop = false,
            anchorBoundsInRoot = anchorBoundsInRoot,
        )
    }

    SideEffect {
        host.ensurePresent(entry)
    }

    DisposableEffect(host, entryId) {
        host.upsert(entry)
        onDispose {
            host.remove(entryId)
        }
    }
}
