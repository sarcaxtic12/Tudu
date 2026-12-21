package com.hyder.tudu.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.overlay.TuduOverlayModal
import com.hyder.tudu.tactile.compose.shape.ProvideConcentricContainerRadius
import com.hyder.tudu.tactile.tokens.TactileTokens

/**
 * Draw-phase deferred vertical progressive fade mask for scrollable sheet & composer bodies.
 * Pass [fadeTop] / [fadeBottom] lambdas (e.g. `{ scrollState.canScrollBackward }`) so edges
 * remain crisp when anchored at rest and fade smoothly as content scrolls under headers/footers.
 */
fun Modifier.verticalScrollFadeMask(
    topFade: Dp = 12.dp,
    bottomFade: Dp = 16.dp,
    fadeTop: () -> Boolean = { true },
    fadeBottom: () -> Boolean = { true },
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val h = size.height
        val applyTop = fadeTop() && topFade > 0.dp
        val applyBottom = fadeBottom() && bottomFade > 0.dp
        if (h > 1f && (applyTop || applyBottom)) {
            val topFadePx = if (applyTop) topFade.toPx().coerceAtMost(h * 0.2f) else 0f
            val bottomFadePx = if (applyBottom) bottomFade.toPx().coerceAtMost(h * 0.35f) else 0f
            val topStop = (topFadePx / h).coerceIn(0f, 0.45f)
            val bottomStop = (1f - bottomFadePx / h).coerceIn(topStop, 1f)
            val topColor = if (applyTop) Color.Transparent else Color.Black
            val bottomColor = if (applyBottom) Color.Transparent else Color.Black
            drawRect(
                brush = Brush.verticalGradient(
                    0f to topColor,
                    topStop to Color.Black,
                    bottomStop to Color.Black,
                    1f to bottomColor,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }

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
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalSpacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AppTheme.colors
    val backdropInteractionSource = remember { MutableInteractionSource() }
    val sheetInteractionSource = remember { MutableInteractionSource() }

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
                    ),
                shape = AppTheme.shapes.sheetOuter,
                baseColor = colors.bgSurface1.copy(alpha = if (dimBackdrop) 0.94f else 0.86f),
                rimColor = colors.borderOutline,
                borderWidth = 2.dp,
                // Root backdrop is already blurred/dimmed when dimBackdrop = true; skipping
                // redundant full-screen per-frame re-blur keeps sheet open/close locked at 120 FPS.
                blurRadius = if (dimBackdrop) 0.dp else AppTheme.spacing.dockGlassBlurRadius,
                cornerRadius = TactileTokens.RadiusDp.sheetOuter.dp,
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
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(colors.textMuted.copy(alpha = 0.40f), CircleShape),
                                )
                            }
                        }
                        content()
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
                baseColor = colors.bgSurface1.copy(alpha = 0.90f),
                rimColor = rimColor,
                borderWidth = borderWidth,
                blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                cornerRadius = cornerRadius,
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
