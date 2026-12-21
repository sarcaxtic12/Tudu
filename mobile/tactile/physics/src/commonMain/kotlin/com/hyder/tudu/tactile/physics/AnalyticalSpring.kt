package com.hyder.tudu.tactile.physics

import com.hyder.tudu.tactile.tokens.SpringTokenSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class SpringState(
    val position: Double,
    val velocity: Double,
)

data class SwiftUiSpringParams(
    val durationSeconds: Double,
    val bounce: Double,
)

/**
 * Exact closed-form unit-mass (m = 1.0) damped harmonic oscillator.
 *
 * Evaluates all three damping regimes (underdamped, critically damped, overdamped)
 * analytically so stepping is frame-rate invariant (semigroup property) and preserves
 * C1 position/velocity continuity on mid-flight retargeting.
 */
data class AnalyticalSpring(
    val dampingRatio: Double,
    val stiffness: Double,
) {
    init {
        require(dampingRatio >= 0.0 && dampingRatio.isFinite()) {
            "dampingRatio must be finite and >= 0.0, got $dampingRatio"
        }
        require(stiffness > 0.0 && stiffness.isFinite()) {
            "stiffness must be finite and > 0.0, got $stiffness"
        }
    }

    val naturalFrequency: Double
        get() = sqrt(stiffness)

    fun toSwiftUi(): SwiftUiSpringParams {
        val durationSeconds = (2.0 * PI) / naturalFrequency
        val bounce = if (dampingRatio <= 1.0) {
            1.0 - dampingRatio
        } else {
            (1.0 / dampingRatio) - 1.0
        }
        return SwiftUiSpringParams(
            durationSeconds = durationSeconds,
            bounce = bounce,
        )
    }

    fun evaluate(
        initialPosition: Double,
        initialVelocity: Double,
        target: Double,
        elapsedSeconds: Double,
    ): SpringState {
        require(initialPosition.isFinite()) { "initialPosition must be finite" }
        require(initialVelocity.isFinite()) { "initialVelocity must be finite" }
        require(target.isFinite()) { "target must be finite" }
        require(elapsedSeconds >= 0.0 && elapsedSeconds.isFinite()) {
            "elapsedSeconds must be finite and >= 0.0, got $elapsedSeconds"
        }

        if (elapsedSeconds == 0.0) {
            return SpringState(position = initialPosition, velocity = initialVelocity)
        }

        val x0 = initialPosition - target
        val v0 = initialVelocity
        val omegaN = naturalFrequency
        val zeta = dampingRatio
        val t = elapsedSeconds

        val x: Double
        val v: Double

        when {
            abs(zeta - 1.0) < CRITICAL_DAMPING_EPSILON -> {
                // Critically damped: x(t) = (A + B*t) * e^(-omegaN * t)
                val a = x0
                val b = v0 + omegaN * x0
                val decay = exp(-omegaN * t)
                x = (a + b * t) * decay
                v = (v0 - omegaN * b * t) * decay
            }

            zeta < 1.0 -> {
                // Underdamped: x(t) = e^(-zeta*omegaN*t) * (A*cos(omegaD*t) + B*sin(omegaD*t))
                val omegaD = omegaN * sqrt(1.0 - zeta * zeta)
                val decayRate = zeta * omegaN
                val a = x0
                val b = (v0 + decayRate * x0) / omegaD
                val decay = exp(-decayRate * t)
                val angle = omegaD * t
                val cosVal = cos(angle)
                val sinVal = sin(angle)
                x = decay * (a * cosVal + b * sinVal)
                v = decay * (v0 * cosVal - (decayRate * b + omegaD * a) * sinVal)
            }

            else -> {
                // Overdamped: x(t) = c1*e^(r1*t) + c2*e^(r2*t), with r1, r2 < 0
                val gamma = omegaN * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omegaN + gamma
                val r2 = -zeta * omegaN - gamma
                val c1 = (v0 - r2 * x0) / (2.0 * gamma)
                val c2 = x0 - c1
                val e1 = exp(r1 * t)
                val e2 = exp(r2 * t)
                x = c1 * e1 + c2 * e2
                v = c1 * r1 * e1 + c2 * r2 * e2
            }
        }

        return SpringState(position = target + x, velocity = v)
    }

    fun isSettled(
        state: SpringState,
        target: Double,
        positionTolerance: Double = 1e-3,
        velocityTolerance: Double = 1e-3,
    ): Boolean {
        require(positionTolerance >= 0.0 && positionTolerance.isFinite()) {
            "positionTolerance must be finite and >= 0.0"
        }
        require(velocityTolerance >= 0.0 && velocityTolerance.isFinite()) {
            "velocityTolerance must be finite and >= 0.0"
        }
        return abs(state.position - target) <= positionTolerance &&
            abs(state.velocity) <= velocityTolerance
    }

    fun estimateSettlingTimeSeconds(toleranceRatio: Double = 0.01): Double {
        require(toleranceRatio > 0.0 && toleranceRatio < 1.0 && toleranceRatio.isFinite()) {
            "toleranceRatio must be in (0.0, 1.0), got $toleranceRatio"
        }
        if (dampingRatio == 0.0) {
            return Double.POSITIVE_INFINITY
        }

        val omegaN = naturalFrequency
        val zeta = dampingRatio

        return when {
            abs(zeta - 1.0) < CRITICAL_DAMPING_EPSILON -> {
                solveCriticallyDampedDimensionlessTime(toleranceRatio) / omegaN
            }

            zeta < 1.0 -> {
                val decayRate = zeta * omegaN
                val sqrtTerm = sqrt(1.0 - zeta * zeta)
                val cauchyTime = -ln(toleranceRatio * sqrtTerm) / decayRate
                val criticalBoundTime = solveCriticallyDampedDimensionlessTime(toleranceRatio) / decayRate
                min(cauchyTime, criticalBoundTime)
            }

            else -> {
                // Overdamped unit-step response x(t) = c1*e^(r1*t) + c2*e^(r2*t) is strictly decreasing from 1 to 0.
                val gamma = omegaN * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omegaN + gamma
                val r2 = -zeta * omegaN - gamma
                val c1 = -r2 / (2.0 * gamma)
                val c2 = 1.0 - c1

                // Initial estimate from dominant slow pole, clamped above 0.
                var t = (-ln(toleranceRatio / c1) / -r1).coerceAtLeast(1e-9)
                // Safeguard bracket for monotonicity guarantees.
                var low = 0.0
                var high = t
                while (c1 * exp(r1 * high) + c2 * exp(r2 * high) > toleranceRatio) {
                    low = high
                    high *= 2.0
                }
                if (c1 * exp(r1 * t) + c2 * exp(r2 * t) < toleranceRatio) {
                    high = t
                } else {
                    low = t
                }

                // Newton-Raphson with bracket fallback.
                repeat(20) {
                    val e1 = exp(r1 * t)
                    val e2 = exp(r2 * t)
                    val f = c1 * e1 + c2 * e2 - toleranceRatio
                    if (abs(f) <= 1e-12) return t
                    if (f > 0.0) low = t else high = t
                    val df = c1 * r1 * e1 + c2 * r2 * e2
                    val next = if (df != 0.0) t - f / df else 0.5 * (low + high)
                    t = if (next > low && next < high) next else 0.5 * (low + high)
                }
                t
            }
        }
    }

    companion object {
        private const val CRITICAL_DAMPING_EPSILON: Double = 1e-6

        fun fromToken(spec: SpringTokenSpec): AnalyticalSpring =
            AnalyticalSpring(
                dampingRatio = spec.dampingRatio.toDouble(),
                stiffness = spec.stiffness.toDouble(),
            )

        fun fromSwiftUi(durationSeconds: Double, bounce: Double): AnalyticalSpring {
            require(durationSeconds > 0.0 && durationSeconds.isFinite()) {
                "durationSeconds must be finite and > 0.0, got $durationSeconds"
            }
            require(bounce > -1.0 && bounce <= 1.0 && bounce.isFinite()) {
                "bounce must be in (-1.0, 1.0], got $bounce"
            }
            val omegaN = (2.0 * PI) / durationSeconds
            val stiffness = omegaN * omegaN
            val dampingRatio = if (bounce >= 0.0) {
                1.0 - bounce
            } else {
                1.0 / (1.0 + bounce)
            }
            return AnalyticalSpring(
                dampingRatio = dampingRatio,
                stiffness = stiffness,
            )
        }

        /**
         * Solves (1 + u) * e^(-u) = toleranceRatio for u > 0 via Newton-Raphson.
         */
        private fun solveCriticallyDampedDimensionlessTime(toleranceRatio: Double): Double {
            val base = -ln(toleranceRatio)
            var u = base + ln(1.0 + base)
            repeat(12) {
                val e = exp(-u)
                val f = (1.0 + u) * e - toleranceRatio
                if (abs(f) <= 1e-13) return u
                val df = -u * e
                u -= f / df
            }
            return u
        }
    }
}
