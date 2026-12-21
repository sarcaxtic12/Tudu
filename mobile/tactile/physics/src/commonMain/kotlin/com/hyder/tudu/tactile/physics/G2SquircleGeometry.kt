package com.hyder.tudu.tactile.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class Point2D(
    val x: Double,
    val y: Double,
)

/**
 * Resolved G2 curvature-continuous squircle corner in clockwise screen coordinates
 * (+x right, +y down):
 * - Incoming cubic Bezier: p0 -> (p1, p2) -> p3
 * - Circular arc: centered at arcCenter with [radius], from [arcStartAngleDeg] by [arcSweepAngleDeg]
 * - Outgoing cubic Bezier: arcEnd -> (q1, q2) -> q3
 */
data class G2CornerSpec(
    val radius: Double,
    val effectiveSmoothing: Double,
    val consumedEdgeLength: Double,
    val p0: Point2D,
    val p1: Point2D,
    val p2: Point2D,
    val p3: Point2D,
    val arcCenter: Point2D,
    val arcStartAngleDeg: Double,
    val arcSweepAngleDeg: Double,
    val q1: Point2D,
    val q2: Point2D,
    val q3: Point2D,
) {
    val arcEnd: Point2D
        get() {
            if (radius <= 0.0) return arcCenter
            val endRad = (arcStartAngleDeg + arcSweepAngleDeg) * (PI / 180.0)
            return Point2D(
                x = arcCenter.x + radius * cos(endRad),
                y = arcCenter.y + radius * sin(endRad),
            )
        }
}

data class G2RoundedRectGeometry(
    val width: Double,
    val height: Double,
    val topStart: G2CornerSpec,
    val topEnd: G2CornerSpec,
    val bottomEnd: G2CornerSpec,
    val bottomStart: G2CornerSpec,
)

/**
 * Exact G2 curvature-continuous rounded-rectangle (squircle) geometry solver.
 *
 * Each corner blends from a straight edge (curvature 0) through a cubic Bezier into
 * a circular arc of radius R (curvature 1/R) with exact C2/G2 curvature continuity
 * at both joins, and mirrors back onto the outgoing edge.
 */
object G2SquircleGeometry {
    const val DEFAULT_SMOOTHING: Double = 0.60

    private const val SMOOTHING_ZERO_EPSILON: Double = 1e-9

