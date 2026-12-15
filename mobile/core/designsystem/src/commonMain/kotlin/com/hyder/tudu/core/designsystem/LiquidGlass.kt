package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Flat matte 2D content surface with 1dp hairline border and zero drop shadow.
 */
@Composable
fun Modifier.matteSurface(
    shape: Shape = AppTheme.shapes.card,
    containerColor: Color = AppTheme.colors.bgSurfaceLow,
    borderColor: Color = AppTheme.colors.borderHairline,
    borderWidth: Dp = 1.dp,
): Modifier = this
    .clip(shape)
    .background(containerColor, shape)
    .border(borderWidth, borderColor, shape)

/**
 * Selective Liquid Glass surface reserved for navigation chrome, trays, and modal overlays.
 * Uses drawWithCache for a frosted sheen + 1dp top specular highlight rim (never blurs child text).
 * Degrades gracefully to a higher-opacity matte frosted surface when Reduced Transparency is enabled
 * or on older Android versions without blur support.
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape = AppTheme.shapes.dockOuter,
    baseColor: Color = AppTheme.colors.glassDockBase,
    rimColor: Color = AppTheme.colors.borderGlassRim,
    isDark: Boolean = AppTheme.colors.isDark,
    reducedTransparency: Boolean = LocalReducedTransparency.current,
    supportsGlassBlur: Boolean = LocalSupportsGlassBlur.current,
): Modifier {
    val effectiveAlpha = when {
        reducedTransparency -> 0.96f
        !supportsGlassBlur -> (baseColor.alpha + 0.16f).coerceAtMost(0.94f)
        else -> baseColor.alpha
    }
    val resolvedBase = baseColor.copy(alpha = effectiveAlpha)
    val topSheen = if (isDark) Color.White.copy(alpha = if (reducedTransparency) 0.03f else 0.07f)
    else Color.White.copy(alpha = if (reducedTransparency) 0.18f else 0.42f)
    val bottomShade = if (isDark) Color.Black.copy(alpha = 0.16f) else Color(0x12151C27)

    return this
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val frostBrush = Brush.verticalGradient(
                0f to topSheen,
                0.35f to Color.Transparent,
                1f to bottomShade,
            )
            val rimStroke = Stroke(width = 1.dp.toPx())
            onDrawBehind {
                drawOutline(outline = outline, color = resolvedBase)
                drawOutline(outline = outline, brush = frostBrush)
                drawOutline(outline = outline, color = rimColor, style = rimStroke)
                // Crisp top specular highlight line
                drawLine(
                    color = rimColor.copy(alpha = (rimColor.alpha * 1.35f).coerceAtMost(0.9f)),
                    start = Offset(x = size.width * 0.06f, y = 0.5.dp.toPx()),
                    end = Offset(x = size.width * 0.94f, y = 0.5.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
}

/**
 * Tactile pill press physics (0.97f scale via spatialFast) + 8% ink-wash in draw phase.
 * Defers animated reads strictly to Layout/Draw phases via graphicsLayer / drawWithCache.
 */
fun Modifier.pillPressFeedback(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val motion = AppTheme.motion
    val inkColor = if (AppTheme.colors.isDark) Color.White else Color.Black

    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = motion.resolve(motion.spatialFast),
        label = "pillPressScale",
    )
    val inkAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.08f else 0f,
        animationSpec = motion.resolve(motion.effectsFast),
        label = "pillPressInk",
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithCache {
            onDrawWithContent {
                drawContent()
                if (inkAlpha > 0.001f) {
                    drawRect(color = inkColor.copy(alpha = inkAlpha))
                }
            }
        }
}
