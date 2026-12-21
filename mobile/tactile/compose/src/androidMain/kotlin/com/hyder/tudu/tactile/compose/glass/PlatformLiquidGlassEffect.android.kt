package com.hyder.tudu.tactile.compose.glass

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import com.hyder.tudu.tactile.tokens.TactileTokens

actual fun createPlatformLiquidGlassRenderEffect(
    tier: GlassRenderTier,
    blurRadiusPx: Float,
    widthPx: Float,
    heightPx: Float,
    marginPx: Float,
    cornerRadiusPx: Float,
    bevelWidthPx: Float,
    rimProfile: LiquidGlassRimProfile,
    dispersionStrength: Float,
    isDarkTheme: Boolean,
): RenderEffect? {
    if (tier == GlassRenderTier.STATIC_MATTE) return null
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    if (widthPx <= 0f || heightPx <= 0f) return null

    val safeBlur = blurRadiusPx.coerceAtLeast(0f)

    if (tier == GlassRenderTier.HIGH && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val chained = Api33LiquidGlassHelper.create(
            blurRadiusPx = safeBlur,
            widthPx = widthPx,
            heightPx = heightPx,
            marginPx = marginPx,
            cornerRadiusPx = cornerRadiusPx,
            bevelWidthPx = bevelWidthPx,
            rimProfile = rimProfile,
            dispersionStrength = dispersionStrength,
            isDarkTheme = isDarkTheme,
        )
        if (chained != null) {
            return chained
        }
    }

    return if (safeBlur > 0.5f) {
        Api31BlurHelper.create(safeBlur)
    } else {
        null
    }
}

private object Api31BlurHelper {
    fun create(blurRadiusPx: Float): RenderEffect? = try {
        android.graphics.RenderEffect
            .createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
    } catch (_: Throwable) {
        null
    }
}

private object Api33LiquidGlassHelper {
    fun create(
        blurRadiusPx: Float,
        widthPx: Float,
        heightPx: Float,
        marginPx: Float,
        cornerRadiusPx: Float,
        bevelWidthPx: Float,
        rimProfile: LiquidGlassRimProfile,
        dispersionStrength: Float,
        isDarkTheme: Boolean,
    ): RenderEffect? = try {
        val shader = RuntimeShader(LiquidGlassShader.AGSL_SOURCE)
        shader.setFloatUniform("size", widthPx, heightPx)
        shader.setFloatUniform("margin", marginPx, marginPx)
        shader.setFloatUniform("cornerRadius", cornerRadiusPx.coerceAtLeast(0f))
        shader.setFloatUniform("bevelWidth", bevelWidthPx.coerceAtLeast(0f))
        shader.setIntUniform(
            "rimProfile",
            when (rimProfile) {
                LiquidGlassRimProfile.TORIC -> 0
                LiquidGlassRimProfile.SMOOTH -> 1
                LiquidGlassRimProfile.DROPLET -> 2
            },
        )
        shader.setFloatUniform(
            "dispersionStrength",
            dispersionStrength.coerceIn(0f, TactileTokens.Glass.dispersionMaxStrength),
        )
        shader.setFloatUniform("isDark", if (isDarkTheme) 1f else 0f)

        val shaderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
        val finalEffect = if (blurRadiusPx > 0.5f) {
            val blurEffect = android.graphics.RenderEffect.createBlurEffect(
                blurRadiusPx,
                blurRadiusPx,
                Shader.TileMode.CLAMP,
            )
            // Chain order: inner (blurEffect) runs first, feeding outer (shaderEffect) so lens runs AFTER blur.
            android.graphics.RenderEffect.createChainEffect(shaderEffect, blurEffect)
        } else {
            shaderEffect
        }
        finalEffect.asComposeRenderEffect()
    } catch (_: Throwable) {
        null
    }
}
