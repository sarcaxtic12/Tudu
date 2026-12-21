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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec

internal data class TuduOverlayEntry(
    val id: Long,
    val onDismissRequest: () -> Unit,
    val content: @Composable () -> Unit,
)

/**
 * Manages the stack of root-scoped modal overlays rendered as siblings inside the main window
 * (above [com.hyder.tudu.tactile.compose.glass.liquidGlassBackdrop]).
 */
@Stable
class TuduModalOverlayController {
    private val _entries = mutableStateListOf<TuduOverlayEntry>()
    private var nextId: Long = 1L

    internal val entries: List<TuduOverlayEntry>
        get() = _entries

    val hasActiveOverlay: Boolean by derivedStateOf { _entries.isNotEmpty() }

    internal fun allocateId(): Long = nextId++

    internal fun upsert(entry: TuduOverlayEntry) {
        val index = _entries.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            _entries[index] = entry
        } else {
            _entries.add(entry)
        }
    }

    internal fun ensurePresent(entry: TuduOverlayEntry) {
        if (_entries.none { it.id == entry.id }) {
            _entries.add(entry)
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
 * Root-scoped modal overlay host rendering scrim + active overlay stack with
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
    LaunchedEffect(entryCount, haptics, popups) {
        if (entryCount > previousEntryCount.intValue) {
            haptics.perform(popups.openHaptic)
        }
        previousEntryCount.intValue = entryCount
    }

    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = controller.hasActiveOverlay

    var retainedEntries by remember { mutableStateOf<List<TuduOverlayEntry>>(emptyList()) }
    if (controller.entries.isNotEmpty()) {
        retainedEntries = controller.entries.toList()
    } else if (!visibleState.currentState && !visibleState.targetState && retainedEntries.isNotEmpty()) {
        retainedEntries = emptyList()
    }

    val offsetYPx = with(density) { popups.enterOffsetYDp.dp.roundToPx() }
    val scrimInteractionSource = remember { MutableInteractionSource() }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visibleState = visibleState,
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

        AnimatedVisibility(
            visibleState = visibleState,
            enter = fadeIn(
                animationSpec = popups.enterFadeSpring.toComposeSpec(reducedMotion),
            ) + scaleIn(
                animationSpec = popups.enterSpatialSpring.toComposeSpec(reducedMotion),
                initialScale = if (reducedMotion) 1f else popups.enterScaleFrom,
            ) + slideInVertically(
                animationSpec = popups.enterSpatialSpring.toComposeSpec<IntOffset>(reducedMotion),
            ) { if (reducedMotion) 0 else offsetYPx },
            exit = fadeOut(
                animationSpec = popups.exitFadeSpring.toComposeSpec(reducedMotion),
            ) + scaleOut(
                animationSpec = popups.exitSpatialSpring.toComposeSpec(reducedMotion),
                targetScale = if (reducedMotion) 1f else popups.enterScaleFrom,
            ) + slideOutVertically(
                animationSpec = popups.exitSpatialSpring.toComposeSpec<IntOffset>(reducedMotion),
            ) { if (reducedMotion) 0 else offsetYPx },
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                for (entry in retainedEntries) {
                    key(entry.id) {
                        entry.content()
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
    val entry = remember(host, entryId) {
        TuduOverlayEntry(
            id = entryId,
            onDismissRequest = { currentOnDismiss.value() },
            content = { currentContent.value() },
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
