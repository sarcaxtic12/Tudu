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
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.StrokeCap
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
    MENU("Menu", TuduIconGlyph.MENU),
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
 * Computes inner tab height inside the floating translucent navbar pill for a given [navHeight]
 * and symmetric [internalPadding].
 * - Resting (`56.dp`, `4.dp`) -> `48.dp`
 * - Composer (`48.dp`, `4.dp`) -> `40.dp` (paired with a transparent vertical touch apron to
 *   preserve the 48dp minimum touch target)
 */
fun resolveNavTabHeight(
    navHeight: Dp = 56.dp,
    internalPadding: Dp = 4.dp,
): Dp = (navHeight - internalPadding * 2).coerceAtLeast(0.dp)

/**
 * Pure 1:1 circular diameter helper for every icon-only tab inside [FloatingBottomNavBar],
 * guaranteeing icon-only tabs (both active-in-composer and inactive-in-resting) remain strict
 * circles (`width == height`) and never warp into vertical ovals.
 */
fun resolveIconOnlyTabSize(
    navHeight: Dp = 56.dp,
    internalPadding: Dp = 4.dp,
): Dp = resolveNavTabHeight(navHeight = navHeight, internalPadding = internalPadding)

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
 * Floating 4-tab bottom navigation chrome with concentric D1/D2 composer sheet morphing:
 * - Resting state: Floating translucent 56dp 4-tab navbar pill (active tab shows icon + label;
 *   inactive tabs show icon-only; optional tabular badge counts) paired with a contextual 56dp
 *   circular action pill on Tasks (`ADD_GEOMETRIC`) and Spend (`ADD_CARD`), or centered alone on
 *   Focus and Menu.
 * - Active Focus Timer mini-bar: Floating pill above the dock with a 36dp circular Canvas progress
 *   ring (`slateFocus` / `alertAccent` on overtime) wrapping the inline Pause/Play button.
 * - Open composer (`isComposerOpen && composerContent != null`): Wraps BOTH [composerContent] AND
 *   the embedded compressed icon-only 4-tab footer row inside ONE concentric 36dp
 *   ([AppShapes.sheetOuter]) frosted housing with 2dp [AppColors.borderOutline] rim. Expands up to
 *   `fillMaxHeight(0.92f)` with scrollable content when [composerIsFullHeight] is true.
 * - Predictive back via [NavigationBackHandler] cleanly closes the open composer.
 */
