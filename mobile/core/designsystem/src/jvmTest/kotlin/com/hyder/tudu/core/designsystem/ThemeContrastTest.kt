package com.hyder.tudu.core.designsystem

import androidx.compose.ui.graphics.Color
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.resolveGlassScrimAlpha
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Pure-JVM contrast, APCA perceptual legibility, colorblind-safe separation (CVD),
 * and anti-neon saturation regression gate for both Dark Charcoal and Light Porcelain palettes.
 */
class ThemeContrastTest {

    @Test
    fun darkCharcoalAndLightPorcelainMeetWcag22AAAndApcaThresholds() {
        val palettes = listOf(
            "DarkCharcoal" to DarkCharcoalColors,
            "DarkHighContrast" to DarkHighContrastColors,
            "LightPorcelain" to LightPorcelainColors,
            "LightHighContrast" to LightHighContrastColors,
        )

        for ((name, colors) in palettes) {
            val primarySurfaces = listOf(
                "bgCanvas" to colors.bgCanvas,
                "bgSurfaceLow" to colors.bgSurfaceLow,
                "bgSurface1" to colors.bgSurface1,
                "bgSurface2" to colors.bgSurface2,
            )

            // Text ink roles must pass WCAG 2.2 AA (>= 4.5:1) across all primary surfaces
            for ((surfName, bg) in primarySurfaces) {
                val primaryCr = wcagContrastRatio(colors.textPrimary, bg)
                val secondaryCr = wcagContrastRatio(colors.textSecondary, bg)
                val mutedCr = wcagContrastRatio(colors.textMuted, bg)

                assertTrue(primaryCr >= 7.0, "$name textPrimary on $surfName expected >=7.0, was $primaryCr")
                assertTrue(secondaryCr >= 4.5, "$name textSecondary on $surfName expected >=4.5, was $secondaryCr")
                assertTrue(mutedCr >= 4.5, "$name textMuted on $surfName expected >=4.5, was $mutedCr")
            }

            // textMuted must also pass AA on bgSurface3 (active lens / tracks)
            val mutedOnSurface3 = wcagContrastRatio(colors.textMuted, colors.bgSurface3)
            assertTrue(mutedOnSurface3 >= 4.5, "$name textMuted on bgSurface3 expected >=4.5, was $mutedOnSurface3")

            // Primary action button contrast must pass WCAG AAA (>= 7.0:1)
            val primaryActionCr = wcagContrastRatio(colors.onPrimaryAction, colors.primaryAction)
            assertTrue(
                primaryActionCr >= 7.0,
                "$name onPrimaryAction on primaryAction expected >=7.0, was $primaryActionCr",
            )

            // Semantic accents must pass WCAG AA (>= 4.5:1) on bgCanvas and bgSurface1
            val semanticRoles = listOf(
                "accentPrimary" to colors.accentPrimary,
                "priorityAccent" to colors.priorityAccent,
                "sagePositive" to colors.sagePositive,
                "alertAccent" to colors.alertAccent,
                "slateFocus" to colors.slateFocus,
                "priorityPin" to colors.priorityPin,
                "priorityUrgent" to colors.priorityUrgent,
                "timerActive" to colors.timerActive,
                "financeSafe" to colors.financeSafe,
                "financeWarn" to colors.financeWarn,
                "financeOver" to colors.financeOver,
                "financeBanked" to colors.financeBanked,
            )
            for ((roleName, fg) in semanticRoles) {
                val crCanvas = wcagContrastRatio(fg, colors.bgCanvas)
                val crCard = wcagContrastRatio(fg, colors.bgSurface1)
                val crSurface2 = wcagContrastRatio(fg, colors.bgSurface2)
                assertTrue(crCanvas >= 4.5, "$name $roleName on bgCanvas expected >=4.5, was $crCanvas")
                assertTrue(crCard >= 4.5, "$name $roleName on bgSurface1 expected >=4.5, was $crCard")
                assertTrue(crSurface2 >= 3.0, "$name $roleName on bgSurface2 expected >=3.0, was $crSurface2")
            }

            // Semantic accent-on-container pairs must pass WCAG AA (>= 4.5:1)
            val semanticContainers = listOf(
                Triple("priorityAccent on priorityContainer", colors.priorityAccent, colors.priorityContainer),
                Triple("sagePositive on sageContainer", colors.sagePositive, colors.sageContainer),
                Triple("alertAccent on alertContainer", colors.alertAccent, colors.alertContainer),
                Triple("slateFocus on slateContainer", colors.slateFocus, colors.slateContainer),
            )
            for ((pairName, fg, bg) in semanticContainers) {
                val crPair = wcagContrastRatio(fg, bg)
                assertTrue(crPair >= 4.5, "$name $pairName expected >=4.5, was $crPair")
            }

            // APCA perceptual lightness contrast checks on bgSurface1
            val apcaPrimary = abs(apcaLc(colors.textPrimary, colors.bgSurface1))
            val apcaSecondary = abs(apcaLc(colors.textSecondary, colors.bgSurface1))
            val apcaMuted = abs(apcaLc(colors.textMuted, colors.bgSurface1))
            assertTrue(apcaPrimary >= 75.0, "$name APCA textPrimary on bgSurface1 expected >=75, was $apcaPrimary")
            assertTrue(apcaSecondary >= 60.0, "$name APCA textSecondary on bgSurface1 expected >=60, was $apcaSecondary")
            assertTrue(apcaMuted >= 45.0, "$name APCA textMuted on bgSurface1 expected >=45, was $apcaMuted")

            for ((roleName, fg) in semanticRoles) {
                val lc = abs(apcaLc(fg, colors.bgSurface1))
                assertTrue(lc >= 45.0, "$name APCA $roleName on bgSurface1 expected >=45, was $lc")
            }
        }
    }

