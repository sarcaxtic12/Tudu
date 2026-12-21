package com.hyder.tudu.tactile.compose.shape

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.hyder.tudu.tactile.physics.G2CornerSpec
import com.hyder.tudu.tactile.physics.G2SquircleGeometry
import com.hyder.tudu.tactile.tokens.TactileTokens

/**
 * Exact G2 curvature-continuous rounded-rectangle (squircle) [Shape] backed by [G2SquircleGeometry].
 */
@Immutable
class ContinuousSquircleShape(
    val topStart: Dp,
    val topEnd: Dp,
    val bottomEnd: Dp,
    val bottomStart: Dp,
    val smoothing: Float = TactileTokens.Shape.cornerSmoothing,
) : Shape {

    constructor(
        radius: Dp,
        smoothing: Float = TactileTokens.Shape.cornerSmoothing,
    ) : this(
        topStart = radius,
        topEnd = radius,
        bottomEnd = radius,
        bottomStart = radius,
        smoothing = smoothing,
    )

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(size.toRect())
        }

        val topLeftDp = if (layoutDirection == LayoutDirection.Ltr) topStart else topEnd
        val topRightDp = if (layoutDirection == LayoutDirection.Ltr) topEnd else topStart
        val bottomRightDp = if (layoutDirection == LayoutDirection.Ltr) bottomEnd else bottomStart
        val bottomLeftDp = if (layoutDirection == LayoutDirection.Ltr) bottomStart else bottomEnd

        val topLeftPx = with(density) { topLeftDp.toPx() }.coerceAtLeast(0f)
        val topRightPx = with(density) { topRightDp.toPx() }.coerceAtLeast(0f)
        val bottomRightPx = with(density) { bottomRightDp.toPx() }.coerceAtLeast(0f)
        val bottomLeftPx = with(density) { bottomLeftDp.toPx() }.coerceAtLeast(0f)

        if (topLeftPx <= 0f && topRightPx <= 0f && bottomRightPx <= 0f && bottomLeftPx <= 0f) {
            return Outline.Rectangle(size.toRect())
        }

        val geometry = G2SquircleGeometry.resolveRoundedRect(
            width = size.width.toDouble(),
            height = size.height.toDouble(),
            topStart = topLeftPx.toDouble(),
            topEnd = topRightPx.toDouble(),
            bottomEnd = bottomRightPx.toDouble(),
            bottomStart = bottomLeftPx.toDouble(),
            smoothing = smoothing.coerceIn(0f, 1f).toDouble(),
        )

        val path = Path().apply {
            moveTo(geometry.topStart.p0.x.toFloat(), geometry.topStart.p0.y.toFloat())
            addCorner(geometry.topStart, isFirst = true)
            addCorner(geometry.topEnd, isFirst = false)
            addCorner(geometry.bottomEnd, isFirst = false)
            addCorner(geometry.bottomStart, isFirst = false)
            close()
        }

        return Outline.Generic(path)
    }

    private fun Path.addCorner(corner: G2CornerSpec, isFirst: Boolean) {
        if (!isFirst) {
            lineTo(corner.p0.x.toFloat(), corner.p0.y.toFloat())
        }
        if (corner.radius <= 0.0) {
            return
        }

        val hasSmoothing = corner.effectiveSmoothing > 0.0
        if (hasSmoothing) {
            cubicTo(
                x1 = corner.p1.x.toFloat(),
                y1 = corner.p1.y.toFloat(),
                x2 = corner.p2.x.toFloat(),
                y2 = corner.p2.y.toFloat(),
                x3 = corner.p3.x.toFloat(),
                y3 = corner.p3.y.toFloat(),
            )
        }

        if (corner.arcSweepAngleDeg > ARC_SWEEP_EPSILON) {
            val r = corner.radius.toFloat()
            val cx = corner.arcCenter.x.toFloat()
            val cy = corner.arcCenter.y.toFloat()
            arcTo(
                rect = Rect(
                    left = cx - r,
                    top = cy - r,
                    right = cx + r,
                    bottom = cy + r,
                ),
                startAngleDegrees = corner.arcStartAngleDeg.toFloat(),
                sweepAngleDegrees = corner.arcSweepAngleDeg.toFloat(),
                forceMoveTo = false,
            )
        }

        if (hasSmoothing) {
            cubicTo(
                x1 = corner.q1.x.toFloat(),
                y1 = corner.q1.y.toFloat(),
                x2 = corner.q2.x.toFloat(),
                y2 = corner.q2.y.toFloat(),
                x3 = corner.q3.x.toFloat(),
                y3 = corner.q3.y.toFloat(),
            )
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContinuousSquircleShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + smoothing.hashCode()
        return result
    }

    override fun toString(): String =
        "ContinuousSquircleShape(topStart=$topStart, topEnd=$topEnd, bottomEnd=$bottomEnd, bottomStart=$bottomStart, smoothing=$smoothing)"

    private companion object {
        const val ARC_SWEEP_EPSILON: Double = 1e-4
    }
}
