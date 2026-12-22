package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.glass.curvedScrollEdgeFade
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.overlay.TuduOverlayModal
import com.hyder.tudu.tactile.compose.shape.ProvideConcentricContainerRadius
import com.hyder.tudu.tactile.compose.shape.resolveConcentricRadius
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.physics.HyperbolicRubberBand
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlinx.coroutines.launch

/**
 * Engine-backed curved progressive alpha dissolution & depth blur for scrollable sheet bodies,
 * delegating directly to `:tactile:compose`'s `Modifier.Node` [curvedScrollEdgeFade].
 *
 * Uses zero opaque color rectangles so live frosted Liquid Glass backdrops shine through cleanly
 * across Obsidian Charcoal and Light Porcelain themes.
 */
fun Modifier.verticalScrollFadeMask(
    topFade: Dp = 16.dp,
    bottomFade: Dp = 20.dp,
    fadeTop: () -> Boolean = { true },
    fadeBottom: () -> Boolean = { true },
    @Suppress("UNUSED_PARAMETER") edgeColor: Color = Color.Unspecified,
    topCornerRadius: Dp = 0.dp,
    bottomCornerRadius: Dp = Dp.Unspecified,
    followContainerCurves: Boolean = true,
    edgeBlurRadius: Dp = 3.5.dp,
): Modifier = this.curvedScrollEdgeFade(
    topFade = topFade,
    bottomFade = bottomFade,
    topFadeProgress = { if (fadeTop()) 1f else 0f },
    bottomFadeProgress = { if (fadeBottom()) 1f else 0f },
    topCornerRadius = topCornerRadius,
    bottomCornerRadius = bottomCornerRadius,
    followContainerCurves = followContainerCurves,
    edgeBlurRadius = edgeBlurRadius,
)

/**
 * Smooth [ScrollState]-bound curved progressive edge fade for scrollable sheet columns.
 */
fun Modifier.verticalScrollFadeMask(
    scrollState: ScrollState,
    topFade: Dp = 16.dp,
    bottomFade: Dp = 20.dp,
    topCornerRadius: Dp = 0.dp,
    bottomCornerRadius: Dp = Dp.Unspecified,
    followContainerCurves: Boolean = true,
    edgeBlurRadius: Dp = 3.5.dp,
): Modifier = this.curvedScrollEdgeFade(
    scrollState = scrollState,
    topFade = topFade,
    bottomFade = bottomFade,
    topCornerRadius = topCornerRadius,
    bottomCornerRadius = bottomCornerRadius,
    followContainerCurves = followContainerCurves,
    edgeBlurRadius = edgeBlurRadius,
)

/**
 * Smooth [LazyListState]-bound curved progressive edge fade for scrollable sheet lazy lists.
 */
fun Modifier.verticalScrollFadeMask(
    lazyListState: LazyListState,
    topFade: Dp = 16.dp,
    bottomFade: Dp = 20.dp,
    topCornerRadius: Dp = 0.dp,
    bottomCornerRadius: Dp = Dp.Unspecified,
    followContainerCurves: Boolean = true,
    edgeBlurRadius: Dp = 3.5.dp,
): Modifier = this.curvedScrollEdgeFade(
    lazyListState = lazyListState,
    topFade = topFade,
    bottomFade = bottomFade,
    topCornerRadius = topCornerRadius,
    bottomCornerRadius = bottomCornerRadius,
    followContainerCurves = followContainerCurves,
    edgeBlurRadius = edgeBlurRadius,
)

/**
 * Universal floating concentric Liquid Glass modal sheet routed through [TuduOverlayModal].
 *
 * Guarantees:
 * - Root-scoped rendering above the live glass backdrop with [TuduAnimationEngine.popups]
 *   spring choreography, open haptics, and predictive back layering above anchored dropdowns.
 * - Real 4-tier AGSL/SkSL frosted blur via [TuduFrostedGlassSurface], honoring Light Porcelain
 *   APCA scrim floors and user-selected Glass Clarity (`Regular | Tinted | Solid`).
 * - Concentric `36dp` [AppTheme.shapes.sheetOuter] shell with [ProvideConcentricContainerRadius].
 * - Full `statusBarsPadding()`, `navigationBarsPadding()`, and `imePadding()` clearance so
 *   sheet headers never clip under the status bar or soft keyboard.
 */
