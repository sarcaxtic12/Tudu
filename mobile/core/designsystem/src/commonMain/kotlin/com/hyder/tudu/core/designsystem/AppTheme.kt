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
    val borderOutlineVariant: Color,
    val borderGlassRim: Color,
    val textPrimary: Color,
    val textHero: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val primaryAction: Color,
    val onPrimaryAction: Color,
    val accentPrimary: Color,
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
    bgOuter = Color(0xFF0D0E11),
    bgCanvas = Color(0xFF121316),
    bgSurfaceLow = Color(0xFF1B1B1F),
    bgSurface1 = Color(0xFF1F1F23),
    bgSurface2 = Color(0xFF292A2D),
    bgSurface3 = Color(0xFF343538),
    borderHairline = Color(0x0FFFFFFF),
    borderOutlineVariant = Color(0xFF444749),
    borderGlassRim = Color(0x24FFFFFF),
    textPrimary = Color(0xFFE3E2E6),
    textHero = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFC4C7C9),
    textMuted = Color(0xFF9E9FA2),
    primaryAction = Color(0xFFF2F3F5),
    onPrimaryAction = Color(0xFF121316),
    accentPrimary = Color(0xFFC0C7D5),
    priorityPin = Color(0xFFF2BE71),
    priorityUrgent = Color(0xFFFFB4AB),
    priorityUrgentContainer = Color(0xFF93000A),
    timerActive = Color(0xFFD4DAE6),
    financeSafe = Color(0xFFA3D1C4),
    financeWarn = Color(0xFFF2BE71),
    financeOver = Color(0xFFD48682),
    financeOverHatch = Color(0x40C97A7E),
    financeBanked = Color(0xFF85A5CC),
    glassDockBase = Color(0xBF1F1F23),
    glassActiveLens = Color(0x1FFFFFFF),
)

val DarkHighContrastColors = DarkCharcoalColors.copy(
    borderHairline = Color(0x33FFFFFF),
    borderGlassRim = Color(0x4DFFFFFF),
    textPrimary = Color(0xFFF5F6F8),
    textSecondary = Color(0xFFD8DADC),
    textMuted = Color(0xFFB5B8BC),
    glassDockBase = Color(0xEB1B1B1F),
    glassActiveLens = Color(0x33FFFFFF),
)

val LightPorcelainColors = AppColors(
    isDark = false,
    bgOuter = Color(0xFFF0F3FF),
    bgCanvas = Color(0xFFF9F9FF),
    bgSurfaceLow = Color(0xFFF0F3FF),
    bgSurface1 = Color(0xFFFFFFFF),
    bgSurface2 = Color(0xFFE7EEFE),
    bgSurface3 = Color(0xFFDCE2F3),
    borderHairline = Color(0x66C7C6CB),
    borderOutlineVariant = Color(0xFFC7C6CB),
    borderGlassRim = Color(0xCCFFFFFF),
    textPrimary = Color(0xFF151C27),
    textHero = Color(0xFF000000),
    textSecondary = Color(0xFF46464A),
    textMuted = Color(0xFF5B5D62),
    primaryAction = Color(0xFF151C27),
    onPrimaryAction = Color(0xFFFFFFFF),
    accentPrimary = Color(0xFF354F73),
    priorityPin = Color(0xFF945B00),
    priorityUrgent = Color(0xFF9E1420),
    priorityUrgentContainer = Color(0xFFFFDAD6),
    timerActive = Color(0xFF2D3748),
    financeSafe = Color(0xFF3A665E),
    financeWarn = Color(0xFF945B00),
    financeOver = Color(0xFF9E1420),
    financeOverHatch = Color(0x24BA1A1A),
    financeBanked = Color(0xFF304962),
    glassDockBase = Color(0xB3E7EEFE),
    glassActiveLens = Color(0xCCDCE2F3),
)

val LightHighContrastColors = LightPorcelainColors.copy(
    borderHairline = Color(0xB376777B),
    borderGlassRim = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF0B1018),
    textSecondary = Color(0xFF2F3136),
    textMuted = Color(0xFF47494E),
    glassDockBase = Color(0xEBE7EEFE),
    glassActiveLens = Color(0xF0DCE2F3),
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
        )
    }
}

@Immutable
data class AppShapes(
    val card: Shape = RoundedCornerShape(20.dp),
    val sheetTop: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    val popover: Shape = RoundedCornerShape(16.dp),
    val subCard: Shape = RoundedCornerShape(12.dp),
    val segment: Shape = RoundedCornerShape(8.dp),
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
