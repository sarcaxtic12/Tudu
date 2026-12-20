package com.hyder.tudu.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class TuduTab(
    val label: String,
    val glyph: TuduIconGlyph,
) {
    TASKS("Tasks", TuduIconGlyph.TASKS),
    FOCUS("Focus", TuduIconGlyph.FOCUS),
    SPEND("Spend", TuduIconGlyph.SPEND),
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
 * NestedScrollConnection tracking vertical scroll direction for floating chrome coordination.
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
 * Computes inner tab capsule height inside the floating translucent navbar pill so every tab
 * strictly clears Android's 48dp minimum touch target.
 */
fun resolveNavTabHeight(
    navHeight: Dp = 56.dp,
    internalPadding: Dp = 4.dp,
): Dp = (navHeight - internalPadding * 2).coerceAtLeast(48.dp)

private fun AppMotionScheme.resolveIntSize(
    dampingRatio: Float,
    stiffness: Float,
): FiniteAnimationSpec<IntSize> =
    if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

private fun AppMotionScheme.resolveFloatSpec(
    dampingRatio: Float,
    stiffness: Float,
): FiniteAnimationSpec<Float> =
    if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

/**
 * Floating bottom navigation chrome with:
 * - Zero opaque/glass slab behind the bottom row.
 * - Left: Floating translucent 56dp navbar pill (active tab shows icon + label; inactive tabs
 *   show icon-only; collapses all tabs to icon-only when composer is open).
 * - Right: Contextual 56dp circular `+` / `X` pill (hidden smoothly on Focus so navbar centers;
 *   morphs `+` -> `X` via 90-degree spring rotation + crossfade deferred to graphicsLayer) and
 *   conditional primary `Add` pill immediately to the left of `X` when `canSubmitComposer` is true.
 * - Above the bottom row: Bottom-anchored 24dp translucent composer card (when `isComposerOpen`)
 *   OR compact floating Active Focus Timer mini-bar (when `activeTimer != null && !isComposerOpen`).
 * - Predictive back via [NavigationBackHandler] cleanly closes the open composer.
 */
@Composable
fun FloatingBottomNavBar(
    selectedTab: TuduTab,
    onSelectTab: (TuduTab) -> Unit,
    modifier: Modifier = Modifier,
    isComposerOpen: Boolean = false,
    showPrimaryAddAction: Boolean = selectedTab != TuduTab.FOCUS,
    canSubmitComposer: Boolean = false,
    submitLabel: String = "Add",
    onPrimaryActionClick: () -> Unit = {},
    onSubmitComposer: () -> Unit = {},
    onCloseComposer: () -> Unit = {},
    activeTimer: ActiveTimerMiniBarState? = null,
    onToggleTimerPause: (() -> Unit)? = null,
    onActiveTimerClick: (() -> Unit)? = null,
    composerContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion

    val navBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = navBackState,
        isBackEnabled = isComposerOpen,
        onBackCompleted = onCloseComposer,
    )

    val spatialFastSizeSpec = motion.resolveIntSize(
        dampingRatio = motion.spatialFast.dampingRatio,
        stiffness = motion.spatialFast.stiffness,
    )
    val spatialDefaultSizeSpec = motion.resolveIntSize(
        dampingRatio = motion.spatialDefault.dampingRatio,
        stiffness = motion.spatialDefault.stiffness,
    )
    val standardDefaultSizeSpec = motion.resolveIntSize(
        dampingRatio = motion.standardDefault.dampingRatio,
        stiffness = motion.standardDefault.stiffness,
    )
    val effectsFastFloatSpec = motion.resolveFloatSpec(
        dampingRatio = motion.effectsFast.dampingRatio,
        stiffness = motion.effectsFast.stiffness,
    )
    val effectsDefaultFloatSpec = motion.resolveFloatSpec(
        dampingRatio = motion.effectsDefault.dampingRatio,
        stiffness = motion.effectsDefault.stiffness,
    )
    val spatialFastFloatSpec = motion.resolveFloatSpec(
        dampingRatio = motion.spatialFast.dampingRatio,
        stiffness = motion.spatialFast.stiffness,
    )
    val standardDefaultFloatSpec = motion.resolveFloatSpec(
        dampingRatio = motion.standardDefault.dampingRatio,
        stiffness = motion.standardDefault.stiffness,
    )

    val showRightCluster = isComposerOpen || showPrimaryAddAction
    val rightClusterProgressState = animateFloatAsState(
        targetValue = if (showRightCluster) 1f else 0f,
        animationSpec = motion.resolve(motion.spatialFast),
        label = "floatingNavRightCluster",
    )
    val renderRightCluster by remember(showRightCluster) {
        derivedStateOf { showRightCluster || rightClusterProgressState.value > 0.01f }
    }

    val composerCardShape = remember { RoundedCornerShape(24.dp) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (!isComposerOpen) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.bgCanvas.copy(alpha = 0.88f),
                            ),
                        ),
                    )
                    .navigationBarsPadding()
                    .height(88.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        // Bottom-Anchored Composer Card
        AnimatedVisibility(
            visible = isComposerOpen && composerContent != null,
            enter = expandVertically(
                animationSpec = spatialDefaultSizeSpec,
                expandFrom = Alignment.Bottom,
            ) + fadeIn(animationSpec = effectsDefaultFloatSpec),
            exit = shrinkVertically(
                animationSpec = standardDefaultSizeSpec,
                shrinkTowards = Alignment.Bottom,
            ) + fadeOut(animationSpec = effectsFastFloatSpec),
        ) {
            if (composerContent != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(
                            shape = composerCardShape,
                            baseColor = colors.bgSurface1.copy(alpha = 0.94f),
                            rimColor = colors.borderGlassRim,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = composerContent,
                )
            }
        }

        // Compact Floating Active Focus Timer Mini-Bar
        AnimatedVisibility(
            visible = activeTimer != null && !isComposerOpen,
            enter = expandVertically(
                animationSpec = spatialDefaultSizeSpec,
                expandFrom = Alignment.Bottom,
            ) + fadeIn(animationSpec = effectsDefaultFloatSpec),
            exit = shrinkVertically(
                animationSpec = standardDefaultSizeSpec,
                shrinkTowards = Alignment.Bottom,
            ) + fadeOut(animationSpec = effectsFastFloatSpec),
        ) {
            if (activeTimer != null) {
                FloatingActiveTimerMiniBar(
                    state = activeTimer,
                    onClick = { onActiveTimerClick?.invoke() },
                    onTogglePause = { onToggleTimerPause?.invoke() },
                )
            }
        }

        // Bottom Floating Row: [Translucent Navbar Pill]   [Add Pill?]  [+ / X Circular Pill]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            FloatingNavPill(
                selectedTab = selectedTab,
                isComposerOpen = isComposerOpen,
                onSelectTab = { tab ->
                    if (isComposerOpen) {
                        onCloseComposer()
                    }
                    onSelectTab(tab)
                },
            )

            if (renderRightCluster) {
                Row(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val fraction = rightClusterProgressState.value.coerceIn(0f, 1f)
                            val animatedWidth = (placeable.width * fraction).roundToInt()
                            layout(animatedWidth, placeable.height) {
                                if (animatedWidth > 0) {
                                    placeable.placeRelative(0, 0)
                                }
                            }
                        }
                        .graphicsLayer {
                            val v = rightClusterProgressState.value.coerceIn(0f, 1f)
                            alpha = v
                            val s = 0.76f + 0.24f * v
                            scaleX = s
                            scaleY = s
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(modifier = Modifier.width(10.dp))

                    AnimatedVisibility(
                        visible = isComposerOpen && canSubmitComposer,
                        enter = expandHorizontally(
                            animationSpec = spatialFastSizeSpec,
                            expandFrom = Alignment.End,
                        ) + fadeIn(animationSpec = effectsFastFloatSpec) + scaleIn(
                            animationSpec = spatialFastFloatSpec,
                            initialScale = 0.85f,
                        ),
                        exit = shrinkHorizontally(
                            animationSpec = standardDefaultSizeSpec,
                            shrinkTowards = Alignment.End,
                        ) + fadeOut(animationSpec = effectsFastFloatSpec) + scaleOut(
                            animationSpec = standardDefaultFloatSpec,
                            targetScale = 0.85f,
                        ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TuduPill(
                                onClick = onSubmitComposer,
                                size = TuduPillSize.LG,
                                variant = TuduPillVariant.PRIMARY,
                                label = submitLabel,
                                animationPreset = PillAnimationPreset.POP,
                                contentDescription = submitLabel,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                    }

                    FloatingAddClosePill(
                        isComposerOpen = isComposerOpen,
                        enabled = showRightCluster,
                        onClick = {
                            if (isComposerOpen) {
                                onCloseComposer()
                            } else {
                                onPrimaryActionClick()
                            }
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun FloatingNavPill(
    selectedTab: TuduTab,
    isComposerOpen: Boolean,
    onSelectTab: (TuduTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val haptics = LocalTuduHaptics.current
    val scope = rememberCoroutineScope()

    val tabs = TuduTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val currentSelectedTab by rememberUpdatedState(selectedTab)
    val currentOnSelectTab by rememberUpdatedState(onSelectTab)
    val currentMotion by rememberUpdatedState(motion)

    val lensIndex = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    val tabLefts = remember { FloatArray(tabs.size) }
    val tabWidths = remember { FloatArray(tabs.size) }
    var tabBoundsVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            lensIndex.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = currentMotion.resolve(currentMotion.spatialFast),
            )
        }
    }

    val navHeight = 56.dp
    val internalPadding = 4.dp
    val tabHeight = resolveNavTabHeight(navHeight = navHeight, internalPadding = internalPadding)

    val spatialFastSizeSpec = motion.resolveIntSize(
        dampingRatio = motion.spatialFast.dampingRatio,
        stiffness = motion.spatialFast.stiffness,
    )
    val effectsFastFloatSpec = motion.resolveFloatSpec(
        dampingRatio = motion.effectsFast.dampingRatio,
        stiffness = motion.effectsFast.stiffness,
    )

    Row(
        modifier = modifier
            .height(navHeight)
            .liquidGlassSurface(
                shape = CircleShape,
                baseColor = colors.bgSurface2.copy(alpha = 0.84f),
                rimColor = colors.borderGlassRim,
            )
            .padding(internalPadding)
            .onSizeChanged { rowWidthPx = it.width.toFloat() }
            .pointerInput(tabs.size) {
                var lastCrossedIndex = selectedIndex
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        lastCrossedIndex = lensIndex.value.roundToInt().coerceIn(0, tabs.lastIndex)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val stepPx = (rowWidthPx / tabs.size).coerceAtLeast(1f)
                        val next = (lensIndex.value + dragAmount / stepPx)
                            .coerceIn(0f, tabs.lastIndex.toFloat())
                        scope.launch { lensIndex.snapTo(next) }
                        val nearest = next.roundToInt().coerceIn(0, tabs.lastIndex)
                        if (nearest != lastCrossedIndex) {
                            lastCrossedIndex = nearest
                            haptics.lightTick()
                        }
                    },
                    onDragEnd = {
                        val targetIndex = lensIndex.value.roundToInt().coerceIn(0, tabs.lastIndex)
                        val targetTab = tabs[targetIndex]
                        if (targetTab != currentSelectedTab) {
                            currentOnSelectTab(targetTab)
                        }
                        scope.launch {
                            lensIndex.animateTo(
                                targetValue = targetIndex.toFloat(),
                                animationSpec = currentMotion.resolve(currentMotion.spatialFast),
                            )
                            isDragging = false
                        }
                    },
                    onDragCancel = {
                        val targetIndex = currentSelectedTab.ordinal.coerceIn(0, tabs.lastIndex)
                        scope.launch {
                            lensIndex.animateTo(
                                targetValue = targetIndex.toFloat(),
                                animationSpec = currentMotion.resolve(currentMotion.spatialFast),
                            )
                            isDragging = false
                        }
                    },
                )
            }
            .drawBehind {
                // Subscribe to tab bounds updates so the initial layout and tab width transitions redraw cleanly.
                @Suppress("UNUSED_VARIABLE")
                val boundsTick = tabBoundsVersion
                val t = lensIndex.value.coerceIn(0f, tabs.lastIndex.toFloat())
                val lower = floor(t).toInt().coerceIn(0, tabs.lastIndex)
                val upper = ceil(t).toInt().coerceIn(0, tabs.lastIndex)
                val frac = t - lower
                val lowerW = tabWidths[lower]
                val upperW = tabWidths[upper]
                if (lowerW > 0f && upperW > 0f) {
                    val baseX = tabLefts[lower] + (tabLefts[upper] - tabLefts[lower]) * frac
                    val baseW = lowerW + (upperW - lowerW) * frac
                    val transitStretch = if (!motion.reducedMotion) {
                        val mid = (1f - abs(2f * frac - 1f)).coerceIn(0f, 1f)
                        val dragBoost = if (isDragging) 0.04f else 0f
                        1f + dragBoost + mid * 0.04f
                    } else {
                        1f
                    }
                    val stretchedW = (baseW * transitStretch).coerceAtMost(size.width)
                    val stretchedX = (baseX - (stretchedW - baseW) * 0.5f)
                        .coerceIn(0f, (size.width - stretchedW).coerceAtLeast(0f))
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(
                        color = colors.glassActiveLens,
                        topLeft = Offset(stretchedX, 0f),
                        size = Size(stretchedW, size.height),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = colors.borderGlassRim,
                        topLeft = Offset(stretchedX + 0.5.dp.toPx(), 0.5.dp.toPx()),
                        size = Size(
                            (stretchedW - 1.dp.toPx()).coerceAtLeast(0f),
                            (size.height - 1.dp.toPx()).coerceAtLeast(0f),
                        ),
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            .animateContentSize(animationSpec = spatialFastSizeSpec),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = tab == selectedTab
            val showLabel = isSelected && !isComposerOpen
            val interactionSource = remember(tab) { MutableInteractionSource() }
            val fg = if (isSelected) colors.textPrimary else colors.textSecondary

            Row(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        val left = coords.positionInParent().x
                        val width = coords.size.width.toFloat()
                        if (tabLefts[index] != left || tabWidths[index] != width) {
                            tabLefts[index] = left
                            tabWidths[index] = width
                            tabBoundsVersion++
                        }
                    }
                    .defaultMinSize(minWidth = tabHeight, minHeight = tabHeight)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .pillMotionFeedback(
                        interactionSource = interactionSource,
                        preset = PillAnimationPreset.SETTLE,
                        shape = CircleShape,
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = {
                            haptics.lightTick()
                            onSelectTab(tab)
                        },
                    )
                    .semantics {
                        contentDescription = tab.label
                    }
                    .padding(horizontal = if (showLabel) 14.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                TuduIcon(
                    glyph = tab.glyph,
                    tint = fg,
                    size = 19.dp,
                )
                AnimatedVisibility(
                    visible = showLabel,
                    enter = expandHorizontally(
                        animationSpec = spatialFastSizeSpec,
                        expandFrom = Alignment.Start,
                    ) + fadeIn(animationSpec = effectsFastFloatSpec),
                    exit = shrinkHorizontally(
                        animationSpec = spatialFastSizeSpec,
                        shrinkTowards = Alignment.Start,
                    ) + fadeOut(animationSpec = effectsFastFloatSpec),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(6.dp))
                        BasicText(
                            text = tab.label,
                            style = AppTheme.typography.labelMd.copy(color = fg),
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingAddClosePill(
    isComposerOpen: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val haptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }

    val morphProgressState = animateFloatAsState(
        targetValue = if (isComposerOpen) 1f else 0f,
        animationSpec = motion.resolve(motion.spatialFast),
        label = "floatingAddCloseMorph",
    )

    val diameter = TuduPillSize.FAB.circularDiameter
    val iconSize = TuduPillSize.FAB.iconSize

    Box(
        modifier = modifier
            .size(diameter)
            .pillMotionFeedback(
                interactionSource = interactionSource,
                preset = PillAnimationPreset.POP,
                enabled = enabled,
                shape = CircleShape,
            )
            .liquidGlassSurface(
                shape = CircleShape,
                baseColor = if (isComposerOpen) {
                    colors.bgSurface3.copy(alpha = 0.86f)
                } else {
                    colors.bgSurface2.copy(alpha = 0.78f)
                },
                rimColor = colors.borderGlassRim,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptics.crispClick()
                    onClick()
                },
            )
            .semantics {
                contentDescription = if (isComposerOpen) "Close composer" else "Add"
            },
        contentAlignment = Alignment.Center,
    ) {
        TuduIcon(
            glyph = TuduIconGlyph.ADD_GEOMETRIC,
            tint = colors.textPrimary,
            size = iconSize,
            modifier = Modifier.graphicsLayer {
                val p = morphProgressState.value.coerceIn(0f, 1f)
                rotationZ = p * 90f
                alpha = 1f - p
                val s = 1f - 0.18f * p
                scaleX = s
                scaleY = s
            },
        )
        TuduIcon(
            glyph = TuduIconGlyph.CLOSE,
            tint = colors.textPrimary,
            size = iconSize,
            modifier = Modifier.graphicsLayer {
                val p = morphProgressState.value.coerceIn(0f, 1f)
                rotationZ = (p - 1f) * 90f
                alpha = p
                val s = 0.82f + 0.18f * p
                scaleX = s
                scaleY = s
            },
        )
    }
}

@Composable
private fun FloatingActiveTimerMiniBar(
    state: ActiveTimerMiniBarState,
    onClick: () -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val rowInteraction = remember { MutableInteractionSource() }
    val progressColor = if (state.isOvertime) colors.financeWarn else colors.timerActive
    val clampedProgress = state.progressFraction.coerceIn(0f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
            .pillMotionFeedback(
                interactionSource = rowInteraction,
                preset = PillAnimationPreset.SETTLE,
                shape = CircleShape,
            )
            .liquidGlassSurface(
                shape = CircleShape,
                baseColor = colors.bgSurface2.copy(alpha = 0.84f),
                rimColor = if (state.isOvertime) colors.financeWarn.copy(alpha = 0.55f) else colors.borderGlassRim,
            )
            .drawBehind {
                // Subtle 2dp progress hairline along the bottom edge (zero top-of-pill highlight)
                val barH = 2.dp.toPx()
                val insetX = 20.dp.toPx()
                val trackW = (size.width - insetX * 2).coerceAtLeast(0f)
                val y = size.height - barH - 1.dp.toPx()
                if (trackW > 0f) {
                    drawRect(
                        color = colors.bgSurface3.copy(alpha = 0.7f),
                        topLeft = Offset(insetX, y),
                        size = Size(trackW, barH),
                    )
                    drawRect(
                        color = progressColor,
                        topLeft = Offset(insetX, y),
                        size = Size(trackW * clampedProgress, barH),
                    )
                }
            }
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.lightTick()
                    onClick()
                },
            )
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = state.formattedTime,
            style = AppTheme.typography.labelLg.tabular().copy(
                color = if (state.isOvertime) colors.financeWarn else colors.textPrimary,
            ),
            maxLines = 1,
        )
        TuduPill(
            onClick = onTogglePause,
            size = TuduPillSize.SM,
            variant = TuduPillVariant.TONAL,
            leadingGlyph = if (state.isPaused) TuduIconGlyph.PLAY else TuduIconGlyph.PAUSE,
            animationPreset = PillAnimationPreset.POP,
            contentDescription = if (state.isPaused) "Resume timer" else "Pause timer",
        )
    }
}
