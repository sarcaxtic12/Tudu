package com.hyder.tudu.tactile.physics

import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TactilePhysicsTest {

    // -------------------------------------------------------------------------
    // 1. AnalyticalSpring
    // -------------------------------------------------------------------------

    @Test
    fun `spring fromToken maps TactileTokens specs faithfully`() {
        val spring = AnalyticalSpring.fromToken(TactileTokens.Spring.spatialExpressiveFast)
        assertEquals(0.60, spring.dampingRatio, 1e-6)
        assertEquals(800.0, spring.stiffness, 1e-6)
    }

    @Test
    fun `SwiftUI duration and bounce conversion round-trips across all damping regimes`() {
        val cases = listOf(
            SwiftUiSpringParams(durationSeconds = 0.40, bounce = 0.25),   // underdamped (zeta = 0.75)
            SwiftUiSpringParams(durationSeconds = 0.35, bounce = 0.0),    // critically damped (zeta = 1.0)
            SwiftUiSpringParams(durationSeconds = 0.50, bounce = -0.20),  // overdamped (zeta = 1.25)
            SwiftUiSpringParams(durationSeconds = 0.25, bounce = 0.60),   // bouncy (zeta = 0.40)
            SwiftUiSpringParams(durationSeconds = 0.60, bounce = -0.50),  // heavily overdamped (zeta = 2.0)
        )

        for (expected in cases) {
            val spring = AnalyticalSpring.fromSwiftUi(expected.durationSeconds, expected.bounce)
            val expectedStiffness = (2.0 * PI / expected.durationSeconds).let { it * it }
            val expectedZeta = if (expected.bounce >= 0.0) {
                1.0 - expected.bounce
            } else {
                1.0 / (1.0 + expected.bounce)
            }
            assertEquals(expectedStiffness, spring.stiffness, 1e-9)
            assertEquals(expectedZeta, spring.dampingRatio, 1e-9)

            val roundTrip = spring.toSwiftUi()
            assertEquals(expected.durationSeconds, roundTrip.durationSeconds, 1e-9)
            assertEquals(expected.bounce, roundTrip.bounce, 1e-9)
        }
    }

    @Test
    fun `analytical spring satisfies exact frame-rate invariance across all 3 damping regimes`() {
        val springs = listOf(
            AnalyticalSpring(dampingRatio = 0.6, stiffness = 800.0),   // underdamped
            AnalyticalSpring(dampingRatio = 1.0, stiffness = 1600.0),  // critically damped
            AnalyticalSpring(dampingRatio = 1.4, stiffness = 400.0),   // overdamped
        )

        val totalSeconds = 0.30
        val frameRates = listOf(30, 60, 120)

        for (spring in springs) {
            val direct = spring.evaluate(
                initialPosition = -120.0,
                initialVelocity = 340.0,
                target = 80.0,
                elapsedSeconds = totalSeconds,
            )

            for (fps in frameRates) {
                val steps = (totalSeconds * fps).toInt()
                val dt = totalSeconds / steps
                var state = SpringState(position = -120.0, velocity = 340.0)
                repeat(steps) {
                    state = spring.evaluate(
                        initialPosition = state.position,
                        initialVelocity = state.velocity,
                        target = 80.0,
                        elapsedSeconds = dt,
                    )
                }
                assertEquals(direct.position, state.position, 1e-9, "Position drift at $fps fps for $spring")
                assertEquals(direct.velocity, state.velocity, 1e-7, "Velocity drift at $fps fps for $spring")
            }
        }
    }

    @Test
    fun `mid-flight retargeting preserves C1 position and velocity continuity`() {
        val spring = AnalyticalSpring.fromToken(TactileTokens.Spring.spatialExpressiveDefault)
        val midFlight = spring.evaluate(
            initialPosition = 0.0,
            initialVelocity = 0.0,
            target = 200.0,
            elapsedSeconds = 0.08,
        )
        assertTrue(midFlight.velocity > 0.0, "Expected positive velocity mid-flight")
        assertFalse(spring.isSettled(midFlight, target = 200.0), "Mid-flight state must not report settled")

        val retargetAtZero = spring.evaluate(
            initialPosition = midFlight.position,
            initialVelocity = midFlight.velocity,
            target = -50.0,
            elapsedSeconds = 0.0,
        )
        assertEquals(midFlight.position, retargetAtZero.position, 1e-12)
        assertEquals(midFlight.velocity, retargetAtZero.velocity, 1e-12)

        val tinyDt = 1e-5
        val justAfter = spring.evaluate(
            initialPosition = midFlight.position,
            initialVelocity = midFlight.velocity,
            target = -50.0,
            elapsedSeconds = tinyDt,
        )
        assertEquals(midFlight.position, justAfter.position, 0.05)
        assertTrue(justAfter.velocity > 0.0, "Momentum should carry forward briefly right after reversal")
        assertTrue(justAfter.velocity < midFlight.velocity, "Spring force toward -50 should decelerate immediately")

        val settled = spring.evaluate(
            initialPosition = midFlight.position,
            initialVelocity = midFlight.velocity,
            target = -50.0,
            elapsedSeconds = 3.0,
        )
        assertTrue(spring.isSettled(settled, target = -50.0))
    }

    @Test
    fun `underdamped overshoots while critically damped and overdamped do not overshoot from rest`() {
        val underdamped = AnalyticalSpring(dampingRatio = 0.6, stiffness = 800.0)
        val critical = AnalyticalSpring(dampingRatio = 1.0, stiffness = 800.0)
        val overdamped = AnalyticalSpring(dampingRatio = 1.5, stiffness = 800.0)

        var underdampedPeak = 0.0
        var criticalMax = 0.0
        var overdampedMax = 0.0

        for (step in 1..200) {
            val t = step * 0.005
            underdampedPeak = maxOf(underdampedPeak, underdamped.evaluate(0.0, 0.0, 1.0, t).position)
            criticalMax = maxOf(criticalMax, critical.evaluate(0.0, 0.0, 1.0, t).position)
            overdampedMax = maxOf(overdampedMax, overdamped.evaluate(0.0, 0.0, 1.0, t).position)
        }

        assertTrue(underdampedPeak > 1.05, "Underdamped spring should overshoot target 1.0, peak=$underdampedPeak")
        assertTrue(criticalMax <= 1.0 + 1e-12, "Critically damped spring must not overshoot, max=$criticalMax")
        assertTrue(overdampedMax <= 1.0 + 1e-12, "Overdamped spring must not overshoot, max=$overdampedMax")
    }

    @Test
    fun `settling time estimate bounds unit-step displacement across all 3 regimes`() {
        val tolerance = 0.01
        val springs = listOf(
            AnalyticalSpring(dampingRatio = 0.5, stiffness = 600.0),
            AnalyticalSpring(dampingRatio = 0.8, stiffness = 380.0),
            AnalyticalSpring(dampingRatio = 0.9999, stiffness = 800.0),
            AnalyticalSpring(dampingRatio = 1.0, stiffness = 1600.0),
            AnalyticalSpring(dampingRatio = 1.001, stiffness = 800.0),
            AnalyticalSpring(dampingRatio = 1.8, stiffness = 500.0),
        )

        for (spring in springs) {
            val settleTime = spring.estimateSettlingTimeSeconds(tolerance)
            assertTrue(settleTime > 0.0 && settleTime.isFinite(), "Invalid settling time $settleTime for $spring")

            val atSettle = spring.evaluate(1.0, 0.0, 0.0, settleTime)
            assertTrue(
                abs(atSettle.position) <= tolerance + 1e-6,
                "Expected |x(t_s)| <= $tolerance for $spring, got ${atSettle.position} at t=$settleTime",
            )

            // Verify stays within tolerance after settling time.
            val afterSettle = spring.evaluate(1.0, 0.0, 0.0, settleTime * 1.25)
            assertTrue(abs(afterSettle.position) <= tolerance + 1e-6)
        }
    }

    // -------------------------------------------------------------------------
    // 2. ExponentialDecayProjector
    // -------------------------------------------------------------------------

    @Test
    fun `exponential decay matches iOS normal and fast constants and Compose friction multipliers`() {
        val lambdaNormal = ExponentialDecayProjector.decayConstantLambda(ExponentialDecayProjector.IOS_NORMAL_RATE)
        val lambdaFast = ExponentialDecayProjector.decayConstantLambda(ExponentialDecayProjector.IOS_FAST_RATE)

        assertEquals(2.00200267, lambdaNormal, 1e-5)
        assertEquals(10.05033585, lambdaFast, 1e-5)

        val normalFriction = ExponentialDecayProjector.composeFrictionMultiplier(ExponentialDecayProjector.IOS_NORMAL_RATE)
        val fastFriction = ExponentialDecayProjector.composeFrictionMultiplier(ExponentialDecayProjector.IOS_FAST_RATE)

        assertEquals(0.4767f, normalFriction, 1e-4f)
        assertEquals(2.3929f, fastFriction, 1e-4f)
        assertEquals(TactileTokens.Spring.iosNormalFrictionMultiplier, normalFriction, 1e-4f)
        assertEquals(TactileTokens.Spring.iosFastFrictionMultiplier, fastFriction, 1e-4f)

        val velocity = 1000.0
        val distNormal = ExponentialDecayProjector.projectedDistance(velocity, ExponentialDecayProjector.IOS_NORMAL_RATE)
        val distFast = ExponentialDecayProjector.projectedDistance(velocity, ExponentialDecayProjector.IOS_FAST_RATE)
        assertEquals(velocity / lambdaNormal, distNormal, 1e-9)
        assertTrue(distNormal > distFast * 4.5, "Normal iOS rate should coast much further than fast rate")

        assertEquals(
            150.0 + distNormal,
            ExponentialDecayProjector.project(150.0, velocity),
            1e-9,
        )
        assertEquals(
            -distNormal,
            ExponentialDecayProjector.projectedDistance(-velocity),
            1e-9,
        )
    }

    // -------------------------------------------------------------------------
    // 3. HyperbolicRubberBand
    // -------------------------------------------------------------------------

    @Test
    fun `hyperbolic rubber band clamp is odd, monotonic, asymptotic, and exactly invertible`() {
        val dimension = 480.0
        val c = HyperbolicRubberBand.DEFAULT_COEFFICIENT
        assertEquals(0.55, c, 1e-12)

        assertEquals(0.0, HyperbolicRubberBand.clamp(0.0, dimension, c), 1e-12)
        assertEquals(0.0, HyperbolicRubberBand.invert(0.0, dimension, c), 1e-12)

        // Slope near origin equals coefficient c.
        val tiny = 1e-6
        assertEquals(c, HyperbolicRubberBand.clamp(tiny, dimension, c) / tiny, 1e-5)

        val testOffsets = listOf(-1000.0, -250.0, -48.0, -1.0, 1.0, 48.0, 250.0, 1000.0)
        for (x in testOffsets) {
            val y = HyperbolicRubberBand.clamp(x, dimension, c)
            // Odd symmetry
            assertEquals(-y, HyperbolicRubberBand.clamp(-x, dimension, c), 1e-12)
            // Strictly bounded by dimension asymptote
            assertTrue(abs(y) < dimension, "Visual offset $y must stay strictly below $dimension")
            // Exact round-trip inversion
            val recovered = HyperbolicRubberBand.invert(y, dimension, c)
            assertEquals(x, recovered, 1e-9, "Failed round-trip inversion for x=$x")
        }

        // Safely clamped away from asymptote (no NaN, Infinity, or sign flip).
        val nearAsymptotePos = HyperbolicRubberBand.invert(dimension, dimension, c)
        val nearAsymptoteNeg = HyperbolicRubberBand.invert(-dimension * 1.5, dimension, c)
        assertTrue(nearAsymptotePos.isFinite() && nearAsymptotePos > 0.0)
        assertTrue(nearAsymptoteNeg.isFinite() && nearAsymptoteNeg < 0.0)
    }

    // -------------------------------------------------------------------------
    // 4. ImpulseVelocityTracker
    // -------------------------------------------------------------------------

    @Test
    fun `impulse velocity tracker recovers exact constant positive and negative velocities`() {
        val tracker = ImpulseVelocityTracker()

        // Constant +1200 units/s sampled every 8ms (125Hz) over 80ms
        for (step in 0..10) {
            val tMs = step * 8L
            tracker.addPosition(tMs, 1200.0 * (tMs / 1000.0))
        }
        assertEquals(1200.0, tracker.calculateVelocity(currentTimeMs = 80L), 1e-6)

        // Reset and test constant -750 units/s
        tracker.reset()
        assertEquals(0.0, tracker.calculateVelocity())
        for (step in 0..8) {
            val tMs = 1000L + step * 10L
            tracker.addPosition(tMs, 500.0 - 750.0 * (step * 0.01))
        }
        assertEquals(-750.0, tracker.calculateVelocity(currentTimeMs = 1080L), 1e-6)
    }

    @Test
    fun `impulse velocity tracker returns zero when pointer paused at or beyond threshold`() {
        val tracker = ImpulseVelocityTracker(historyWindowMs = 100L, pointerStoppedThresholdMs = 40L)

        // Rapid drag then pointer stops and calculateVelocity is queried 40ms later.
        tracker.addPosition(0L, 0.0)
        tracker.addPosition(10L, 20.0)
        tracker.addPosition(20L, 40.0)
        assertEquals(2000.0, tracker.calculateVelocity(currentTimeMs = 30L), 1e-6)
        assertEquals(0.0, tracker.calculateVelocity(currentTimeMs = 60L), 1e-12)

        // Pointer pauses for 45ms, then emits one final lift-off event.
        tracker.addPosition(65L, 40.0)
        assertEquals(0.0, tracker.calculateVelocity(), 1e-12)
    }

    @Test
    fun `impulse velocity tracker isolates post-pause motion inside history window`() {
        val tracker = ImpulseVelocityTracker(historyWindowMs = 100L, pointerStoppedThresholdMs = 40L)

        // Fast negative swipe
        tracker.addPosition(0L, 200.0)
        tracker.addPosition(10L, 100.0)
        // Pause for 50ms (>= 40ms threshold)
        // Then steady positive drag at +500 units/s
        tracker.addPosition(60L, 100.0)
        tracker.addPosition(70L, 105.0)
        tracker.addPosition(80L, 110.0)

        assertEquals(500.0, tracker.calculateVelocity(currentTimeMs = 80L), 1e-6)
    }

    // -------------------------------------------------------------------------
    // 5. G2SquircleGeometry
    // -------------------------------------------------------------------------

    @Test
    fun `G2 curvature at join matches circular arc curvature 1 over R to 1e-4`() {
        val radii = listOf(8.0, 20.0, 28.0, 36.0)
        val smoothings = listOf(0.0, 0.25, 0.60, 0.85, 1.0)

        for (r in radii) {
            val expectedArcCurvature = 1.0 / r
            for (s in smoothings) {
                val ratio = G2SquircleGeometry.curvatureAtJoin(r, s) / expectedArcCurvature
                assertEquals(1.0, ratio, 1e-4, "Curvature ratio mismatch for R=$r, s=$s")
            }
        }
    }

    @Test
    fun `G2 per-edge budget clamping handles cards, capsules, and circles cleanly`() {
        // Card 360x100 with R=20 keeps full s_eff = 0.600
        val card = G2SquircleGeometry.resolveRoundedRect(
            width = 360.0,
            height = 100.0,
            topStart = 20.0,
            smoothing = 0.60,
        )
        for (corner in listOf(card.topStart, card.topEnd, card.bottomEnd, card.bottomStart)) {
            assertEquals(20.0, corner.radius, 1e-9)
            assertEquals(0.60, corner.effectiveSmoothing, 1e-9)
            assertEquals(32.0, corner.consumedEdgeLength, 1e-9)
            assertEquals(36.0, corner.arcSweepAngleDeg, 1e-9) // 90 * (1 - 0.6) = 36 deg
        }

        // Capsule 384x48 with R=24 clamps cleanly to s_eff = 0.0
        val capsule = G2SquircleGeometry.resolveRoundedRect(
            width = 384.0,
            height = 48.0,
            topStart = 24.0,
            smoothing = 0.60,
        )
        for (corner in listOf(capsule.topStart, capsule.topEnd, capsule.bottomEnd, capsule.bottomStart)) {
            assertEquals(24.0, corner.radius, 1e-9)
            assertEquals(0.0, corner.effectiveSmoothing, 1e-9)
            assertEquals(24.0, corner.consumedEdgeLength, 1e-9)
            assertEquals(90.0, corner.arcSweepAngleDeg, 1e-9)
        }

        // Circle 48x48 with R=24 clamps cleanly to s_eff = 0.0
        val circle = G2SquircleGeometry.resolveRoundedRect(
            width = 48.0,
            height = 48.0,
            topStart = 24.0,
            smoothing = 0.60,
        )
        for (corner in listOf(circle.topStart, circle.topEnd, circle.bottomEnd, circle.bottomStart)) {
            assertEquals(24.0, corner.radius, 1e-9)
            assertEquals(0.0, corner.effectiveSmoothing, 1e-9)
            assertEquals(24.0, corner.consumedEdgeLength, 1e-9)
            assertEquals(90.0, corner.arcSweepAngleDeg, 1e-9)
        }

        // Pill token (9999dp) on 384x48 clamps to exact capsule R=24, s_eff=0.0
        val pill = G2SquircleGeometry.resolveRoundedRect(
            width = 384.0,
            height = 48.0,
            topStart = TactileTokens.RadiusDp.pill.toDouble(),
            smoothing = 0.60,
        )
        assertEquals(24.0, pill.topStart.radius, 1e-9)
        assertEquals(0.0, pill.topStart.effectiveSmoothing, 1e-9)

        // Asymmetric bottom sheet (rounded top corners, square bottom corners)
        val sheet = G2SquircleGeometry.resolveRoundedRect(
            width = 360.0,
            height = 400.0,
            topStart = 28.0,
            topEnd = 28.0,
            bottomEnd = 0.0,
            bottomStart = 0.0,
            smoothing = 0.60,
        )
        assertEquals(0.60, sheet.topStart.effectiveSmoothing, 1e-9)
        assertEquals(0.60, sheet.topEnd.effectiveSmoothing, 1e-9)
        assertEquals(0.0, sheet.bottomEnd.radius, 1e-9)
        assertEquals(0.0, sheet.bottomStart.consumedEdgeLength, 1e-9)

        // Tight vertical edge 360x56 with R=20 partially clamps smoothing to (28/20 - 1) = 0.40
        val tight = G2SquircleGeometry.resolveRoundedRect(
            width = 360.0,
            height = 56.0,
            topStart = 20.0,
            smoothing = 0.60,
        )
        assertEquals(0.40, tight.topStart.effectiveSmoothing, 1e-9)
        assertEquals(28.0, tight.topStart.consumedEdgeLength, 1e-9)
    }

    @Test
    fun `G2 rounded rect control points lie on exact edges and arc joins without overlap`() {
        val rect = G2SquircleGeometry.resolveRoundedRect(
            width = 360.0,
            height = 100.0,
            topStart = 20.0,
            smoothing = 0.60,
        )

        // Verify top edge runs cleanly from topStart.q3 to topEnd.p0 on y = 0
        assertEquals(0.0, rect.topStart.q3.y, 1e-9)
        assertEquals(0.0, rect.topEnd.p0.y, 1e-9)
        assertTrue(rect.topStart.q3.x < rect.topEnd.p0.x)

        // Verify right edge runs cleanly from topEnd.q3 to bottomEnd.p0 on x = 360
        assertEquals(360.0, rect.topEnd.q3.x, 1e-9)
        assertEquals(360.0, rect.bottomEnd.p0.x, 1e-9)
        assertTrue(rect.topEnd.q3.y < rect.bottomEnd.p0.y)

        // Verify bottom edge runs cleanly from bottomEnd.q3 to bottomStart.p0 on y = 100
        assertEquals(100.0, rect.bottomEnd.q3.y, 1e-9)
        assertEquals(100.0, rect.bottomStart.p0.y, 1e-9)
        assertTrue(rect.bottomEnd.q3.x > rect.bottomStart.p0.x)

        // Verify left edge runs cleanly from bottomStart.q3 to topStart.p0 on x = 0
        assertEquals(0.0, rect.bottomStart.q3.x, 1e-9)
        assertEquals(0.0, rect.topStart.p0.x, 1e-9)
        assertTrue(rect.bottomStart.q3.y > rect.topStart.p0.y)

        // Verify every corner's p3 and arcEnd sit at exact distance R from arcCenter
        for (corner in listOf(rect.topStart, rect.topEnd, rect.bottomEnd, rect.bottomStart)) {
            val dStart = distance(corner.p3, corner.arcCenter)
            val dEnd = distance(corner.arcEnd, corner.arcCenter)
            assertEquals(corner.radius, dStart, 1e-9)
            assertEquals(corner.radius, dEnd, 1e-9)
        }
    }

    @Test
    fun `invalid physics parameters are rejected cleanly`() {
        assertFailsWith<IllegalArgumentException> { AnalyticalSpring(dampingRatio = -0.1, stiffness = 400.0) }
        assertFailsWith<IllegalArgumentException> { AnalyticalSpring(dampingRatio = 0.8, stiffness = 0.0) }
        assertFailsWith<IllegalArgumentException> { AnalyticalSpring.fromSwiftUi(durationSeconds = 0.0, bounce = 0.2) }
        assertFailsWith<IllegalArgumentException> { AnalyticalSpring.fromSwiftUi(durationSeconds = 0.4, bounce = -1.0) }
        assertFailsWith<IllegalArgumentException> { ExponentialDecayProjector.decayConstantLambda(1.0) }
        assertFailsWith<IllegalArgumentException> { HyperbolicRubberBand.clamp(10.0, dimension = 0.0) }
        assertFailsWith<IllegalArgumentException> { G2SquircleGeometry.curvatureAtJoin(radius = 0.0, smoothing = 0.6) }
    }

    private fun distance(a: Point2D, b: Point2D): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }
}
