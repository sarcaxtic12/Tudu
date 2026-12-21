package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyder.tudu.core.designsystem.resources.Res
import com.hyder.tudu.core.designsystem.resources.inter_bold
import com.hyder.tudu.core.designsystem.resources.inter_medium
import com.hyder.tudu.core.designsystem.resources.inter_regular
import com.hyder.tudu.core.designsystem.resources.inter_semibold
import org.jetbrains.compose.resources.Font
import kotlin.math.abs
import kotlin.math.sign

enum class ThemePolarity {
    DARK,
    LIGHT,
    SYSTEM,
}

@Immutable
data class AppColors(
    val isDark: Boolean,
    val bgOuter: Color,
    val bgCanvas: Color,
    val bgSurfaceLow: Color,
    val bgSurface1: Color,
    val bgSurface2: Color,
    val bgSurface3: Color,
    val borderHairline: Color,
    val borderOutline: Color,
    val borderOutlineVariant: Color,
    val borderGlassRim: Color,
    val textPrimary: Color,
    val textHero: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val primaryAction: Color,
    val onPrimaryAction: Color,
    val accentPrimary: Color,
    val priorityAccent: Color,
    val priorityContainer: Color,
    val sagePositive: Color,
    val sageContainer: Color,
    val alertAccent: Color,
    val alertContainer: Color,
    val slateFocus: Color,
    val slateContainer: Color,
    val priorityPin: Color,
    val priorityUrgent: Color,
    val priorityUrgentContainer: Color,
    val timerActive: Color,
    val financeSafe: Color,
    val financeWarn: Color,
    val financeOver: Color,
    val financeOverHatch: Color,
    val financeBanked: Color,
    val glassDockBase: Color,
    val glassActiveLens: Color,
)

val DarkCharcoalColors = AppColors(
    isDark = true,
    bgOuter = Color(0xFF0B0B0D),
    bgCanvas = Color(0xFF0B0B0D),
    bgSurfaceLow = Color(0xFF121316),
    bgSurface1 = Color(0xFF18191C),
    bgSurface2 = Color(0xFF232429),
    bgSurface3 = Color(0xFF2C2E35),
    borderHairline = Color(0xFF2C2E35),
    borderOutline = Color(0xFF5C5D65),
    borderOutlineVariant = Color(0xFF5C5D65),
    borderGlassRim = Color(0xFF5C5D65),
    textPrimary = Color(0xFFF4F5F7),
    textHero = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFC4C7CE),
    textMuted = Color(0xFF9B9EA6),
    primaryAction = Color(0xFFECEEF2),
    onPrimaryAction = Color(0xFF0B0B0D),
    accentPrimary = Color(0xFFC4D0E0),
    priorityAccent = Color(0xFFC4D0E0),
    priorityContainer = Color(0xFF20252E),
    sagePositive = Color(0xFF74B490),
    sageContainer = Color(0xFF16261E),
    alertAccent = Color(0xFFC2A6BC),
    alertContainer = Color(0xFF261F25),
    slateFocus = Color(0xFF849EC4),
    slateContainer = Color(0xFF19212C),
    priorityPin = Color(0xFFC4D0E0),
    priorityUrgent = Color(0xFFC2A6BC),
    priorityUrgentContainer = Color(0xFF261F25),
    timerActive = Color(0xFF849EC4),
    financeSafe = Color(0xFF74B490),
    financeWarn = Color(0xFFC4D0E0),
    financeOver = Color(0xFFC2A6BC),
    financeOverHatch = Color(0x40C2A6BC),
    financeBanked = Color(0xFF849EC4),
    glassDockBase = Color(0xF218191C),
    glassActiveLens = Color(0xFF232429),
)

val DarkHighContrastColors = DarkCharcoalColors.copy(
    borderHairline = Color(0xFF474A54),
    borderOutline = Color(0xFF838590),
    borderOutlineVariant = Color(0xFF838590),
    borderGlassRim = Color(0xFF838590),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFDCE0E8),
    textMuted = Color(0xFFB8BBC4),
    glassDockBase = Color(0xFA18191C),
    glassActiveLens = Color(0xFF2C2E35),
)

