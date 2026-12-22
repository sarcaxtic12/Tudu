package com.hyder.tudu.tactile.compose.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import kotlin.math.abs

private val curvedEdgeShaderSupported: Boolean by lazy {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@lazy false
    Api33CurvedEdgeHelper.probeShaderSupport()
}

actual fun isPlatformCurvedEdgeRenderEffectSupported(): Boolean = curvedEdgeShaderSupported

actual fun createPlatformCurvedEdgeRenderEffectHolder(): PlatformCurvedEdgeRenderEffectHolder? {
    if (!curvedEdgeShaderSupported) return null
    return Api33CurvedEdgeHelper.createHolder()
}

private object Api33CurvedEdgeHelper {
    fun probeShaderSupport(): Boolean = runCatching {
        RuntimeShader(CurvedScrollEdgeFadeShader.HORIZONTAL_AGSL_SOURCE)
        RuntimeShader(CurvedScrollEdgeFadeShader.VERTICAL_AGSL_SOURCE)
        true
    }.getOrDefault(false)

    fun createHolder(): PlatformCurvedEdgeRenderEffectHolder = Api33CurvedEdgeRenderEffectHolder()
}

private class Api33CurvedEdgeRenderEffectHolder : PlatformCurvedEdgeRenderEffectHolder {
    private var horizontalShader: RuntimeShader? = null
    private var verticalShader: RuntimeShader? = null
    private var shaderInitFailed: Boolean = false
    private var cachedEffect: RenderEffect? = null
    private var lastWidthPx: Float = -1f
    private var lastHeightPx: Float = -1f
    private var lastTopRadiusPx: Float = -1f
    private var lastBottomRadiusPx: Float = -1f
    private var lastTopFadePx: Float = -1f
    private var lastBottomFadePx: Float = -1f
    private var lastTopStrength: Float = -1f
    private var lastBottomStrength: Float = -1f
    private var lastSigmaPx: Float = -1f

    override fun getRenderEffect(
        widthPx: Float,
        heightPx: Float,
        topCornerRadiusPx: Float,
        bottomCornerRadiusPx: Float,
        topFadePx: Float,
        bottomFadePx: Float,
        topStrength: Float,
        bottomStrength: Float,
        maxEdgeBlurPx: Float,
    ): RenderEffect? {
        if (shaderInitFailed || widthPx <= 1f || heightPx <= 1f) return null

        val clampedTopS = topStrength.coerceIn(0f, 1f)
        val clampedBottomS = bottomStrength.coerceIn(0f, 1f)
        val clampedSigma = resolveCurvedEdgeSigmaPx(maxEdgeBlurPx)

        val existing = cachedEffect
        val topBoundaryMatch = (clampedTopS == 0f || clampedTopS == 1f) == (lastTopStrength == 0f || lastTopStrength == 1f)
        val bottomBoundaryMatch = (clampedBottomS == 0f || clampedBottomS == 1f) == (lastBottomStrength == 0f || lastBottomStrength == 1f)
        val matches = existing != null &&
            topBoundaryMatch &&
            bottomBoundaryMatch &&
            abs(lastWidthPx - widthPx) < 0.5f &&
            abs(lastHeightPx - heightPx) < 0.5f &&
            abs(lastTopRadiusPx - topCornerRadiusPx) < 0.25f &&
            abs(lastBottomRadiusPx - bottomCornerRadiusPx) < 0.25f &&
            abs(lastTopFadePx - topFadePx) < 0.25f &&
            abs(lastBottomFadePx - bottomFadePx) < 0.25f &&
            abs(lastTopStrength - clampedTopS) < 0.015f &&
            abs(lastBottomStrength - clampedBottomS) < 0.015f &&
            abs(lastSigmaPx - clampedSigma) < 0.1f

        if (matches) {
            return existing
        }

        return try {
            val safeTopRadius = topCornerRadiusPx.coerceAtLeast(0f)
            val safeBottomRadius = bottomCornerRadiusPx.coerceAtLeast(0f)
            val safeTopFade = topFadePx.coerceAtLeast(0f)
            val safeBottomFade = bottomFadePx.coerceAtLeast(0f)

            val vShader = verticalShader ?: RuntimeShader(CurvedScrollEdgeFadeShader.VERTICAL_AGSL_SOURCE).also {
                verticalShader = it
            }
            bindCommonUniforms(
                shader = vShader,
                widthPx = widthPx,
                heightPx = heightPx,
                topCornerRadiusPx = safeTopRadius,
                bottomCornerRadiusPx = safeBottomRadius,
                topFadePx = safeTopFade,
                bottomFadePx = safeBottomFade,
                topStrength = clampedTopS,
                bottomStrength = clampedBottomS,
                maxEdgeSigmaPx = clampedSigma,
            )
            val verticalEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(vShader, "content")

            val finalAndroidEffect = if (clampedSigma > 0.18f) {
                val hShader = horizontalShader ?: RuntimeShader(CurvedScrollEdgeFadeShader.HORIZONTAL_AGSL_SOURCE).also {
                    horizontalShader = it
                }
                bindCommonUniforms(
                    shader = hShader,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    topCornerRadiusPx = safeTopRadius,
                    bottomCornerRadiusPx = safeBottomRadius,
                    topFadePx = safeTopFade,
                    bottomFadePx = safeBottomFade,
                    topStrength = clampedTopS,
                    bottomStrength = clampedBottomS,
                    maxEdgeSigmaPx = clampedSigma,
                )
                val horizontalEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(hShader, "content")
                // Chain order: inner (horizontalEffect) runs first, feeding outer (verticalEffect)
                // for an exact separable 2D Gaussian blur + curved G2 alpha dissolution.
                android.graphics.RenderEffect.createChainEffect(verticalEffect, horizontalEffect)
            } else {
                verticalEffect
            }

            lastWidthPx = widthPx
            lastHeightPx = heightPx
            lastTopRadiusPx = safeTopRadius
            lastBottomRadiusPx = safeBottomRadius
            lastTopFadePx = safeTopFade
            lastBottomFadePx = safeBottomFade
            lastTopStrength = clampedTopS
            lastBottomStrength = clampedBottomS
            lastSigmaPx = clampedSigma

            finalAndroidEffect.asComposeRenderEffect().also { cachedEffect = it }
        } catch (_: Throwable) {
            shaderInitFailed = true
            cachedEffect = null
            null
        }
    }

    private fun bindCommonUniforms(
        shader: RuntimeShader,
        widthPx: Float,
        heightPx: Float,
        topCornerRadiusPx: Float,
        bottomCornerRadiusPx: Float,
        topFadePx: Float,
        bottomFadePx: Float,
        topStrength: Float,
        bottomStrength: Float,
        maxEdgeSigmaPx: Float,
    ) {
        shader.setFloatUniform("size", widthPx, heightPx)
        shader.setFloatUniform("topCornerRadius", topCornerRadiusPx)
        shader.setFloatUniform("bottomCornerRadius", bottomCornerRadiusPx)
        shader.setFloatUniform("topFadePx", topFadePx)
        shader.setFloatUniform("bottomFadePx", bottomFadePx)
        shader.setFloatUniform("topStrength", topStrength)
        shader.setFloatUniform("bottomStrength", bottomStrength)
        shader.setFloatUniform("maxEdgeSigmaPx", maxEdgeSigmaPx)
    }
}
