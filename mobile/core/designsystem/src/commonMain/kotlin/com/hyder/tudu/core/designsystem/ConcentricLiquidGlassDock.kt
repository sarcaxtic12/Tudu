package com.hyder.tudu.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.tactile.compose.glass.LiquidGlassRimProfile
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.tokens.TactileTokens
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
    navHeight: Dp = TactileTokens.SpacingDp.dockNavHeight.dp,
    internalPadding: Dp = TactileTokens.SpacingDp.dockInternalPadding.dp,
): Dp = (navHeight - internalPadding * 2).coerceAtLeast(0.dp)

/**
 * Pure 1:1 circular diameter helper for every icon-only tab inside [FloatingBottomNavBar],
 * guaranteeing icon-only tabs (both active-in-composer and inactive-in-resting) remain strict
 * circles (`width == height`) and never warp into vertical ovals.
 */
fun resolveIconOnlyTabSize(
    navHeight: Dp = TactileTokens.SpacingDp.dockNavHeight.dp,
    internalPadding: Dp = TactileTokens.SpacingDp.dockInternalPadding.dp,
): Dp = resolveNavTabHeight(navHeight = navHeight, internalPadding = internalPadding)

/**
 * Floating 4-tab bottom navigation chrome with concentric D1/D2 composer sheet morphing:
 * - Single persistent [FloatingNavPill] smoothly compresses from the resting 56dp nav bar
 *   (active tab icon+label) into the 48dp icon-only embedded composer footer and expands back
 *   out when closed, driven by [LocalTuduAnimationEngine.current.dockComposer].
 * - Live optical Liquid Glass via [Modifier.liquidGlassSurface] (`SMOOTH` on dock/sheet,
 *   `TORIC` on active tab lens, `DROPLET` on touch-down/scrub) with zero opaque bottom scrim.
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
    pagerProgress: () -> Float = { selectedTab.ordinal.toFloat() },
    composerContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val animEngine = LocalTuduAnimationEngine.current
    val dockConfig = animEngine.dockComposer
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val reducedTransparency = LocalReducedTransparency.current

    val navBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = navBackState,
        isBackEnabled = isComposerOpen,
        onBackCompleted = onCloseComposer,
    )

    // Critically damped IntSize/Dp spring prevents negative-size overshoot crashes on mid-flight reversal.
    val safeSizeSpec: FiniteAnimationSpec<IntSize> = if (reducedMotion) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 500f)
    }
    val safeDpSpec: FiniteAnimationSpec<Dp> = if (reducedMotion) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 500f)
    }
    val expandFloatSpec = dockConfig.expandSpring.toComposeSpec<Float>(reducedMotion)
    val collapseFloatSpec = dockConfig.collapseSpring.toComposeSpec<Float>(reducedMotion)
    val fadeFloatSpec = dockConfig.fadeSpring.toComposeSpec<Float>(reducedMotion)

    val hasConcentricSheet = isComposerOpen && composerContent != null
    val sheetMorphProgressState = animateFloatAsState(
        targetValue = if (hasConcentricSheet) 1f else 0f,
        animationSpec = if (hasConcentricSheet) expandFloatSpec else collapseFloatSpec,
        label = "dockComposerSheetMorph",
    )
    val composerVisibleState = remember { MutableTransitionState(false) }
    composerVisibleState.targetState = hasConcentricSheet

    val renderSheetChrome by remember(hasConcentricSheet) {
        derivedStateOf {
            hasConcentricSheet ||
                sheetMorphProgressState.value > 0.01f ||
                composerVisibleState.currentState ||
                composerVisibleState.targetState
        }
    }

    var retainedComposerContent by remember { mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null) }
    var retainedFullHeight by remember { mutableStateOf(false) }
    if (hasConcentricSheet && composerContent != null) {
        retainedComposerContent = composerContent
        retainedFullHeight = composerIsFullHeight
    } else if (!composerVisibleState.currentState && !composerVisibleState.targetState && !renderSheetChrome) {
        retainedComposerContent = null
        retainedFullHeight = false
    }

    val showRightCluster = !hasConcentricSheet && (isComposerOpen || showPrimaryAddAction)
    val rightClusterProgressState = animateFloatAsState(
        targetValue = if (showRightCluster) 1f else 0f,
        animationSpec = if (showRightCluster) expandFloatSpec else collapseFloatSpec,
        label = "floatingNavRightCluster",
    )
    val renderRightCluster by remember(showRightCluster) {
        derivedStateOf { showRightCluster || rightClusterProgressState.value > 0.01f }
    }

    val sheetPadH by animateDpAsState(
        targetValue = if (hasConcentricSheet) 16.dp else 0.dp,
        animationSpec = safeDpSpec,
        label = "sheetPadH",
    )
    // Exact concentric footer inset: 36dp sheetOuter - 8dp = 28dp (matches 56dp FloatingNavPill & Close pill)
    val footerPadH by animateDpAsState(
        targetValue = if (hasConcentricSheet) 8.dp else 0.dp,
        animationSpec = safeDpSpec,
        label = "footerPadH",
    )
    val sheetPadTop by animateDpAsState(
        targetValue = if (hasConcentricSheet) 20.dp else 0.dp,
        animationSpec = safeDpSpec,
        label = "sheetPadTop",
    )
    val sheetPadBottom by animateDpAsState(
        targetValue = if (hasConcentricSheet) 8.dp else 0.dp,
        animationSpec = safeDpSpec,
        label = "sheetPadBottom",
    )
    val safePadH = sheetPadH.coerceAtLeast(0.dp)
    val safeFooterPadH = footerPadH.coerceAtLeast(0.dp)
    val safePadTop = sheetPadTop.coerceAtLeast(0.dp)
    val safePadBottom = sheetPadBottom.coerceAtLeast(0.dp)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Compact Floating Active Focus Timer Mini-Bar
            AnimatedVisibility(
                visible = activeTimer != null && !isComposerOpen,
                enter = expandVertically(
                    animationSpec = safeSizeSpec,
                    expandFrom = Alignment.Bottom,
                ) + fadeIn(animationSpec = fadeFloatSpec),
                exit = shrinkVertically(
                    animationSpec = safeSizeSpec,
                    shrinkTowards = Alignment.Bottom,
                ) + fadeOut(animationSpec = fadeFloatSpec),
            ) {
                if (activeTimer != null) {
                    FloatingActiveTimerMiniBar(
                        state = activeTimer,
                        onClick = { onActiveTimerClick?.invoke() },
                        onTogglePause = { onToggleTimerPause?.invoke() },
                    )
                }
            }

            // Single Unified Morphing Dock / Concentric Sheet Container
            // Fade outer sheet chrome cleanly with morph progress so it never draws a double-pill
            // outline around the resting dock + FAB during open/close transitions.
            val sheetChromeAlpha = ((sheetMorphProgressState.value - 0.18f) / 0.82f).coerceIn(0f, 1f)
            val showSheetChrome = renderSheetChrome && sheetChromeAlpha > 0.02f
            val sheetBase = colors.bgSurface1.copy(
                alpha = (if (reducedTransparency) 1f else 0.88f) * sheetChromeAlpha,
            )
            val sheetRim = colors.borderOutline.copy(alpha = colors.borderOutline.alpha * sheetChromeAlpha)
            val sheetHeightMod = if ((hasConcentricSheet || retainedComposerContent != null) && retainedFullHeight) {
                Modifier.fillMaxHeight(0.92f)
            } else {
                Modifier
            }
            val embeddedNavClearance = TactileTokens.SpacingDp.dockNavHeight.dp + 16.dp + safePadBottom

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(sheetHeightMod)
                    .animateContentSize(animationSpec = safeSizeSpec)
                    .liquidGlassSurface(
                        shape = AppTheme.shapes.sheetOuter,
                        baseColor = sheetBase,
                        rimColor = sheetRim,
                        borderWidth = 2.dp,
                        blurRadius = if (sheetChromeAlpha > 0.92f) AppTheme.spacing.dockGlassBlurRadius else 0.dp,
                        rimProfile = LiquidGlassRimProfile.SMOOTH,
                        cornerRadius = TactileTokens.RadiusDp.sheetOuter.dp,
                        activeMotionProgress = {
                            val p = sheetMorphProgressState.value.coerceIn(0f, 1f)
                            (1f - abs(2f * p - 1f)).coerceIn(0f, 1f)
                        },
                        enabled = showSheetChrome,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = showSheetChrome,
                        onClick = {},
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                // Expandable Composer Body inside the same concentric housing with top+bottom progressive depth fade
                androidx.compose.animation.AnimatedVisibility(
                    visibleState = composerVisibleState,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .then(if (retainedFullHeight) Modifier.fillMaxHeight() else Modifier),
                    enter = expandVertically(
                        animationSpec = safeSizeSpec,
                        expandFrom = Alignment.Bottom,
                    ) + fadeIn(animationSpec = fadeFloatSpec),
                    exit = shrinkVertically(
                        animationSpec = safeSizeSpec,
                        shrinkTowards = Alignment.Bottom,
                    ) + fadeOut(animationSpec = fadeFloatSpec),
                ) {
                    val activeContent = retainedComposerContent
                    if (activeContent != null) {
                        val composerScrollState = rememberScrollState()
                        val fadeEdgeColor = colors.bgSurface1
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (retainedFullHeight) Modifier.fillMaxHeight() else Modifier)
                                .padding(top = if (hasConcentricSheet) 12.dp else 0.dp)
                                .verticalScrollFadeMask(
                                    topFade = 24.dp,
                                    bottomFade = embeddedNavClearance + 24.dp,
                                    fadeTop = { composerScrollState.canScrollBackward },
                                    fadeBottom = { true },
                                    edgeColor = fadeEdgeColor,
                                ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (retainedFullHeight) Modifier.fillMaxHeight() else Modifier)
                                    .verticalScroll(composerScrollState)
                                    .padding(
                                        start = safePadH,
                                        end = safePadH,
                                        top = (safePadTop - 12.dp).coerceAtLeast(8.dp),
                                        bottom = embeddedNavClearance,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                content = activeContent,
                            )
                        }
                    }
                }

                // Persistent Footer Row: Full-size 56dp FloatingNavPill & concentric 56dp Close pill
                // matching the 36dp sheetOuter curve with 8dp inset (36 - 8 = 28dp = 56dp / 2).
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = safeFooterPadH,
                            end = safeFooterPadH,
                            bottom = safePadBottom,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (hasConcentricSheet) {
                        Arrangement.spacedBy(8.dp)
                    } else {
                        Arrangement.Center
                    },
                ) {
                    FloatingNavPill(
                        selectedTab = selectedTab,
                        isComposerOpen = isComposerOpen,
                        hasConcentricSheet = hasConcentricSheet,
                        badgeCounts = badgeCounts,
                        pagerProgress = pagerProgress,
                        onSelectTab = { tab ->
                            if (isComposerOpen) {
                                onCloseComposer()
                            }
                            onSelectTab(tab)
                        },
                    )

                    if (hasConcentricSheet) {
                        Spacer(modifier = Modifier.weight(1f))

                        if (composerFooterAction != null) {
                            composerFooterAction()
                        }

                        AnimatedVisibility(
                            visible = canSubmitComposer,
                            enter = expandHorizontally(
                                animationSpec = safeSizeSpec,
                                expandFrom = Alignment.End,
                            ) + fadeIn(animationSpec = fadeFloatSpec) + scaleIn(
                                animationSpec = expandFloatSpec,
                                initialScale = 0.85f,
                            ),
                            exit = shrinkHorizontally(
                                animationSpec = safeSizeSpec,
                                shrinkTowards = Alignment.End,
                            ) + fadeOut(animationSpec = fadeFloatSpec) + scaleOut(
                                animationSpec = collapseFloatSpec,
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
                            size = TuduPillSize.FAB,
                            variant = TuduPillVariant.GHOST,
                            leadingGlyph = TuduIconGlyph.CLOSE,
                            contentColor = colors.textPrimary,
                            animationPreset = PillAnimationPreset.POP,
                            contentDescription = "Close composer",
                        )
                    } else if (renderRightCluster) {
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
                                    animationSpec = safeSizeSpec,
                                    expandFrom = Alignment.End,
                                ) + fadeIn(animationSpec = fadeFloatSpec) + scaleIn(
                                    animationSpec = expandFloatSpec,
                                    initialScale = 0.85f,
                                ),
                                exit = shrinkHorizontally(
                                    animationSpec = safeSizeSpec,
                                    shrinkTowards = Alignment.End,
                                ) + fadeOut(animationSpec = fadeFloatSpec) + scaleOut(
                                    animationSpec = collapseFloatSpec,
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
    hasConcentricSheet: Boolean,
    badgeCounts: Map<TuduTab, Int>,
    onSelectTab: (TuduTab) -> Unit,
    modifier: Modifier = Modifier,
    pagerProgress: () -> Float = { selectedTab.ordinal.toFloat() },
) {
    val colors = AppTheme.colors
    val animEngine = LocalTuduAnimationEngine.current
    val dockConfig = animEngine.dockComposer
    val pagesConfig = animEngine.pages
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val tabs = TuduTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val currentSelectedTab by rememberUpdatedState(selectedTab)
    val currentOnSelectTab by rememberUpdatedState(onSelectTab)
    val currentPagesConfig by rememberUpdatedState(pagesConfig)
    val currentReducedMotion by rememberUpdatedState(reducedMotion)
    val currentPagerProgress by rememberUpdatedState(pagerProgress)

    val lensIndex = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var activePressedTabs by remember { mutableIntStateOf(0) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    val tabLefts = remember { FloatArray(tabs.size) }
    val tabWidths = remember { FloatArray(tabs.size) }
    var tabBoundsVersion by remember { mutableIntStateOf(0) }

    // Keep normal 56dp dock height inside composer sheets so its 28dp radius concentrically
    // hugs the 36dp sheetOuter curve with 8dp inset across every composer universally.
    val targetNavHeight = TactileTokens.SpacingDp.dockNavHeight.dp
    val safeSizeSpec: FiniteAnimationSpec<IntSize> = if (reducedMotion) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 500f)
    }
    val safeDpSpec: FiniteAnimationSpec<Dp> = if (reducedMotion) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 500f)
    }
    val navHeight by animateDpAsState(
        targetValue = targetNavHeight,
        animationSpec = safeDpSpec,
        label = "floatingNavHeight",
    )
    val internalPadding = TactileTokens.SpacingDp.dockInternalPadding.dp
    val tabSize = resolveIconOnlyTabSize(navHeight = navHeight, internalPadding = internalPadding)
    val padLeftPx = with(density) { internalPadding.toPx() }

    val fadeFloatSpec = dockConfig.fadeSpring.toComposeSpec<Float>(reducedMotion)
    val isTouched = isDragging || activePressedTabs > 0
    val dockRimProfile = if (isTouched) LiquidGlassRimProfile.DROPLET else LiquidGlassRimProfile.SMOOTH
    val lensRimProfile = if (isTouched) LiquidGlassRimProfile.DROPLET else LiquidGlassRimProfile.TORIC

    fun resolveLensProgress(): Float =
        (if (isDragging) lensIndex.value else currentPagerProgress())
            .coerceIn(0f, tabs.lastIndex.toFloat())

    Box(
        modifier = modifier.defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget),
        contentAlignment = Alignment.Center,
    ) {
        TuduFrostedGlassSurface(
            modifier = Modifier.height(navHeight),
            shape = CircleShape,
            baseColor = if (hasConcentricSheet) colors.bgSurface2.copy(alpha = 0.86f) else colors.glassDockBase,
            rimColor = colors.borderOutline,
            blurRadius = AppTheme.spacing.dockGlassBlurRadius,
            rimProfile = dockRimProfile,
            cornerRadius = navHeight / 2,
            activeMotionProgress = {
                val t = resolveLensProgress()
                val frac = t - floor(t)
                val mid = (1f - abs(2f * frac - 1f)).coerceIn(0f, 1f)
                if (isTouched) maxOf(0.65f, mid) else mid
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .onSizeChanged { rowWidthPx = it.width.toFloat() },
            ) {
                // Active Tab Liquid Glass Lens (TORIC at rest, DROPLET on touch-down/drag)
                // Driven strictly in Layout + Draw phases reading pagerProgress() directly.
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .layout { measurable, _ ->
                            @Suppress("UNUSED_VARIABLE")
                            val boundsTick = tabBoundsVersion
                            val currentT = resolveLensProgress()
                            val lo = floor(currentT).toInt().coerceIn(0, tabs.lastIndex)
                            val hi = ceil(currentT).toInt().coerceIn(0, tabs.lastIndex)
                            val f = currentT - lo
                            val loW = tabWidths[lo]
                            val hiW = tabWidths[hi]
                            val wPx = if (loW > 0f && hiW > 0f) {
                                (loW + (hiW - loW) * f).roundToInt().coerceAtLeast(0)
                            } else {
                                0
                            }
                            val hPx = tabSize.roundToPx().coerceAtLeast(0)
                            val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                            layout(wPx, hPx) {
                                placeable.place(0, 0)
                            }
                        }
                        .graphicsLayer {
                            @Suppress("UNUSED_VARIABLE")
                            val boundsTick = tabBoundsVersion
                            val currentT = resolveLensProgress()
                            val lo = floor(currentT).toInt().coerceIn(0, tabs.lastIndex)
                            val hi = ceil(currentT).toInt().coerceIn(0, tabs.lastIndex)
                            val f = currentT - lo
                            val hasBounds = tabWidths[lo] > 0f && tabWidths[hi] > 0f
                            alpha = if (hasBounds) 1f else 0f
                            val x = tabLefts[lo] + (tabLefts[hi] - tabLefts[lo]) * f
                            translationX = padLeftPx + x
                            if (!reducedMotion) {
                                val mid = (1f - abs(2f * f - 1f)).coerceIn(0f, 1f)
                                val dragBoost = if (isTouched) 0.04f else 0f
                                scaleX = 1f + dragBoost + mid * (pagesConfig.maxLiquidStretchX - 1f)
                            }
                        }
                        .liquidGlassSurface(
                            shape = CircleShape,
                            baseColor = colors.glassActiveLens,
                            rimColor = colors.borderOutline,
                            borderWidth = 1.dp,
                            blurRadius = 0.dp,
                            rimProfile = lensRimProfile,
                            cornerRadius = tabSize / 2,
                            activeMotionProgress = {
                                val currentT = resolveLensProgress()
                                val f = currentT - floor(currentT)
                                val mid = (1f - abs(2f * f - 1f)).coerceIn(0f, 1f)
                                if (isTouched) maxOf(0.65f, mid) else mid
                            },
                        ),
                )

                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = internalPadding)
                        .pointerInput(tabs.size) {
                            var lastCrossedIndex = selectedIndex
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    val startT = currentPagerProgress().coerceIn(0f, tabs.lastIndex.toFloat())
                                    scope.launch { lensIndex.snapTo(startT) }
                                    isDragging = true
                                    lastCrossedIndex = startT.roundToInt().coerceIn(0, tabs.lastIndex)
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
                                        performTactileOrLegacyHaptic(
                                            tactileHaptics,
                                            legacyHaptics,
                                            currentPagesConfig.tabChangeHaptic,
                                        )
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
                                            animationSpec = currentPagesConfig.navLensSpring.toComposeSpec(currentReducedMotion),
                                        )
                                        isDragging = false
                                    }
                                },
                                onDragCancel = {
                                    val targetIndex = currentSelectedTab.ordinal.coerceIn(0, tabs.lastIndex)
                                    scope.launch {
                                        lensIndex.animateTo(
                                            targetValue = targetIndex.toFloat(),
                                            animationSpec = currentPagesConfig.navLensSpring.toComposeSpec(currentReducedMotion),
                                        )
                                        isDragging = false
                                    }
                                },
                            )
                        }
                        .animateContentSize(animationSpec = safeSizeSpec),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = tab == selectedTab
                        val showLabel = isSelected && !isComposerOpen
                        val badgeCount = badgeCounts[tab] ?: 0
                        val interactionSource = remember(tab) { MutableInteractionSource() }
                        val isTabPressed by interactionSource.collectIsPressedAsState()
                        val fg = if (isSelected) colors.textPrimary else colors.textMuted

                        LaunchedEffect(isTabPressed) {
                            if (isTabPressed) {
                                activePressedTabs += 1
                            } else {
                                activePressedTabs = (activePressedTabs - 1).coerceAtLeast(0)
                            }
                        }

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
                                        performTactileOrLegacyHaptic(
                                            tactileHaptics,
                                            legacyHaptics,
                                            pagesConfig.tabChangeHaptic,
                                        )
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
                                        animationSpec = safeSizeSpec,
                                        expandFrom = Alignment.Start,
                                    ) + fadeIn(animationSpec = fadeFloatSpec),
                                    exit = shrinkHorizontally(
                                        animationSpec = safeSizeSpec,
                                        shrinkTowards = Alignment.Start,
                                    ) + fadeOut(animationSpec = fadeFloatSpec),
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
    val dockConfig = LocalTuduAnimationEngine.current.dockComposer
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val morphProgressState = animateFloatAsState(
        targetValue = if (isComposerOpen) 1f else 0f,
        animationSpec = if (isComposerOpen) {
            dockConfig.expandSpring.toComposeSpec(reducedMotion)
        } else {
            dockConfig.collapseSpring.toComposeSpec(reducedMotion)
        },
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
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, dockConfig.detentHaptic)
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
        rimProfile = if (isPressed) LiquidGlassRimProfile.DROPLET else LiquidGlassRimProfile.SMOOTH,
        cornerRadius = diameter / 2,
        activeMotionProgress = { if (isPressed) 1f else 0f },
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
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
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
                rimProfile = LiquidGlassRimProfile.SMOOTH,
                cornerRadius = 24.dp,
            )
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                role = Role.Button,
                onClick = {
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.PRESS_GLASS)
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
                        performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.DETENT_TICK)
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