val LightPorcelainColors = AppColors(
    isDark = false,
    bgOuter = Color(0xFFF1F0F5),
    bgCanvas = Color(0xFFF9F9FF),
    bgSurfaceLow = Color(0xFFF4F4FA),
    bgSurface1 = Color(0xFFFFFFFF),
    bgSurface2 = Color(0xFFF1F0F5),
    bgSurface3 = Color(0xFFE6E4EC),
    borderHairline = Color(0xFFE6E4EC),
    borderOutline = Color(0xFFD5D3DA),
    borderOutlineVariant = Color(0xFFD5D3DA),
    borderGlassRim = Color(0xFFD5D3DA),
    textPrimary = Color(0xFF1B1B1F),
    textHero = Color(0xFF000000),
    textSecondary = Color(0xFF444348),
    textMuted = Color(0xFF5F5E62),
    primaryAction = Color(0xFF1B1B1F),
    onPrimaryAction = Color(0xFFFFFFFF),
    accentPrimary = Color(0xFF566370),
    priorityAccent = Color(0xFF566370),
    priorityContainer = Color(0xFFEAEEF2),
    sagePositive = Color(0xFF1F6B4C),
    sageContainer = Color(0xFFE3F2EC),
    alertAccent = Color(0xFF6C2847),
    alertContainer = Color(0xFFF6E9EF),
    slateFocus = Color(0xFF1F4D8F),
    slateContainer = Color(0xFFE5EEFA),
    priorityPin = Color(0xFF566370),
    priorityUrgent = Color(0xFF6C2847),
    priorityUrgentContainer = Color(0xFFF6E9EF),
    timerActive = Color(0xFF1F4D8F),
    financeSafe = Color(0xFF1F6B4C),
    financeWarn = Color(0xFF566370),
    financeOver = Color(0xFF6C2847),
    financeOverHatch = Color(0x336C2847),
    financeBanked = Color(0xFF1F4D8F),
    glassDockBase = Color(0xF2FFFFFF),
    glassActiveLens = Color(0xFFF1F0F5),
)

val LightHighContrastColors = LightPorcelainColors.copy(
    borderHairline = Color(0xFFA8A6B0),
    borderOutline = Color(0xFF6E6D74),
    borderOutlineVariant = Color(0xFF6E6D74),
    borderGlassRim = Color(0xFF6E6D74),
    textPrimary = Color(0xFF0B0B0D),
    textSecondary = Color(0xFF2B2B30),
    textMuted = Color(0xFF47464B),
    glassDockBase = Color(0xFAFFFFFF),
    glassActiveLens = Color(0xFFE6E4EC),
)

@Composable
fun rememberInterFontFamily(): FontFamily = FontFamily(
    Font(Res.font.inter_regular, weight = FontWeight.Normal),
    Font(Res.font.inter_medium, weight = FontWeight.Medium),
    Font(Res.font.inter_semibold, weight = FontWeight.SemiBold),
    Font(Res.font.inter_bold, weight = FontWeight.Bold),
)

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Immutable
data class AppTypography(
    val timerHero: TextStyle,
    val displayLg: TextStyle,
    val headlineLg: TextStyle,
    val headlineMd: TextStyle,
    val headlineSm: TextStyle,
    val titleLg: TextStyle,
    val titleMd: TextStyle,
    val bodyLg: TextStyle,
    val bodyMd: TextStyle,
    val bodySm: TextStyle,
    val labelLg: TextStyle,
    val labelMd: TextStyle,
    val labelSm: TextStyle,
    val monoSm: TextStyle,
) {
    companion object {
        fun create(fontFamily: FontFamily = FontFamily.SansSerif): AppTypography = AppTypography(
            timerHero = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 44.sp,
                lineHeight = 48.sp,
                letterSpacing = (-0.8).sp,
                fontFeatureSettings = "tnum",
            ),
            displayLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.6).sp,
                fontFeatureSettings = "tnum",
            ),
            headlineLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.35).sp,
            ),
            headlineMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.2).sp,
            ),
            headlineSm = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                letterSpacing = (-0.15).sp,
            ),
            titleLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            ),
            titleMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            ),
            bodyLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            ),
            bodyMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            bodySm = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            ),
            labelLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.1.sp,
                fontFeatureSettings = "tnum",
            ),
            labelMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
            labelSm = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.25.sp,
                fontFeatureSettings = "tnum",
            ),
            monoSm = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Immutable
data class AppShapes(
    val card: Shape = RoundedCornerShape(20.dp),
    val sheetOuter: Shape = RoundedCornerShape(36.dp),
    val sheetTop: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    val nestedStrip: Shape = RoundedCornerShape(24.dp),
    val popover: Shape = RoundedCornerShape(16.dp),
    val subRow: Shape = RoundedCornerShape(14.dp),
    val subCard: Shape = RoundedCornerShape(12.dp),
    val segment: Shape = RoundedCornerShape(8.dp),
    val checkbox: Shape = RoundedCornerShape(6.dp),
    val dockOuter: Shape = RoundedCornerShape(30.dp),
    val dockInnerTab: Shape = RoundedCornerShape(24.dp),
    val pill: Shape = CircleShape,
)

@Immutable
data class AppSpacing(
    val pageHorizontal: Dp = 16.dp,
    val cardPadding: Dp = 16.dp,
    val cardPaddingLarge: Dp = 20.dp,
    val sectionGap: Dp = 16.dp,
    val dockInternalPadding: Dp = 6.dp,
    val dockNavHeight: Dp = 60.dp,
    val dockTrayHeight: Dp = 44.dp,
    val timelineGutter: Dp = 48.dp,
    val minTouchTarget: Dp = 48.dp,
    val modalBackdropBlurRadius: Dp = 7.dp,
    val dockGlassBlurRadius: Dp = 18.dp,
)

