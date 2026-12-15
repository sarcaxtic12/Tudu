package com.hyder.tudu.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState

enum class TuduTab(
    val label: String,
    val glyph: TuduIconGlyph,
) {
    TASKS("Tasks", TuduIconGlyph.TASKS),
    FOCUS("Focus", TuduIconGlyph.FOCUS),
    SPEND("Spend", TuduIconGlyph.SPEND),
}

enum class DockDetent {
    COLLAPSED,
    HALF,
    FULL,
}

@Immutable
data class ActiveTimerMiniBarState(
    val blockTitle: String,
    val formattedTime: String,
    val progressFraction: Float,
    val isOvertime: Boolean = false,
    val isPaused: Boolean = false,
)

/**
 * NestedScrollConnection that collapses the quick-add contextual strip during fast
 * downward scrolling and restores it on upward scrolling.
 */
@Stable
class DockScrollCollapseState(
    private val collapseThresholdPx: Float = 28f,
    private val expandThresholdPx: Float = -18f,
) {
    var isQuickTrayCollapsed by mutableStateOf(false)
        private set

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy < -collapseThresholdPx && !isQuickTrayCollapsed) {
                isQuickTrayCollapsed = true
            } else if (dy > -expandThresholdPx && isQuickTrayCollapsed) {
                isQuickTrayCollapsed = false
            }
            return Offset.Zero
        }
    }

    fun expand() {
        isQuickTrayCollapsed = false
    }
}

@Composable
fun rememberDockScrollCollapseState(): DockScrollCollapseState = remember {
    DockScrollCollapseState()
}

/**
 * Unified bottom-anchored concentric Liquid Glass dock seated flush into the bottom safe area.
 * - Zero detached hovering gap: glass container extends cleanly through navigationBarsPadding.
 * - Lower 3-tab pill-in-a-pill navigation lens (60dp height, 6dp padding, R_outer=30dp, R_inner=24dp).
 * - Concentric contextual trays hugging the top edge (supports stacked Active Timer Mini-Bar +
 *   Quick-Add strip on Tab 1 with fast-scroll collapse).
 * - Smooth interruptible pull-up detents (D0/D1/D2) with hyperbolic overdrag resistance and
 *   NavigationBackHandler predictive back collapse.
 * - All animated offsets/scales/alphas are read strictly inside Layout/Draw phases.
 */
