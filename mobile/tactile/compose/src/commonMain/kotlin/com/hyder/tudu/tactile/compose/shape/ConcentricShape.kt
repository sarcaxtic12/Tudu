package com.hyder.tudu.tactile.compose.shape

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.tokens.TactileTokens

val LocalConcentricContainerRadius = compositionLocalOf { 0.dp }

@Composable
fun ProvideConcentricContainerRadius(
    radius: Dp,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalConcentricContainerRadius provides radius,
        content = content,
    )
}

/**
 * Enforces concentric curvature invariance:
 * `R_inner = max(minFallbackRadius, outerRadius - padding)`.
 */
fun resolveConcentricRadius(
    outerRadius: Dp,
    padding: Dp,
    minFallbackRadius: Dp = TactileTokens.Shape.concentricFallbackMinDp.dp,
): Dp {
    val candidate = outerRadius - padding
    return if (candidate > minFallbackRadius) candidate else minFallbackRadius
}

/**
 * Enforces inverse concentric curvature invariance for cards or shells wrapping rounded or
 * pill-shaped children:
 * `R_outer = innerRadius + padding`.
 */
fun resolveConcentricOuterRadius(
    innerRadius: Dp,
    padding: Dp,
): Dp = innerRadius.coerceAtLeast(0.dp) + padding.coerceAtLeast(0.dp)

/**
 * Remembers a [ContinuousSquircleShape] derived concentrically from [LocalConcentricContainerRadius].
 *
 * When [isUniform] is false, applies the concentric radius to the top corners only (sheet/arch geometry).
 */
@Composable
fun rememberConcentricShape(
    padding: Dp,
    minFallbackRadius: Dp = TactileTokens.Shape.concentricFallbackMinDp.dp,
    isUniform: Boolean = true,
    smoothing: Float = TactileTokens.Shape.cornerSmoothing,
): Shape {
    val outerRadius = LocalConcentricContainerRadius.current
    val resolvedRadius = resolveConcentricRadius(
        outerRadius = outerRadius,
        padding = padding,
        minFallbackRadius = minFallbackRadius,
    )
    return remember(resolvedRadius, isUniform, smoothing) {
        if (isUniform) {
            ContinuousSquircleShape(
                radius = resolvedRadius,
                smoothing = smoothing,
            )
        } else {
            ContinuousSquircleShape(
                topStart = resolvedRadius,
                topEnd = resolvedRadius,
                bottomEnd = 0.dp,
                bottomStart = 0.dp,
                smoothing = smoothing,
            )
        }
    }
}

/**
 * Remembers an outer [ContinuousSquircleShape] that hugs rounded or full-pill children
 * concentrically (`R_outer = innerRadius + padding`).
 */
@Composable
fun rememberConcentricOuterShape(
    innerRadius: Dp,
    padding: Dp,
    smoothing: Float = TactileTokens.Shape.cornerSmoothing,
): Shape {
    val outerRadius = resolveConcentricOuterRadius(
        innerRadius = innerRadius,
        padding = padding,
    )
    return remember(outerRadius, smoothing) {
        ContinuousSquircleShape(
            radius = outerRadius,
            smoothing = smoothing,
        )
    }
}
