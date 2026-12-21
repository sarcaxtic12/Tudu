package com.hyder.tudu.tactile.physics

import kotlin.math.abs
import kotlin.math.min

/**
 * Signed hyperbolic rubber-band overdrag clamp and its exact inverse, matching
 * iOS UIScrollView's asymptotic resistance curve f(x) = (x * d * c) / (d + c * x).
 */
object HyperbolicRubberBand {
    const val DEFAULT_COEFFICIENT: Double = 0.55

    private const val ASYMPTOTE_GUARD_EPSILON: Double = 1e-9

    fun clamp(
        offset: Double,
        dimension: Double,
        coefficient: Double = DEFAULT_COEFFICIENT,
    ): Double {
        require(offset.isFinite()) { "offset must be finite" }
        require(dimension > 0.0 && dimension.isFinite()) {
            "dimension must be finite and > 0.0, got $dimension"
        }
        require(coefficient > 0.0 && coefficient.isFinite()) {
            "coefficient must be finite and > 0.0, got $coefficient"
        }

        if (offset == 0.0) return 0.0
        val absOffset = abs(offset)
        val magnitude = (absOffset * dimension * coefficient) / (dimension + coefficient * absOffset)
        return if (offset < 0.0) -magnitude else magnitude
    }

    fun invert(
        visualOffset: Double,
        dimension: Double,
        coefficient: Double = DEFAULT_COEFFICIENT,
    ): Double {
        require(visualOffset.isFinite()) { "visualOffset must be finite" }
        require(dimension > 0.0 && dimension.isFinite()) {
            "dimension must be finite and > 0.0, got $dimension"
        }
        require(coefficient > 0.0 && coefficient.isFinite()) {
            "coefficient must be finite and > 0.0, got $coefficient"
        }

        if (visualOffset == 0.0) return 0.0
        val maxVisual = dimension * (1.0 - ASYMPTOTE_GUARD_EPSILON)
        val clampedAbs = min(abs(visualOffset), maxVisual)
        val magnitude = (clampedAbs * dimension) / (coefficient * (dimension - clampedAbs))
        return if (visualOffset < 0.0) -magnitude else magnitude
    }
}