    @Test
    fun semanticFinanceColorsMaintainColorblindSafeSeparation() {
        val palettes = listOf("DarkCharcoal" to DarkCharcoalColors, "LightPorcelain" to LightPorcelainColors)
        val cvdModes = listOf(CvdType.PROTAN, CvdType.DEUTAN, CvdType.TRITAN)

        for ((name, colors) in palettes) {
            val criticalPairs = listOf(
                Triple("financeSafe vs financeOver", colors.financeSafe, colors.financeOver),
                Triple("financeWarn vs financeOver", colors.financeWarn, colors.financeOver),
                Triple("financeSafe vs financeBanked", colors.financeSafe, colors.financeBanked),
                Triple("financeWarn vs financeBanked", colors.financeWarn, colors.financeBanked),
            )
            for (mode in cvdModes) {
                for ((pairName, a, b) in criticalPairs) {
                    val simA = simulateCvd(a, mode)
                    val simB = simulateCvd(b, mode)
                    val deltaE = cieLabDeltaE(simA, simB)
                    assertTrue(
                        deltaE >= 10.0,
                        "$name $pairName under $mode expected Lab ΔE >= 10.0, was $deltaE",
                    )
                }
            }
        }
    }

    @Test
    fun darkModeAccentsRespectCalmAntiNeonSaturationCeiling() {
        val calmAccents = listOf(
            "accentPrimary" to DarkCharcoalColors.accentPrimary,
            "priorityAccent" to DarkCharcoalColors.priorityAccent,
            "sagePositive" to DarkCharcoalColors.sagePositive,
            "alertAccent" to DarkCharcoalColors.alertAccent,
            "slateFocus" to DarkCharcoalColors.slateFocus,
            "timerActive" to DarkCharcoalColors.timerActive,
            "financeSafe" to DarkCharcoalColors.financeSafe,
            "financeWarn" to DarkCharcoalColors.financeWarn,
            "financeOver" to DarkCharcoalColors.financeOver,
            "financeBanked" to DarkCharcoalColors.financeBanked,
        )
        for ((name, color) in calmAccents) {
            val sat = hslSaturation(color)
            assertTrue(sat <= 0.55, "DarkCharcoal $name saturation $sat exceeds calm anti-neon ceiling 0.55")
        }
    }

    @Test
    fun liquidGlassWorstCaseCompositedScrimMeetsApcaAndWcagThresholds() {
        // Light Porcelain 0.82 regular & 0.86 adaptive scrim over dark #1F1F23 backdrop
        val darkBackdrop = Color(0xFF1F1F23)
        val lightRegularAlpha = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.HIGH,
            hasDarkBackdropBleed = false,
        )
        val lightAdaptiveAlpha = resolveGlassScrimAlpha(
            isDarkTheme = false,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.HIGH,
            hasDarkBackdropBleed = true,
        )
        assertTrue(lightRegularAlpha >= 0.82f, "Light Porcelain regular scrim alpha must be >= 0.82, was $lightRegularAlpha")
        assertTrue(lightAdaptiveAlpha >= 0.86f, "Light Porcelain adaptive scrim alpha must be >= 0.86, was $lightAdaptiveAlpha")

        for ((label, alpha) in listOf("regular (0.82)" to lightRegularAlpha, "adaptive (0.86)" to lightAdaptiveAlpha)) {
            val compositedBg = compositeOver(LightPorcelainColors.bgSurface1, alpha, darkBackdrop)
            val apca = abs(apcaLc(LightPorcelainColors.textPrimary, compositedBg))
            val wcag = wcagContrastRatio(LightPorcelainColors.textPrimary, compositedBg)
            assertTrue(apca >= 75.0, "Light Porcelain $label over #1F1F23 APCA |Lc| expected >= 75, was $apca")
            assertTrue(wcag >= 4.5, "Light Porcelain $label over #1F1F23 WCAG expected >= 4.5, was $wcag")
        }

        // Dark Charcoal 0.68 regular scrim over brightest accents #C4D0E0 and #C2A6BC
        val darkRegularAlpha = resolveGlassScrimAlpha(
            isDarkTheme = true,
            clarity = GlassClarity.REGULAR,
            tier = GlassRenderTier.HIGH,
        )
        assertTrue(darkRegularAlpha >= TactileTokens.Glass.darkRegularAlpha)