@Composable
fun ConcentricLiquidGlassDock(
    selectedTab: TuduTab,
    onSelectTab: (TuduTab) -> Unit,
    modifier: Modifier = Modifier,
    detent: DockDetent = DockDetent.COLLAPSED,
    onDetentChange: (DockDetent) -> Unit = {},
    scrollCollapseState: DockScrollCollapseState = rememberDockScrollCollapseState(),
    activeTimer: ActiveTimerMiniBarState? = null,
    onToggleTimerPause: (() -> Unit)? = null,
    onActiveTimerClick: (() -> Unit)? = null,
    onActiveTimerPullUp: (() -> Unit)? = null,
    quickAddPlaceholder: String? = null,
    onQuickAddClick: (() -> Unit)? = null,
    expandedTrayContent: (@Composable ColumnScope.(DockDetent) -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val navAlphaState = animateFloatAsState(
        targetValue = if (isImeVisible || detent == DockDetent.FULL) 0f else 1f,
        animationSpec = motion.resolve(motion.effectsFast),
        label = "dockNavAlpha",
    )
    val showNavPill by remember { derivedStateOf { navAlphaState.value > 0.01f } }

    val halfHeightDp = 280.dp
    val fullHeightDp = 500.dp
    val halfHeightPx = with(density) { halfHeightDp.toPx() }
    val fullHeightPx = with(density) { fullHeightDp.toPx() }

    val targetTrayPx = when (detent) {
        DockDetent.COLLAPSED -> 0f
        DockDetent.HALF -> halfHeightPx
        DockDetent.FULL -> fullHeightPx
    }

    val trayHeightAnim = remember { Animatable(targetTrayPx) }
    val isTrayExpanded by remember { derivedStateOf { trayHeightAnim.value > 2f } }
    var overdragPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(targetTrayPx, motion.reducedMotion) {
        overdragPx = 0f
        val spec = if (targetTrayPx >= trayHeightAnim.value) {
            motion.resolve(motion.spatialDefault)
        } else {
            motion.resolve(motion.standardDefault)
        }
        trayHeightAnim.animateTo(targetTrayPx, animationSpec = spec)
    }

    val navBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = navBackState,
        isBackEnabled = detent != DockDetent.COLLAPSED,
        onBackCompleted = { onDetentChange(DockDetent.COLLAPSED) },
        onBackCancelled = {
            scope.launch {
                trayHeightAnim.animateTo(targetTrayPx, animationSpec = motion.resolve(motion.spatialDefault))
            }
        },
    )

    val draggableState = rememberDraggableState { deltaY ->
        // Upward drag is negative deltaY -> increases tray height
        val proposed = trayHeightAnim.value - deltaY
        val clamped = proposed.coerceIn(0f, fullHeightPx)
        val excess = proposed - clamped
        overdragPx = if (excess != 0f) {
            val excessDp = with(density) { excess.toDp().value }
            val resistedDp = AppMotionScheme.hyperbolicOverdrag(excessDp)
            with(density) { resistedDp.dp.toPx() }
        } else {
            0f
        }
        scope.launch { trayHeightAnim.snapTo(clamped) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = -overdragPx
            }
            .liquidGlassSurface(
                shape = AppTheme.shapes.sheetTop,
                baseColor = colors.glassDockBase,
                rimColor = colors.borderGlassRim,
            )
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Grab handle for interruptible D0 / D1 / D2 pull-up detents (36dp touch strip)
        if (expandedTrayContent != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .draggable(
                        state = draggableState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocityY ->
                            overdragPx = 0f
                            val current = trayHeightAnim.value
                            val nextDetent = when {
                                velocityY < -900f -> if (detent == DockDetent.COLLAPSED) DockDetent.HALF else DockDetent.FULL
                                velocityY > 900f -> if (detent == DockDetent.FULL) DockDetent.HALF else DockDetent.COLLAPSED
                                current > (halfHeightPx + fullHeightPx) * 0.5f -> DockDetent.FULL
                                current > halfHeightPx * 0.45f -> DockDetent.HALF
                                else -> DockDetent.COLLAPSED
                            }
                            onDetentChange(nextDetent)
                            val snapTarget = when (nextDetent) {
                                DockDetent.COLLAPSED -> 0f
                                DockDetent.HALF -> halfHeightPx
                                DockDetent.FULL -> fullHeightPx
                            }
                            scope.launch {
                                trayHeightAnim.animateTo(
                                    snapTarget,
                                    animationSpec = motion.resolve(
                                        if (snapTarget >= current) motion.spatialDefault else motion.standardDefault,
                                    ),
                                )
                            }
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            onDetentChange(
                                if (detent == DockDetent.COLLAPSED) DockDetent.HALF else DockDetent.COLLAPSED,
                            )
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.45f), CircleShape),
                )
            }
        }

        // Expanded pull-up sheet content (D1 / D2) — tray height deferred strictly to Layout phase
        if (expandedTrayContent != null && isTrayExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val targetH = trayHeightAnim.value.roundToInt().coerceIn(0, constraints.maxHeight)
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = targetH, maxHeight = targetH),
                        )
                        layout(placeable.width, targetH) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .padding(horizontal = 4.dp),
            ) {
                expandedTrayContent(detent)
            }
        }

        // Stacked Tray 1: Persistent Active Focus Timer Mini-Bar (visible across all tabs when running)
        if (activeTimer != null && detent == DockDetent.COLLAPSED) {
            ActiveTimerMiniBar(
                state = activeTimer,
                onClick = { onActiveTimerClick?.invoke() },
                onTogglePause = { onToggleTimerPause?.invoke() },
                modifier = if (expandedTrayContent != null) {
                    Modifier.draggable(
                        state = draggableState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocityY ->
                            overdragPx = 0f
                            val current = trayHeightAnim.value
                            val nextDetent = when {
                                velocityY < -600f -> DockDetent.HALF
                                current > halfHeightPx * 0.35f -> DockDetent.HALF
                                else -> DockDetent.COLLAPSED
                            }
                            if (nextDetent == DockDetent.HALF) {
                                onActiveTimerPullUp?.invoke()
                            }
                            onDetentChange(nextDetent)
                            val snapTarget = if (nextDetent == DockDetent.HALF) halfHeightPx else 0f
                            scope.launch {
                                trayHeightAnim.animateTo(
                                    snapTarget,
                                    animationSpec = motion.resolve(motion.spatialDefault),
                                )
                            }
                        },
                    )
                } else {
                    Modifier
                },
            )
        }

        // Stacked Tray 2: Contextual Quick-Add Strip (collapses smoothly on fast scroll)
        AnimatedVisibility(
            visible = quickAddPlaceholder != null &&
                detent == DockDetent.COLLAPSED &&
                !scrollCollapseState.isQuickTrayCollapsed,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            if (quickAddPlaceholder != null) {
                QuickAddTrayStrip(
                    placeholder = quickAddPlaceholder,
                    onClick = {
                        scrollCollapseState.expand()
                        onQuickAddClick?.invoke()
                    },
                )
            }
        }

        // Lower 3-Tab Concentric Pill-in-a-Pill Navigation Lens (alpha deferred to Draw/graphicsLayer)
        if (showNavPill) {
            ConcentricNavPill(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
                modifier = Modifier.graphicsLayer { alpha = navAlphaState.value },
            )
        }
    }
}

