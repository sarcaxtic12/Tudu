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
        RuntimeShader(CurvedScrollEdgeFadeShader.AGSL_SOURCE)
        true
    }.getOrDefault(false)

    fun createHolder(): PlatformCurvedEdgeRenderEffectHolder = Api33CurvedEdgeRenderEffectHolder()
}

private class Api33CurvedEdgeRenderEffectHolder : PlatformCurvedEdgeRenderEffectHolder {
    private var shader: RuntimeShader? = null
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
    private var lastBlurPx: Float = -1f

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
        val clampedBlur = maxEdgeBlurPx.coerceAtLeast(0f)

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
            abs(lastBlurPx - clampedBlur) < 0.1f

        if (matches) {
            return existing
        }

        return try {
            val runtimeShader = shader ?: RuntimeShader(CurvedScrollEdgeFadeShader.AGSL_SOURCE).also {
                shader = it
            }
            runtimeShader.setFloatUniform("size", widthPx, heightPx)
            runtimeShader.setFloatUniform("topCornerRadius", topCornerRadiusPx.coerceAtLeast(0f))
            runtimeShader.setFloatUniform("bottomCornerRadius", bottomCornerRadiusPx.coerceAtLeast(0f))
            runtimeShader.setFloatUniform("topFadePx", topFadePx.coerceAtLeast(0f))
            runtimeShader.setFloatUniform("bottomFadePx", bottomFadePx.coerceAtLeast(0f))
            runtimeShader.setFloatUniform("topStrength", clampedTopS)
            runtimeShader.setFloatUniform("bottomStrength", clampedBottomS)
            runtimeShader.setFloatUniform("maxEdgeBlurPx", clampedBlur)

            lastWidthPx = widthPx
            lastHeightPx = heightPx
            lastTopRadiusPx = topCornerRadiusPx
            lastBottomRadiusPx = bottomCornerRadiusPx
            lastTopFadePx = topFadePx
            lastBottomFadePx = bottomFadePx
            lastTopStrength = clampedTopS
            lastBottomStrength = clampedBottomS
            lastBlurPx = clampedBlur

            android.graphics.RenderEffect
                .createRuntimeShaderEffect(runtimeShader, "content")
                .asComposeRenderEffect()
                .also { cachedEffect = it }
        } catch (_: Throwable) {
            shaderInitFailed = true
            cachedEffect = null
            null
        }
    }
}