        val brightBackdrops = listOf(
            "#C4D0E0" to Color(0xFFC4D0E0),
            "#C2A6BC" to Color(0xFFC2A6BC),
        )
        for ((backdropName, backdropColor) in brightBackdrops) {
            val compositedBg = compositeOver(DarkCharcoalColors.bgSurface1, darkRegularAlpha, backdropColor)
            val apca = abs(apcaLc(DarkCharcoalColors.textPrimary, compositedBg))
            val wcag = wcagContrastRatio(DarkCharcoalColors.textPrimary, compositedBg)
            assertTrue(apca >= 75.0, "Dark Charcoal 0.68 over $backdropName APCA |Lc| expected >= 75, was $apca")
            assertTrue(wcag >= 4.5, "Dark Charcoal 0.68 over $backdropName WCAG expected >= 4.5, was $wcag")
        }
    }

    private fun compositeOver(fg: Color, alpha: Float, bg: Color): Color {
        val a = alpha.coerceIn(0f, 1f)
        val inv = 1f - a
        return Color(
            red = (fg.red * a + bg.red * inv).coerceIn(0f, 1f),
            green = (fg.green * a + bg.green * inv).coerceIn(0f, 1f),
            blue = (fg.blue * a + bg.blue * inv).coerceIn(0f, 1f),
            alpha = 1f,
        )
    }

    // --- Pure-Kotlin Color Science Helpers ---

    private fun srgbToLinear(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * srgbToLinear(color.red) +
            0.7152 * srgbToLinear(color.green) +
            0.0722 * srgbToLinear(color.blue)

    private fun wcagContrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * APCA-W3 0.0.98G-4g perceptual lightness contrast (Lc).
     */
    private fun apcaLc(text: Color, bg: Color): Double {
        fun apcaY(c: Color): Double {
            val y = 0.2126729 * c.red.toDouble().pow(2.4) +
                0.7151522 * c.green.toDouble().pow(2.4) +
                0.0721750 * c.blue.toDouble().pow(2.4)
            return if (y < 0.022) y + (0.022 - y).pow(1.414) else y
        }

        val txtY = apcaY(text)
        val bgY = apcaY(bg)
        if (abs(bgY - txtY) < 0.0005) return 0.0

        return if (bgY > txtY) {
            val sapc = (bgY.pow(0.56) - txtY.pow(0.57)) * 1.14
            if (sapc < 0.1) 0.0 else (sapc - 0.027) * 100.0
        } else {
            val sapc = (bgY.pow(0.65) - txtY.pow(0.62)) * 1.14
            if (sapc > -0.1) 0.0 else (sapc + 0.027) * 100.0
        }
    }

    private enum class CvdType { PROTAN, DEUTAN, TRITAN }

    /**
     * Machado (2009) linear-sRGB 3x3 dichromacy simulation matrices (severity = 1.0).
     */
    private fun simulateCvd(color: Color, type: CvdType): Triple<Double, Double, Double> {
        val r = srgbToLinear(color.red)
        val g = srgbToLinear(color.green)
        val b = srgbToLinear(color.blue)
        return when (type) {
            CvdType.PROTAN -> Triple(
                0.152286 * r + 1.052583 * g - 0.204868 * b,
                0.114503 * r + 0.786281 * g + 0.099216 * b,
                -0.003882 * r - 0.048116 * g + 1.051998 * b,
            )
            CvdType.DEUTAN -> Triple(
                0.367322 * r + 0.860646 * g - 0.227968 * b,
                0.280085 * r + 0.672501 * g + 0.047413 * b,
                -0.011820 * r + 0.042940 * g + 0.968881 * b,
            )
            CvdType.TRITAN -> Triple(
                1.255528 * r - 0.076749 * g - 0.178779 * b,
                -0.078411 * r + 0.930809 * g + 0.147602 * b,
                0.004733 * r + 0.691367 * g + 0.303900 * b,
            )
        }
    }

    private fun linearRgbToLab(rgb: Triple<Double, Double, Double>): Triple<Double, Double, Double> {
        val r = rgb.first.coerceIn(0.0, 1.0)
        val g = rgb.second.coerceIn(0.0, 1.0)
        val b = rgb.third.coerceIn(0.0, 1.0)
        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
        val y = (0.2126729 * r + 0.7151522 * g + 0.0721750 * b) / 1.00000
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883
        fun f(t: Double): Double = if (t > 0.008856) cbrt(t) else (7.787 * t) + (16.0 / 116.0)
        val fx = f(x)
        val fy = f(y)
        val fz = f(z)
        return Triple(116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz))
    }

    private fun cieLabDeltaE(a: Triple<Double, Double, Double>, b: Triple<Double, Double, Double>): Double {
        val la = linearRgbToLab(a)
        val lb = linearRgbToLab(b)
        val dl = la.first - lb.first
        val da = la.second - lb.second
        val db = la.third - lb.third
        return sqrt(dl * dl + da * da + db * db)
    }

    private fun hslSaturation(color: Color): Double {
        val r = color.red.toDouble()
        val g = color.green.toDouble()
        val b = color.blue.toDouble()
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val d = maxC - minC
        if (d == 0.0) return 0.0
        val l = (maxC + minC) / 2.0
        return d / (1.0 - abs(2.0 * l - 1.0))
    }
}
