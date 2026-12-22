package com.hyder.tudu.tactile.compose

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.glass.CURVED_EDGE_G2_SPAN_SCALE
import com.hyder.tudu.tactile.compose.glass.CURVED_EDGE_MAX_SIGMA_PX
import com.hyder.tudu.tactile.compose.glass.CurvedScrollEdgeFadeShader
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.computeCurvedCornerInsetPx
import com.hyder.tudu.tactile.compose.glass.computeScrollEdgeFadeProgress
import com.hyder.tudu.tactile.compose.glass.resolveCurvedEdgeBlurPx
import com.hyder.tudu.tactile.compose.glass.resolveCurvedEdgeRadiusDp
import com.hyder.tudu.tactile.compose.glass.resolveCurvedEdgeSigmaPx
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CurvedScrollEdgeFadeTest {

    @Test
    fun curvedCornerInsetMatchesMonotonicG2SquircleContour() {
        val radius = 36f
        val span = radius * CURVED_EDGE_G2_SPAN_SCALE
        assertEquals(span, computeCurvedCornerInsetPx(0f, radius), 0.001f)
        assertEquals(0f, computeCurvedCornerInsetPx(span, radius))
        assertEquals(0f, computeCurvedCornerInsetPx(64f, radius))
        assertEquals(0f, computeCurvedCornerInsetPx(8f, 0f))

        val at4 = computeCurvedCornerInsetPx(4f, radius)
        val at12 = computeCurvedCornerInsetPx(12f, radius)
        val at24 = computeCurvedCornerInsetPx(24f, radius)
        assertTrue(at4 > at12 && at12 > at24 && at24 > 0f)
        assertTrue(at4 < span)
        // Verify tight sub-dp fit against exact Apple 60% G2 squircle at x = 4dp (exact = 19.508dp)
        assertTrue(abs(at4 - 19.508f) < 0.35f)
    }

    @Test
    fun scrollEdgeFadeProgressRampsSmoothlyWithoutPop() {
        assertEquals(0f, computeScrollEdgeFadeProgress(0f, 16f))
        assertEquals(0f, computeScrollEdgeFadeProgress(-10f, 16f))
        assertEquals(0.25f, computeScrollEdgeFadeProgress(4f, 16f), 0.001f)
        assertEquals(0.5f, computeScrollEdgeFadeProgress(8f, 16f), 0.001f)
        assertEquals(1f, computeScrollEdgeFadeProgress(16f, 16f))
        assertEquals(1f, computeScrollEdgeFadeProgress(200f, 16f))
        assertEquals(1f, computeScrollEdgeFadeProgress(1f, 0f))
    }

    @Test
    fun resolveCurvedEdgeRadiusRespectsExplicitAndContainerDefaults() {
        assertEquals(36.dp, resolveCurvedEdgeRadiusDp(Dp.Unspecified, 36.dp, followContainerCurves = true))
        assertEquals(0.dp, resolveCurvedEdgeRadiusDp(Dp.Unspecified, 36.dp, followContainerCurves = false))
        assertEquals(16.dp, resolveCurvedEdgeRadiusDp(16.dp, 36.dp, followContainerCurves = false))
        assertEquals(0.dp, resolveCurvedEdgeRadiusDp(0.dp, 36.dp, followContainerCurves = true))
    }

    @Test
    fun resolveCurvedEdgeBlurAndSigmaHonorDegradationLadderAndKernelBounds() {
        assertEquals(24f, resolveCurvedEdgeBlurPx(24f, GlassRenderTier.HIGH, GlassClarity.REGULAR))
        assertEquals(24f, resolveCurvedEdgeBlurPx(24f, GlassRenderTier.HIGH, GlassClarity.TINTED))
        assertEquals(15.6f, resolveCurvedEdgeBlurPx(24f, GlassRenderTier.BALANCED, GlassClarity.REGULAR), 0.01f)
        assertEquals(0f, resolveCurvedEdgeBlurPx(24f, GlassRenderTier.FROSTED_BLUR, GlassClarity.REGULAR))
        assertEquals(0f, resolveCurvedEdgeBlurPx(24f, GlassRenderTier.STATIC_MATTE, GlassClarity.REGULAR))
        assertEquals(0f, resolveCurvedEdgeBlurPx(24f, GlassRenderTier.HIGH, GlassClarity.SOLID))
        assertEquals(0f, resolveCurvedEdgeBlurPx(0.2f, GlassRenderTier.HIGH, GlassClarity.REGULAR))

        assertEquals(0f, resolveCurvedEdgeSigmaPx(0f))
        assertEquals(0f, resolveCurvedEdgeSigmaPx(0.2f))
        assertEquals(9.12f, resolveCurvedEdgeSigmaPx(24f), 0.01f)
        assertEquals(CURVED_EDGE_MAX_SIGMA_PX, resolveCurvedEdgeSigmaPx(100f))
    }

    @Test
    fun separableCurvedEdgeAgslShadersEnforceGaussianAndPremultipliedContract() {
        val horiz = CurvedScrollEdgeFadeShader.HORIZONTAL_AGSL_SOURCE
        val vert = CurvedScrollEdgeFadeShader.VERTICAL_AGSL_SOURCE
        for (src in listOf(horiz, vert)) {
            assertTrue(src.contains("uniform shader content;"))
            assertTrue(src.contains("uniform float2 size;"))
            assertTrue(src.contains("uniform float topCornerRadius;"))
            assertTrue(src.contains("uniform float bottomCornerRadius;"))
            assertTrue(src.contains("uniform float topFadePx;"))
            assertTrue(src.contains("uniform float bottomFadePx;"))
            assertTrue(src.contains("uniform float maxEdgeSigmaPx;"))
            assertTrue(src.contains("for (int k = 1; k <= 15; k++)"))
            assertTrue(src.contains("return content.eval(fragCoord);"))
            assertFalse(src.contains("#define"))
            assertFalse(src.contains("pow(0.0"))
        }
        assertTrue(horiz.contains("gaussian1D(fragCoord, float2(1.0, 0.0), sigma)"))
        assertTrue(vert.contains("gaussian1D(fragCoord, float2(0.0, 1.0), sigma)"))
        assertTrue(vert.contains("return color * half(clamp(alpha, 0.0, 1.0));"))
    }
}
