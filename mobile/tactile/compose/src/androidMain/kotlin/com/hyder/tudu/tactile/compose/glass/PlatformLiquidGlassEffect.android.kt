package com.hyder.tudu.tactile.compose.glass

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.math.abs

actual fun createPlatformLiquidGlassEffectHolder(): PlatformLiquidGlassEffectHolder =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Api33LiquidGlassHelper.createHolder()
    } else {
        AndroidFallbackLiquidGlassEffectHolder()
    }

actual fun createPlatformBlurRenderEffect(
    blurRadiusPx: Float,
    edgeTreatmentClamp: Boolean,
): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val safeBlur = if (blurRadiusPx.isFinite()) blurRadiusPx.coerceAtLeast(0f) else 0f
    if (safeBlur <= 0.5f) return null
    return Api31BlurHelper.create(safeBlur, edgeTreatmentClamp = edgeTreatmentClamp)
}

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

    val safeBlur = if (blurRadiusPx.isFinite()) blurRadiusPx.coerceAtLeast(0f) else 0f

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

private class AndroidFallbackLiquidGlassEffectHolder : PlatformLiquidGlassEffectHolder {
    private var lastBlurPx: Float = -1f
    private var cachedEffect: RenderEffect? = null

    override fun getOrCreate(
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
        if (tier == GlassRenderTier.STATIC_MATTE || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return null
        }
        val safeBlur = if (blurRadiusPx.isFinite()) blurRadiusPx.coerceAtLeast(0f) else 0f
        if (safeBlur <= 0.5f) return null
        if (cachedEffect != null && abs(lastBlurPx - safeBlur) < 0.25f) {
            return cachedEffect
        }
        lastBlurPx = safeBlur
        cachedEffect = Api31BlurHelper.create(safeBlur)
        return cachedEffect
    }
}

private object Api31BlurHelper {
    fun createAndroidBlur(
        blurRadiusPx: Float,
        edgeTreatmentClamp: Boolean = true,
    ): android.graphics.RenderEffect? = try {
        val tileMode = if (edgeTreatmentClamp) Shader.TileMode.CLAMP else Shader.TileMode.DECAL
        android.graphics.RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, tileMode)
    } catch (_: Throwable) {
        null
    }

    fun create(
        blurRadiusPx: Float,
        edgeTreatmentClamp: Boolean = true,
    ): RenderEffect? = createAndroidBlur(blurRadiusPx, edgeTreatmentClamp)?.asComposeRenderEffect()
}

private object Api33LiquidGlassHelper {
    fun createHolder(): PlatformLiquidGlassEffectHolder = Api33LiquidGlassEffectHolder()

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
        bindUniforms(
            shader = shader,
            widthPx = widthPx,
            heightPx = heightPx,
            marginPx = marginPx,
            cornerRadiusPx = cornerRadiusPx,
            bevelWidthPx = bevelWidthPx,
            rimProfile = rimProfile,
            dispersionStrength = dispersionStrength,
            isDarkTheme = isDarkTheme,
        )
        val shaderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
        val finalEffect = if (blurRadiusPx > 0.5f) {
            val blurEffect = Api31BlurHelper.createAndroidBlur(blurRadiusPx)
            if (blurEffect != null) {
                // Chain order: inner (blurEffect) runs first, feeding outer (shaderEffect) so lens runs AFTER blur.
                android.graphics.RenderEffect.createChainEffect(shaderEffect, blurEffect)
            } else {
                shaderEffect
            }
        } else {
            shaderEffect
        }
        finalEffect.asComposeRenderEffect()
    } catch (_: Throwable) {
        null
    }

    internal fun bindUniforms(
        shader: RuntimeShader,
        widthPx: Float,
        heightPx: Float,
        marginPx: Float,
        cornerRadiusPx: Float,
        bevelWidthPx: Float,
        rimProfile: LiquidGlassRimProfile,
        dispersionStrength: Float,
        isDarkTheme: Boolean,
    ) {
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
    }

    private class Api33LiquidGlassEffectHolder : PlatformLiquidGlassEffectHolder {
        private var compiledShader: RuntimeShader? = null
        private var shaderInitFailed: Boolean = false
        private var cachedBlurPx: Float = -1f
        private var cachedAndroidBlur: android.graphics.RenderEffect? = null
        private var cachedComposeBlur: RenderEffect? = null

        override fun getOrCreate(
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
            if (tier == GlassRenderTier.STATIC_MATTE || widthPx <= 0f || heightPx <= 0f) return null
            val safeBlur = if (blurRadiusPx.isFinite()) blurRadiusPx.coerceAtLeast(0f) else 0f

            if (safeBlur > 0.5f && (cachedAndroidBlur == null || abs(cachedBlurPx - safeBlur) >= 0.25f)) {
                cachedBlurPx = safeBlur
                cachedAndroidBlur = Api31BlurHelper.createAndroidBlur(safeBlur)
                cachedComposeBlur = cachedAndroidBlur?.asComposeRenderEffect()
            } else if (safeBlur <= 0.5f) {
                cachedBlurPx = 0f
                cachedAndroidBlur = null
                cachedComposeBlur = null
            }

            if (tier == GlassRenderTier.HIGH && !shaderInitFailed) {
                try {
                    val shader = compiledShader ?: RuntimeShader(LiquidGlassShader.AGSL_SOURCE).also {
                        compiledShader = it
                    }
                    bindUniforms(
                        shader = shader,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        marginPx = marginPx,
                        cornerRadiusPx = cornerRadiusPx,
                        bevelWidthPx = bevelWidthPx,
                        rimProfile = rimProfile,
                        dispersionStrength = dispersionStrength,
                        isDarkTheme = isDarkTheme,
                    )
                    val shaderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
                    val blurStage = cachedAndroidBlur
                    val finalEffect = if (blurStage != null) {
                        android.graphics.RenderEffect.createChainEffect(shaderEffect, blurStage)
                    } else {
                        shaderEffect
                    }
                    return finalEffect.asComposeRenderEffect()
                } catch (_: Throwable) {
                    shaderInitFailed = true
                    compiledShader = null
                }
            }

            return cachedComposeBlur
        }
    }
}