    fun resolveRoundedRect(
        width: Double,
        height: Double,
        topStart: Double,
        topEnd: Double = topStart,
        bottomEnd: Double = topStart,
        bottomStart: Double = topStart,
        smoothing: Double = DEFAULT_SMOOTHING,
    ): G2RoundedRectGeometry {
        require(width >= 0.0 && width.isFinite()) { "width must be finite and >= 0.0, got $width" }
        require(height >= 0.0 && height.isFinite()) { "height must be finite and >= 0.0, got $height" }
        require(topStart.isFinite() && topEnd.isFinite() && bottomEnd.isFinite() && bottomStart.isFinite()) {
            "corner radii must be finite"
        }
        require(smoothing in 0.0..1.0 && smoothing.isFinite()) {
            "smoothing must be in [0.0, 1.0], got $smoothing"
        }

        val rawTL = max(0.0, topStart)
        val rawTR = max(0.0, topEnd)
        val rawBR = max(0.0, bottomEnd)
        val rawBL = max(0.0, bottomStart)

        // Stage 1: Proportional radius clamping across all 4 edges (CSS/Skia rounded-rect invariant).
        var radiusScale = 1.0
        if (rawTL + rawTR > 0.0) radiusScale = min(radiusScale, width / (rawTL + rawTR))
        if (rawBL + rawBR > 0.0) radiusScale = min(radiusScale, width / (rawBL + rawBR))
        if (rawTL + rawBL > 0.0) radiusScale = min(radiusScale, height / (rawTL + rawBL))
        if (rawTR + rawBR > 0.0) radiusScale = min(radiusScale, height / (rawTR + rawBR))

        val rTL = rawTL * radiusScale
        val rTR = rawTR * radiusScale
        val rBR = rawBR * radiusScale
        val rBL = rawBL * radiusScale

        // Stage 2: Per-edge smoothing budget clamping so consumed edges never overlap.
        val sTL = effectiveSmoothingForCorner(rTL, smoothing, edgeBudget(rTL, rTR, width), edgeBudget(rTL, rBL, height))
        val sTR = effectiveSmoothingForCorner(rTR, smoothing, edgeBudget(rTR, rTL, width), edgeBudget(rTR, rBR, height))
        val sBR = effectiveSmoothingForCorner(rBR, smoothing, edgeBudget(rBR, rBL, width), edgeBudget(rBR, rTR, height))
        val sBL = effectiveSmoothingForCorner(rBL, smoothing, edgeBudget(rBL, rBR, width), edgeBudget(rBL, rTL, height))

        return G2RoundedRectGeometry(
            width = width,
            height = height,
            topStart = buildCorner(
                radius = rTL,
                effectiveSmoothing = sTL,
                apex = Point2D(0.0, 0.0),
                incomingDir = Point2D(0.0, -1.0),
                outgoingDir = Point2D(1.0, 0.0),
                baseArcStartAngleDeg = 180.0,
            ),
            topEnd = buildCorner(
                radius = rTR,
                effectiveSmoothing = sTR,
                apex = Point2D(width, 0.0),
                incomingDir = Point2D(1.0, 0.0),
                outgoingDir = Point2D(0.0, 1.0),
                baseArcStartAngleDeg = -90.0,
            ),
            bottomEnd = buildCorner(
                radius = rBR,
                effectiveSmoothing = sBR,
                apex = Point2D(width, height),
                incomingDir = Point2D(0.0, 1.0),
                outgoingDir = Point2D(-1.0, 0.0),
                baseArcStartAngleDeg = 0.0,
            ),
            bottomStart = buildCorner(
                radius = rBL,
                effectiveSmoothing = sBL,
                apex = Point2D(0.0, height),
                incomingDir = Point2D(-1.0, 0.0),
                outgoingDir = Point2D(0.0, -1.0),
                baseArcStartAngleDeg = 90.0,
            ),
        )
    }

    /**
     * Resolves a single canonical corner with apex at (0, 0), incoming edge along
     * (-p, 0) -> (0, 0) and outgoing edge along (0, 0) -> (0, p).
     */
    fun resolveCorner(
        radius: Double,
        smoothing: Double = DEFAULT_SMOOTHING,
    ): G2CornerSpec {
        require(radius >= 0.0 && radius.isFinite()) { "radius must be finite and >= 0.0, got $radius" }
        require(smoothing in 0.0..1.0 && smoothing.isFinite()) {
            "smoothing must be in [0.0, 1.0], got $smoothing"
        }
        return buildCorner(
            radius = radius,
            effectiveSmoothing = if (radius > 0.0) smoothing else 0.0,
            apex = Point2D(0.0, 0.0),
            incomingDir = Point2D(1.0, 0.0),
            outgoingDir = Point2D(0.0, 1.0),
            baseArcStartAngleDeg = -90.0,
        )
    }

    /**
     * Computes the exact curvature kappa(1) = |B'(1) x B''(1)| / |B'(1)|^3 of the
     * incoming cubic Bezier at its join point p3 with the circular arc.
     * For a valid G2 corner, this equals 1.0 / radius.
     */
    fun curvatureAtJoin(radius: Double, smoothing: Double): Double {
        require(radius > 0.0 && radius.isFinite()) { "radius must be finite and > 0.0, got $radius" }
        require(smoothing in 0.0..1.0 && smoothing.isFinite()) {
            "smoothing must be in [0.0, 1.0], got $smoothing"
        }
        if (smoothing < SMOOTHING_ZERO_EPSILON) {
            return 1.0 / radius
        }
        val corner = resolveCorner(radius = radius, smoothing = smoothing)
        // B'(1) = 3 * (p3 - p2), B''(1) = 6 * (p3 - 2*p2 + p1)
        val dx1 = 3.0 * (corner.p3.x - corner.p2.x)
        val dy1 = 3.0 * (corner.p3.y - corner.p2.y)
        val dx2 = 6.0 * (corner.p3.x - 2.0 * corner.p2.x + corner.p1.x)
        val dy2 = 6.0 * (corner.p3.y - 2.0 * corner.p2.y + corner.p1.y)

        val cross = abs(dx1 * dy2 - dy1 * dx2)
        val speed = sqrt(dx1 * dx1 + dy1 * dy1)
        return cross / (speed * speed * speed)
    }