@Composable
fun TuduFloatingSheetModal(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeightFraction: Float? = 0.86f,
    dimBackdrop: Boolean = true,
    dismissOnBackdropTap: Boolean = true,
    showDragHandle: Boolean = true,
    opaque: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalSpacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AppTheme.colors
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val innerConcentricRadius = resolveConcentricRadius(
        outerRadius = TactileTokens.RadiusDp.sheetOuter.dp,
        padding = minOf(
            contentPadding.calculateLeftPadding(layoutDirection),
            contentPadding.calculateRightPadding(layoutDirection),
        ),
    )
    val scope = rememberCoroutineScope()
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val popupsConfig = LocalTuduAnimationEngine.current.popups
    val backdropInteractionSource = remember { MutableInteractionSource() }
    val sheetInteractionSource = remember { MutableInteractionSource() }
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val upwardRubberDimPx = with(density) { 120.dp.toPx() }
    val currentOnDismiss = rememberUpdatedState(onDismiss)

    TuduOverlayModal(
        onDismissRequest = if (dismissOnBackdropTap) onDismiss else ({}),
        dimBackdrop = dimBackdrop,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = backdropInteractionSource,
                    indication = null,
                    enabled = dismissOnBackdropTap,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            TuduFrostedGlassSurface(
                modifier = modifier
                    .fillMaxWidth()
                    .then(
                        if (maxHeightFraction != null) {
                            Modifier.fillMaxHeight(maxHeightFraction)
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        translationY = dragOffsetY.value
                    },
                shape = AppTheme.shapes.sheetOuter,
                baseColor = colors.bgSurface1.copy(alpha = if (opaque) 1f else if (dimBackdrop) 0.94f else 0.86f),
                rimColor = colors.borderOutline,
                borderWidth = 2.dp,
                // Root backdrop is already blurred/dimmed when dimBackdrop = true; skipping
                // redundant full-screen per-frame re-blur keeps sheet open/close & scroll at 120 FPS.
                blurRadius = if (dimBackdrop || opaque) 0.dp else AppTheme.spacing.dockGlassBlurRadius,
                cornerRadius = TactileTokens.RadiusDp.sheetOuter.dp,
                opaque = opaque,
                contentAlignment = Alignment.TopStart,
            ) {
                ProvideConcentricContainerRadius(TactileTokens.RadiusDp.sheetOuter.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (maxHeightFraction != null) {
                                    Modifier.fillMaxHeight()
                                } else {
                                    Modifier
                                },
                            )
                            .clickable(
                                interactionSource = sheetInteractionSource,
                                indication = null,
                                onClick = {},
                            )
                            .padding(contentPadding),
                        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                    ) {
                        if (showDragHandle) {
                            val dragMod = if (dismissOnBackdropTap) {
                                Modifier.pointerInput(dismissThresholdPx) {
                                    var totalDrag = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = { totalDrag = dragOffsetY.value },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            totalDrag += dragAmount
                                            val visualOffset = if (totalDrag >= 0f) {
                                                totalDrag
                                            } else {
                                                HyperbolicRubberBand.clamp(
                                                    totalDrag.toDouble(),
                                                    upwardRubberDimPx.toDouble(),
                                                ).toFloat()
                                            }
                                            scope.launch { dragOffsetY.snapTo(visualOffset) }
                                        },
                                        onDragEnd = {
                                            if (dragOffsetY.value >= dismissThresholdPx) {
                                                performTactileOrLegacyHaptic(
                                                    tactileHaptics,
                                                    legacyHaptics,
                                                    HapticToken.DETENT_TICK,
                                                )
                                                currentOnDismiss.value()
                                            } else {
                                                scope.launch {
                                                    dragOffsetY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = popupsConfig.enterSpatialSpring.toComposeSpec(reducedMotion),
                                                    )
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            scope.launch {
                                                dragOffsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = popupsConfig.enterSpatialSpring.toComposeSpec(reducedMotion),
                                                )
                                            }
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(dragMod)
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(40.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(colors.textMuted.copy(alpha = 0.45f), CircleShape),
                                )
                            }
                        }
                        ProvideConcentricContainerRadius(innerConcentricRadius) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Universal centered concentric Liquid Glass dialog routed through [TuduOverlayModal].
 *
 * Shares the same Tactile Engine guarantees as [TuduFloatingSheetModal]:
 * - Root-scoped rendering above the live glass backdrop with [TuduAnimationEngine.popups]
 *   spring choreography, open haptics, and predictive back.
 * - Real 4-tier AGSL/SkSL frosted blur via [TuduFrostedGlassSurface] with matching [cornerRadius]
 *   and [ProvideConcentricContainerRadius].
 * - Full `statusBarsPadding()`, `navigationBarsPadding()`, and `imePadding()` clearance so
 *   typed confirmation dialogs never clip under the status bar or soft keyboard.
 */
@Composable
fun TuduFloatingDialogModal(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AppTheme.shapes.sheetOuter,
    cornerRadius: Dp = TactileTokens.RadiusDp.sheetOuter.dp,
    rimColor: Color = AppTheme.colors.borderOutline,
    borderWidth: Dp = 1.dp,
    dimBackdrop: Boolean = true,
    dismissOnBackdropTap: Boolean = true,
    opaque: Boolean = false,
    horizontalPadding: Dp = 24.dp,
    maxWidth: Dp = 420.dp,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    verticalSpacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AppTheme.colors
    val backdropInteractionSource = remember { MutableInteractionSource() }
    val dialogInteractionSource = remember { MutableInteractionSource() }

    TuduOverlayModal(
        onDismissRequest = if (dismissOnBackdropTap) onDismiss else ({}),
        dimBackdrop = dimBackdrop,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = backdropInteractionSource,
                    indication = null,
                    enabled = dismissOnBackdropTap,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = horizontalPadding, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            TuduFrostedGlassSurface(
                modifier = modifier
                    .fillMaxWidth()
                    .widthIn(max = maxWidth),
                shape = shape,
                baseColor = colors.bgSurface1.copy(alpha = if (opaque) 1f else 0.94f),
                rimColor = rimColor,
                borderWidth = borderWidth,
                blurRadius = if (dimBackdrop || opaque) 0.dp else AppTheme.spacing.dockGlassBlurRadius,
                cornerRadius = cornerRadius,
                opaque = opaque,
                contentAlignment = Alignment.TopStart,
            ) {
                ProvideConcentricContainerRadius(cornerRadius) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = dialogInteractionSource,
                                indication = null,
                                onClick = {},
                            )
                            .padding(contentPadding),
                        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                        content = content,
                    )
                }
            }
        }
    }
}
