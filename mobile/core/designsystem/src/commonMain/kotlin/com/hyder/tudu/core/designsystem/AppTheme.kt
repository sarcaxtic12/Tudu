package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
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
    val borderGlassRim: Color,
    val textPrimary: Color,
    val textHero: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentPrimary: Color,
    val priorityPin: Color,
    val priorityUrgent: Color,
    val timerActive: Color,
    val financeSafe: Color,
    val financeWarn: Color,
    val financeOver: Color,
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
    borderGlassRim = Color(0x24FFFFFF),
    textPrimary = Color(0xFFE3E2E6),
    textHero = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFC4C7C9),
    textMuted = Color(0xFF8E9193),
    accentPrimary = Color(0xFFC0C7D5),
    priorityPin = Color(0xFFF2BE71),
    priorityUrgent = Color(0xFFFFB4AB),
    timerActive = Color(0xFFC4B5FD),
    financeSafe = Color(0xFF38E2C8),
    financeWarn = Color(0xFFF2BE71),
    financeOver = Color(0xFFFF9E82),
    financeBanked = Color(0xFF67D4FC),
    glassDockBase = Color(0xBF1F1F23),
    glassActiveLens = Color(0x1FFFFFFF),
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
    borderGlassRim = Color(0xCCFFFFFF),
    textPrimary = Color(0xFF151C27),
    textHero = Color(0xFF000000),
    textSecondary = Color(0xFF46464A),
    textMuted = Color(0xFF76777B),
    accentPrimary = Color(0xFF1A56C4),
    priorityPin = Color(0xFF9A4406),
    priorityUrgent = Color(0xFFBA1A1A),
    timerActive = Color(0xFF6324C7),
    financeSafe = Color(0xFF3A665E),
    financeWarn = Color(0xFF9A4406),
    financeOver = Color(0xFFBA1A1A),
    financeBanked = Color(0xFF304962),
    glassDockBase = Color(0xB3E7EEFE),
    glassActiveLens = Color(0xCCDCE2F3),
)

@Immutable
data class AppTypography(
    val timerHero: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        fontFeatureSettings = "tnum",
    ),
    val displayLg: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontFeatureSettings = "tnum",
    ),
    val headlineMd: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    val titleLg: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    val bodyMd: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    val labelMd: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    val labelSm: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
)

@Immutable
data class AppShapes(
    val card: Shape = RoundedCornerShape(20.dp),
    val sheetTop: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    val popover: Shape = RoundedCornerShape(16.dp),
    val dockOuter: Shape = RoundedCornerShape(30.dp),
    val dockInnerTab: Shape = RoundedCornerShape(24.dp),
    val pill: Shape = CircleShape,
)

@Immutable
data class AppSpacing(
    val pageHorizontal: Dp = 16.dp,
    val cardPadding: Dp = 16.dp,
    val sectionGap: Dp = 16.dp,
    val dockInternalPadding: Dp = 6.dp,
    val dockNavHeight: Dp = 60.dp,
    val dockTrayHeight: Dp = 44.dp,
    val minTouchTarget: Dp = 48.dp,
)

/**
 * Verified Material 3 Expressive & Standard unit-mass (m = 1.0) spring physics,
 * defined directly in Compose Animation without any Material 3 dependency.
 */
@Immutable
data class AppMotionScheme(
    val spatialFast: SpringSpec<Float> = spring(dampingRatio = 0.6f, stiffness = 800f),
    val spatialDefault: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 380f),
    val spatialSlow: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 200f),
    val standardFast: SpringSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 1400f),
    val standardDefault: SpringSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 700f),
    val effectsFast: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 3800f),
    val effectsDefault: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 1600f),
    val effectsSlow: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 800f),
)

private val LocalAppColors = staticCompositionLocalOf { DarkCharcoalColors }
private val LocalAppTypography = staticCompositionLocalOf { AppTypography() }
private val LocalAppShapes = staticCompositionLocalOf { AppShapes() }
private val LocalAppSpacing = staticCompositionLocalOf { AppSpacing() }
private val LocalAppMotion = staticCompositionLocalOf { AppMotionScheme() }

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

@Composable
fun TuduTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkCharcoalColors else LightPorcelainColors
    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalAppTypography provides AppTypography(),
        LocalAppShapes provides AppShapes(),
        LocalAppSpacing provides AppSpacing(),
        LocalAppMotion provides AppMotionScheme(),
        content = content,
    )
}