@Composable
private fun ActiveTimerMiniBar(
    state: ActiveTimerMiniBarState,
    onClick: () -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val rowInteraction = remember { MutableInteractionSource() }
    val pauseInteraction = remember { MutableInteractionSource() }
    val progressColor = if (state.isOvertime) colors.financeWarn else colors.timerActive
    val clampedProgress = state.progressFraction.coerceIn(0f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
            .clip(AppTheme.shapes.subCard)
            .background(colors.bgSurface2.copy(alpha = 0.72f), AppTheme.shapes.subCard)
            .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
            .drawBehind {
                // 2dp top progress hairline
                val h = 2.dp.toPx()
                drawRect(
                    color = colors.bgSurface3,
                    topLeft = Offset.Zero,
                    size = Size(size.width, h),
                )
                drawRect(
                    color = progressColor,
                    topLeft = Offset.Zero,
                    size = Size(size.width * clampedProgress, h),
                )
            }
            .pillPressFeedback(rowInteraction)
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onClick,
            )
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(progressColor, CircleShape),
        )
        BasicText(
            text = state.blockTitle,
            style = AppTheme.typography.labelLg.copy(color = colors.textPrimary),
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = state.formattedTime,
            style = AppTheme.typography.labelLg.tabular().copy(
                color = if (state.isOvertime) colors.financeWarn else colors.textPrimary,
            ),
        )
        Box(
            modifier = Modifier
                .size(AppTheme.spacing.minTouchTarget)
                .pillPressFeedback(pauseInteraction)
                .clickable(
                    interactionSource = pauseInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onTogglePause,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.bgSurface3, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                TuduIcon(
                    glyph = if (state.isPaused) TuduIconGlyph.PLAY else TuduIconGlyph.PAUSE,
                    tint = colors.textPrimary,
                    contentDescription = if (state.isPaused) "Resume timer" else "Pause timer",
                    size = 14.dp,
                )
            }
        }
    }
}

@Composable
private fun QuickAddTrayStrip(
    placeholder: String,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
            .clip(AppTheme.shapes.pill)
            .background(colors.bgSurface2.copy(alpha = 0.62f), AppTheme.shapes.pill)
            .border(1.dp, colors.borderGlassRim.copy(alpha = 0.55f), AppTheme.shapes.pill)
            .pillPressFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TuduIcon(
            glyph = TuduIconGlyph.PLUS,
            tint = colors.textSecondary,
            size = 16.dp,
        )
        BasicText(
            text = placeholder,
            style = AppTheme.typography.bodyMd.copy(color = colors.textMuted),
            maxLines = 1,
        )
    }
}

/**
 * 3-tab pill-in-a-pill navigation capsule adhering to R_outer = R_inner + P
 * (60dp height, 6dp padding, 48dp inner tab capsules, R_inner=24dp, R_outer=30dp).
 */
@Composable
private fun ConcentricNavPill(
    selectedTab: TuduTab,
    onSelectTab: (TuduTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val tabs = TuduTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = motion.resolve(motion.spatialFast),
        label = "navLensGlide",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(AppTheme.spacing.dockNavHeight)
            .clip(AppTheme.shapes.dockOuter)
            .background(colors.bgSurfaceLow.copy(alpha = 0.65f), AppTheme.shapes.dockOuter)
            .border(1.dp, colors.borderHairline, AppTheme.shapes.dockOuter)
            .padding(AppTheme.spacing.dockInternalPadding),
    ) {
        val tabWidth = maxWidth / tabs.size
        val tabWidthPx = with(LocalDensity.current) { tabWidth.toPx() }

        // Gliding active translucent lens deferred to graphicsLayer
        Box(
            modifier = Modifier
                .width(tabWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = animatedIndex * tabWidthPx
                }
                .liquidGlassSurface(
                    shape = AppTheme.shapes.dockInnerTab,
                    baseColor = colors.glassActiveLens,
                    rimColor = colors.borderGlassRim,
                ),
        )

        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            tabs.forEach { tab ->
                val isSelected = tab == selectedTab
                val interactionSource = remember(tab) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(AppTheme.shapes.dockInnerTab)
                        .pillPressFeedback(interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    val fg = if (isSelected) colors.textPrimary else colors.textSecondary
                    TuduIcon(glyph = tab.glyph, tint = fg, size = 18.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicText(
                        text = tab.label,
                        style = AppTheme.typography.labelMd.copy(color = fg),
                    )
                }
            }
        }
    }
}