    private fun edgeBudget(radiusSelf: Double, radiusOther: Double, edgeLength: Double): Double {
        if (radiusSelf <= 0.0) return 0.0
        val sum = radiusSelf + radiusOther
        return if (sum <= 0.0) 0.0 else edgeLength * (radiusSelf / sum)
    }

    private fun effectiveSmoothingForCorner(
        radius: Double,
        requestedSmoothing: Double,
        horizBudget: Double,
        vertBudget: Double,
    ): Double {
        if (radius <= 0.0) return 0.0
        val desiredP = (1.0 + requestedSmoothing) * radius
        val pEff = min(desiredP, min(horizBudget, vertBudget))
        val sEff = max(0.0, (pEff / radius) - 1.0)
        return if (sEff < SMOOTHING_ZERO_EPSILON) 0.0 else min(requestedSmoothing, sEff)
    }

    private fun buildCorner(
        radius: Double,
        effectiveSmoothing: Double,
        apex: Point2D,
        incomingDir: Point2D,
        outgoingDir: Point2D,
        baseArcStartAngleDeg: Double,
    ): G2CornerSpec {
        fun mapLocal(lx: Double, ly: Double): Point2D = Point2D(
            x = apex.x + lx * incomingDir.x + ly * outgoingDir.x,
            y = apex.y + lx * incomingDir.y + ly * outgoingDir.y,
        )

        if (radius <= 0.0) {
            return G2CornerSpec(
                radius = 0.0,
                effectiveSmoothing = 0.0,
                consumedEdgeLength = 0.0,
                p0 = apex,
                p1 = apex,
                p2 = apex,
                p3 = apex,
                arcCenter = apex,
                arcStartAngleDeg = baseArcStartAngleDeg,
                arcSweepAngleDeg = 0.0,
                q1 = apex,
                q2 = apex,
                q3 = apex,
            )
        }

        val s = if (effectiveSmoothing < SMOOTHING_ZERO_EPSILON) 0.0 else effectiveSmoothing
        val p = (1.0 + s) * radius

        if (s == 0.0) {
            val arcStart = mapLocal(-radius, 0.0)
            val arcEnd = mapLocal(0.0, radius)
            return G2CornerSpec(
                radius = radius,
                effectiveSmoothing = 0.0,
                consumedEdgeLength = radius,
                p0 = arcStart,
                p1 = arcStart,
                p2 = arcStart,
                p3 = arcStart,
                arcCenter = mapLocal(-radius, radius),
                arcStartAngleDeg = baseArcStartAngleDeg,
                arcSweepAngleDeg = 90.0,
                q1 = arcEnd,
                q2 = arcEnd,
                q3 = arcEnd,
            )
        }

        val theta = (PI / 4.0) * s
        val thetaDeg = theta * (180.0 / PI)
        val l23 = radius * tan(theta / 2.0)
        val x2 = -(radius - l23)
        val d = l23 * sin(theta)
        val b = (3.0 * l23 * l23 * l23) / (2.0 * d * radius)
        val a = (p - abs(x2)) - b

        val p0 = mapLocal(-p, 0.0)
        val p1 = mapLocal(-p + a, 0.0)
        val p2 = mapLocal(x2, 0.0)
        val p3 = mapLocal(-radius + radius * sin(theta), radius - radius * cos(theta))
        val arcCenter = mapLocal(-radius, radius)

        // Mirror across the corner diagonal: (lx, ly) -> (-ly, -lx)
        val q1 = mapLocal(0.0, abs(x2))
        val q2 = mapLocal(0.0, p - a)
        val q3 = mapLocal(0.0, p)

        return G2CornerSpec(
            radius = radius,
            effectiveSmoothing = s,
            consumedEdgeLength = p,
            p0 = p0,
            p1 = p1,
            p2 = p2,
            p3 = p3,
            arcCenter = arcCenter,
            arcStartAngleDeg = baseArcStartAngleDeg + thetaDeg,
            arcSweepAngleDeg = 90.0 - 2.0 * thetaDeg,
            q1 = q1,
            q2 = q2,
            q3 = q3,
        )
    }
}
