package com.hyder.tudu.tactile.physics

import kotlin.math.ln

/**
 * Exponential momentum decay projection matching iOS UIScrollView deceleration rates
 * and bridging to Compose spline-based decay friction multipliers.
 */
object ExponentialDecayProjector {
    const val IOS_NORMAL_RATE: Double = 0.998
    const val IOS_FAST_RATE: Double = 0.990

    private const val COMPOSE_DECAY_FRICTION_BASE: Double = 4.2

    fun decayConstantLambda(decelerationRate: Double): Double {
        require(decelerationRate > 0.0 && decelerationRate < 1.0 && decelerationRate.isFinite()) {
            "decelerationRate must be in (0.0, 1.0), got $decelerationRate"
        }
        return -1000.0 * ln(decelerationRate)
    }

    fun projectedDistance(
        initialVelocity: Double,
        decelerationRate: Double = IOS_NORMAL_RATE,
    ): Double {
        require(initialVelocity.isFinite()) { "initialVelocity must be finite" }
        return initialVelocity / decayConstantLambda(decelerationRate)
    }

    fun project(
        initialPosition: Double,
        initialVelocity: Double,
        decelerationRate: Double = IOS_NORMAL_RATE,
    ): Double {
        require(initialPosition.isFinite()) { "initialPosition must be finite" }
        return initialPosition + projectedDistance(initialVelocity, decelerationRate)
    }

    fun composeFrictionMultiplier(decelerationRate: Double): Float {
        return (decayConstantLambda(decelerationRate) / COMPOSE_DECAY_FRICTION_BASE).toFloat()
    }
}