@Composable
fun FloatingBottomNavBar(
    selectedTab: TuduTab,
    onSelectTab: (TuduTab) -> Unit,
    modifier: Modifier = Modifier,
    isComposerOpen: Boolean = false,
    showPrimaryAddAction: Boolean = selectedTab == TuduTab.TASKS || selectedTab == TuduTab.SPEND,
    primaryActionGlyph: TuduIconGlyph = if (selectedTab == TuduTab.SPEND) {
        TuduIconGlyph.ADD_CARD
    } else {
        TuduIconGlyph.ADD_GEOMETRIC
    },
    badgeCounts: Map<TuduTab, Int> = emptyMap(),
    canSubmitComposer: Boolean = false,
    submitLabel: String = "Add",
    composerIsFullHeight: Boolean = false,
    composerFooterAction: (@Composable () -> Unit)? = null,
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
    val reducedTransparency = LocalReducedTransparency.current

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

    val hasConcentricSheet = isComposerOpen && composerContent != null
    val showRightCluster = isComposerOpen || showPrimaryAddAction
    val rightClusterProgressState = animateFloatAsState(
        targetValue = if (showRightCluster) 1f else 0f,
        animationSpec = motion.resolve(motion.spatialFast),
        label = "floatingNavRightCluster",
    )
    val renderRightCluster by remember(showRightCluster) {
        derivedStateOf { showRightCluster || rightClusterProgressState.value > 0.01f }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (!hasConcentricSheet) {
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
            // Concentric D1/D2 Sheet Housing wrapping BOTH composerContent AND the embedded footer row
            AnimatedVisibility(
                visible = hasConcentricSheet,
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
                    val sheetBase = colors.bgSurface1.copy(alpha = if (reducedTransparency) 1f else 0.86f)
                    val sheetHeightMod = if (composerIsFullHeight) {
                        Modifier.fillMaxHeight(0.92f)
                    } else {
                        Modifier
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(sheetHeightMod)
                            .animateContentSize(animationSpec = spatialDefaultSizeSpec)
                            .liquidGlassSurface(
                                shape = AppTheme.shapes.sheetOuter,
                                baseColor = sheetBase,
                                rimColor = colors.borderOutline,
                                borderWidth = 2.dp,
                                blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (composerIsFullHeight) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                content = composerContent,
                            )
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                content = composerContent,
                            )
                        }

                        // Embedded Concentric Footer: [Compressed 4-Tab Nav] Spacer [FooterAction?] [Submit?] [×]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FloatingNavPill(
                                selectedTab = selectedTab,
                                isComposerOpen = true,
                                badgeCounts = badgeCounts,
                                onSelectTab = { tab ->
                                    onCloseComposer()
                                    onSelectTab(tab)
                                },
                            )

                            Spacer(modifier = Modifier.weight(1f))

                            if (composerFooterAction != null) {
                                composerFooterAction()
                            }

                            AnimatedVisibility(
                                visible = canSubmitComposer,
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
                                TuduPill(
                                    onClick = onSubmitComposer,
                                    size = TuduPillSize.MD,
                                    variant = TuduPillVariant.PRIMARY,
                                    label = submitLabel,
                                    animationPreset = PillAnimationPreset.POP,
                                    contentDescription = submitLabel,
                                )
                            }

                            TuduPill(
                                onClick = onCloseComposer,
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.GHOST,
                                leadingGlyph = TuduIconGlyph.CLOSE,
                                contentColor = colors.textSecondary,
                                animationPreset = PillAnimationPreset.POP,
                                contentDescription = "Close composer",
                            )
                        }
                    }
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

            // Resting Floating Bottom Row (hidden when morphed into the concentric sheet housing)
            if (!hasConcentricSheet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    FloatingNavPill(
                        selectedTab = selectedTab,
                        isComposerOpen = isComposerOpen,
                        badgeCounts = badgeCounts,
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
                                primaryActionGlyph = primaryActionGlyph,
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
}

@Composable
private fun FloatingNavPill(
    selectedTab: TuduTab,
    isComposerOpen: Boolean,
    badgeCounts: Map<TuduTab, Int>,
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

    val navHeight = if (isComposerOpen) 48.dp else 56.dp
    val internalPadding = 4.dp
    val tabSize = resolveIconOnlyTabSize(navHeight = navHeight, internalPadding = internalPadding)

    val spatialFastSizeSpec = motion.resolveIntSize(
        dampingRatio = motion.spatialFast.dampingRatio,
        stiffness = motion.spatialFast.stiffness,
    )
    val effectsFastFloatSpec = motion.resolveFloatSpec(
        dampingRatio = motion.effectsFast.dampingRatio,
        stiffness = motion.effectsFast.stiffness,
    )

    Box(
        modifier = modifier.defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget),
        contentAlignment = Alignment.Center,
    ) {
        TuduFrostedGlassSurface(
            modifier = Modifier.height(navHeight),
            shape = CircleShape,
            baseColor = colors.glassDockBase,
            rimColor = colors.borderOutline,
            blurRadius = if (isComposerOpen) 0.dp else AppTheme.spacing.dockGlassBlurRadius,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = internalPadding)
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
                        val insetY = internalPadding.toPx()
                        val lensH = (size.height - insetY * 2f).coerceAtLeast(0f)
                        if (lowerW > 0f && upperW > 0f && lensH > 0f) {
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
                            val corner = CornerRadius(lensH / 2f, lensH / 2f)
                            drawRoundRect(
                                color = colors.glassActiveLens,
                                topLeft = Offset(stretchedX, insetY),
                                size = Size(stretchedW, lensH),
                                cornerRadius = corner,
                            )
                            drawRoundRect(
                                color = colors.borderOutline,
                                topLeft = Offset(stretchedX + 0.5.dp.toPx(), insetY + 0.5.dp.toPx()),
                                size = Size(
                                    (stretchedW - 1.dp.toPx()).coerceAtLeast(0f),
                                    (lensH - 1.dp.toPx()).coerceAtLeast(0f),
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
                    val badgeCount = badgeCounts[tab] ?: 0
                    val interactionSource = remember(tab) { MutableInteractionSource() }
                    val fg = if (isSelected) colors.textPrimary else colors.textMuted

                    Box(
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
                            .then(if (!showLabel) Modifier.width(tabSize) else Modifier)
                            .fillMaxHeight()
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
                                contentDescription = if (badgeCount > 0) {
                                    "${tab.label}, $badgeCount pending"
                                } else {
                                    tab.label
                                }
                            }
                            .padding(vertical = internalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .then(
                                    if (!showLabel) {
                                        Modifier.size(tabSize)
                                    } else {
                                        Modifier
                                            .height(tabSize)
                                            .defaultMinSize(minWidth = tabSize)
                                    },
                                )
                                .clip(CircleShape)
                                .pillMotionFeedback(
                                    interactionSource = interactionSource,
                                    preset = PillAnimationPreset.SETTLE,
                                    shape = CircleShape,
                                )
                                .padding(horizontal = if (showLabel) 14.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                TuduIcon(
                                    glyph = tab.glyph,
                                    tint = fg,
                                    size = 19.dp,
                                )
                                if (badgeCount > 0) {
                                    val badgeLabel = if (badgeCount > 99) "99+" else badgeCount.toString()
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 8.dp, y = (-6).dp)
                                            .clip(CircleShape)
                                            .background(colors.priorityContainer, CircleShape)
                                            .border(1.dp, colors.borderOutline, CircleShape)
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = badgeLabel,
                                            style = AppTheme.typography.labelSm.tabular().copy(
                                                color = colors.priorityAccent,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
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
        }
    }
}

@Composable
private fun FloatingAddClosePill(
    isComposerOpen: Boolean,
    primaryActionGlyph: TuduIconGlyph,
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

    TuduFrostedGlassSurface(
        modifier = modifier
            .size(diameter)
            .pillMotionFeedback(
                interactionSource = interactionSource,
                preset = PillAnimationPreset.POP,
                enabled = enabled,
                shape = CircleShape,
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
        shape = CircleShape,
        baseColor = if (isComposerOpen) {
            colors.bgSurface2.copy(alpha = 0.94f)
        } else {
            colors.glassDockBase
        },
        rimColor = colors.borderOutline,
        blurRadius = AppTheme.spacing.dockGlassBlurRadius,
        contentAlignment = Alignment.Center,
    ) {
        TuduIcon(
            glyph = primaryActionGlyph,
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
    val pauseInteraction = remember { MutableInteractionSource() }
    val progressColor = if (state.isOvertime) colors.alertAccent else colors.slateFocus
    val trackColor = colors.borderHairline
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
                baseColor = colors.glassDockBase,
                rimColor = if (state.isOvertime) colors.alertAccent.copy(alpha = 0.65f) else colors.borderOutline,
                blurRadius = AppTheme.spacing.dockGlassBlurRadius,
            )
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.lightTick()
                    onClick()
                },
            )
            .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TuduIcon(
            glyph = TuduIconGlyph.FOCUS,
            tint = progressColor,
            size = 18.dp,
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
                color = if (state.isOvertime) colors.alertAccent else colors.textSecondary,
            ),
            maxLines = 1,
        )
        // Circular Canvas progress ring (36dp diameter, 2.5dp stroke) wrapping Pause/Play control
        Box(
            modifier = Modifier
                .size(AppTheme.spacing.minTouchTarget)
                .clickable(
                    interactionSource = pauseInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptics.crispClick()
                        onTogglePause()
                    },
                )
                .semantics {
                    contentDescription = if (state.isPaused) "Resume timer" else "Pause timer"
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .pillMotionFeedback(
                        interactionSource = pauseInteraction,
                        preset = PillAnimationPreset.POP,
                        shape = CircleShape,
                    )
                    .clip(CircleShape)
                    .background(colors.bgSurface2, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(36.dp)) {
                    val strokePx = 2.5.dp.toPx()
                    val inset = strokePx / 2f
                    val arcSize = Size(size.width - strokePx, size.height - strokePx)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx),
                    )
                    if (clampedProgress > 0f) {
                        drawArc(
                            color = progressColor,
                            startAngle = -90f,
                            sweepAngle = 360f * clampedProgress,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                TuduIcon(
                    glyph = if (state.isPaused) TuduIconGlyph.PLAY else TuduIconGlyph.PAUSE,
                    tint = colors.textPrimary,
                    size = 15.dp,
                )
            }
        }
    }
}
