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