/**
 * Verified Material 3 Expressive & Standard unit-mass (m = 1.0) spring physics,
 * defined directly in Compose Animation without any Material 3 dependency.
 * Honors [reducedMotion] by degrading spatial & effects springs to instant snaps.
 */
@Immutable
data class AppMotionScheme(
    val reducedMotion: Boolean = false,
    val spatialFast: SpringSpec<Float> = spring(dampingRatio = 0.6f, stiffness = 800f),
    val spatialDefault: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 380f),
    val spatialSlow: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 200f),
    val standardFast: SpringSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 1400f),
    val standardDefault: SpringSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 700f),
    val effectsFast: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 3800f),
    val effectsDefault: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 1600f),
    val effectsSlow: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 800f),
) {
    fun <T> resolve(spec: SpringSpec<T>): AnimationSpec<T> =
        if (reducedMotion) snap() else spec

    companion object {
        const val OVERDRAG_MAX_DP = 48f
        const val OVERDRAG_RESISTANCE = 0.55f

        /**
         * Hyperbolic overdrag resistance:
         * y(Δ) = dMax * (1 - 1 / (k * |Δ| / dMax + 1)) * sign(Δ)
         */
        fun hyperbolicOverdrag(
            deltaDp: Float,
            dMaxDp: Float = OVERDRAG_MAX_DP,
            kResist: Float = OVERDRAG_RESISTANCE,
        ): Float {
            if (deltaDp == 0f || dMaxDp <= 0f) return 0f
            val absDelta = abs(deltaDp)
            val resisted = dMaxDp * (1f - 1f / (kResist * absDelta / dMaxDp + 1f))
            return resisted * sign(deltaDp)
        }
    }
}

val LocalAppColors = staticCompositionLocalOf { DarkCharcoalColors }
val LocalAppTypography = staticCompositionLocalOf { AppTypography.create() }
val LocalAppShapes = staticCompositionLocalOf { AppShapes() }
val LocalAppSpacing = staticCompositionLocalOf { AppSpacing() }
val LocalAppMotion = staticCompositionLocalOf { AppMotionScheme() }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalReducedTransparency = staticCompositionLocalOf { false }
val LocalSupportsGlassBlur = staticCompositionLocalOf { true }

object AppTheme {
    val colors: AppColors
        @Composable @ReadOnlyComposable get() = LocalAppColors.current

    val typography: AppTypography
        @Composable @ReadOnlyComposable get() = LocalAppTypography.current

    val shapes: AppShapes
        @Composable @ReadOnlyComposable get() = LocalAppShapes.current

    val spacing: AppSpacing
        @Composable @ReadOnlyComposable get() = LocalAppSpacing.current

    val motion: AppMotionScheme
        @Composable @ReadOnlyComposable get() = LocalAppMotion.current
}

fun resolveIsDarkTheme(
    polarity: ThemePolarity,
    systemDark: Boolean,
): Boolean = when (polarity) {
    ThemePolarity.DARK -> true
    ThemePolarity.LIGHT -> false
    ThemePolarity.SYSTEM -> systemDark
}

fun resolveAppColors(
    polarity: ThemePolarity,
    systemDark: Boolean,
    highContrast: Boolean = false,
): AppColors {
    val useDark = resolveIsDarkTheme(polarity = polarity, systemDark = systemDark)
    return when {
        useDark && highContrast -> DarkHighContrastColors
        useDark -> DarkCharcoalColors
        highContrast -> LightHighContrastColors
        else -> LightPorcelainColors
    }
}

@Composable
fun TuduTheme(
    polarity: ThemePolarity = ThemePolarity.SYSTEM,
    highContrast: Boolean = false,
    reducedMotion: Boolean = false,
    reducedTransparency: Boolean = false,
    supportsGlassBlur: Boolean = true,
    useBundledFonts: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val colors = resolveAppColors(
        polarity = polarity,
        systemDark = systemDark,
        highContrast = highContrast,
    )
    val fontFamily = if (useBundledFonts) rememberInterFontFamily() else FontFamily.SansSerif
    val typography = AppTypography.create(fontFamily)
    val motion = AppMotionScheme(reducedMotion = reducedMotion)

    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalAppTypography provides typography,
        LocalAppShapes provides AppShapes(),
        LocalAppSpacing provides AppSpacing(),
        LocalAppMotion provides motion,
        LocalReducedMotion provides reducedMotion,
        LocalReducedTransparency provides reducedTransparency,
        LocalSupportsGlassBlur provides supportsGlassBlur,
        content = content,
    )
}

@Composable
fun TuduTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    TuduTheme(
        polarity = if (darkTheme) ThemePolarity.DARK else ThemePolarity.LIGHT,
        content = content,
    )
}
