package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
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
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.LocalGlassClarity
import com.hyder.tudu.tactile.compose.glass.LocalGlassRenderTier
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.TuduAnimationEngine
import com.hyder.tudu.tactile.compose.shape.ContinuousSquircleShape
import com.hyder.tudu.tactile.haptics.NoOpTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import com.hyder.tudu.tactile.physics.HyperbolicRubberBand
import com.hyder.tudu.tactile.tokens.TactileTokens
import org.jetbrains.compose.resources.Font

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
    bgOuter = Color(TactileTokens.DarkColors.bgOuter),
    bgCanvas = Color(TactileTokens.DarkColors.bgCanvas),
    bgSurfaceLow = Color(TactileTokens.DarkColors.bgSurfaceLow),
    bgSurface1 = Color(TactileTokens.DarkColors.bgSurface1),
    bgSurface2 = Color(TactileTokens.DarkColors.bgSurface2),
    bgSurface3 = Color(TactileTokens.DarkColors.bgSurface3),
    borderHairline = Color(TactileTokens.DarkColors.borderHairline),
    borderOutline = Color(TactileTokens.DarkColors.borderOutline),
    borderOutlineVariant = Color(TactileTokens.DarkColors.borderOutlineVariant),
    borderGlassRim = Color(TactileTokens.DarkColors.borderGlassRim),
    textPrimary = Color(TactileTokens.DarkColors.textPrimary),
    textHero = Color(TactileTokens.DarkColors.textHero),
    textSecondary = Color(TactileTokens.DarkColors.textSecondary),
    textMuted = Color(TactileTokens.DarkColors.textMuted),
    primaryAction = Color(TactileTokens.DarkColors.primaryAction),
    onPrimaryAction = Color(TactileTokens.DarkColors.onPrimaryAction),
    accentPrimary = Color(TactileTokens.DarkColors.accentPrimary),
    priorityAccent = Color(TactileTokens.DarkColors.priorityAccent),
    priorityContainer = Color(TactileTokens.DarkColors.priorityContainer),
    sagePositive = Color(TactileTokens.DarkColors.sagePositive),
    sageContainer = Color(TactileTokens.DarkColors.sageContainer),
    alertAccent = Color(TactileTokens.DarkColors.alertAccent),
    alertContainer = Color(TactileTokens.DarkColors.alertContainer),
    slateFocus = Color(TactileTokens.DarkColors.slateFocus),
    slateContainer = Color(TactileTokens.DarkColors.slateContainer),
    priorityPin = Color(TactileTokens.DarkColors.priorityPin),
    priorityUrgent = Color(TactileTokens.DarkColors.priorityUrgent),
    priorityUrgentContainer = Color(TactileTokens.DarkColors.priorityUrgentContainer),
    timerActive = Color(TactileTokens.DarkColors.timerActive),
    financeSafe = Color(TactileTokens.DarkColors.financeSafe),
    financeWarn = Color(TactileTokens.DarkColors.financeWarn),
    financeOver = Color(TactileTokens.DarkColors.financeOver),
    financeOverHatch = Color(TactileTokens.DarkColors.financeOverHatch),
    financeBanked = Color(TactileTokens.DarkColors.financeBanked),
    glassDockBase = Color(TactileTokens.DarkColors.glassDockBase),
    glassActiveLens = Color(TactileTokens.DarkColors.glassActiveLens),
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
    bgOuter = Color(TactileTokens.LightColors.bgOuter),
    bgCanvas = Color(TactileTokens.LightColors.bgCanvas),
    bgSurfaceLow = Color(TactileTokens.LightColors.bgSurfaceLow),
    bgSurface1 = Color(TactileTokens.LightColors.bgSurface1),
    bgSurface2 = Color(TactileTokens.LightColors.bgSurface2),
    bgSurface3 = Color(TactileTokens.LightColors.bgSurface3),
    borderHairline = Color(TactileTokens.LightColors.borderHairline),
    borderOutline = Color(TactileTokens.LightColors.borderOutline),
    borderOutlineVariant = Color(TactileTokens.LightColors.borderOutlineVariant),
    borderGlassRim = Color(TactileTokens.LightColors.borderGlassRim),
    textPrimary = Color(TactileTokens.LightColors.textPrimary),
    textHero = Color(TactileTokens.LightColors.textHero),
    textSecondary = Color(TactileTokens.LightColors.textSecondary),
    textMuted = Color(TactileTokens.LightColors.textMuted),
    primaryAction = Color(TactileTokens.LightColors.primaryAction),
    onPrimaryAction = Color(TactileTokens.LightColors.onPrimaryAction),
    accentPrimary = Color(TactileTokens.LightColors.accentPrimary),
    priorityAccent = Color(TactileTokens.LightColors.priorityAccent),
    priorityContainer = Color(TactileTokens.LightColors.priorityContainer),
    sagePositive = Color(TactileTokens.LightColors.sagePositive),
    sageContainer = Color(TactileTokens.LightColors.sageContainer),
    alertAccent = Color(TactileTokens.LightColors.alertAccent),
    alertContainer = Color(TactileTokens.LightColors.alertContainer),
    slateFocus = Color(TactileTokens.LightColors.slateFocus),
    slateContainer = Color(TactileTokens.LightColors.slateContainer),
    priorityPin = Color(TactileTokens.LightColors.priorityPin),
    priorityUrgent = Color(TactileTokens.LightColors.priorityUrgent),
    priorityUrgentContainer = Color(TactileTokens.LightColors.priorityUrgentContainer),
    timerActive = Color(TactileTokens.LightColors.timerActive),
    financeSafe = Color(TactileTokens.LightColors.financeSafe),
    financeWarn = Color(TactileTokens.LightColors.financeWarn),
    financeOver = Color(TactileTokens.LightColors.financeOver),
    financeOverHatch = Color(TactileTokens.LightColors.financeOverHatch),
    financeBanked = Color(TactileTokens.LightColors.financeBanked),
    glassDockBase = Color(TactileTokens.LightColors.glassDockBase),
    glassActiveLens = Color(TactileTokens.LightColors.glassActiveLens),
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
                fontSize = TactileTokens.TypographySp.timerHero.sp,
                lineHeight = 48.sp,
                letterSpacing = (-0.8).sp,
                fontFeatureSettings = "tnum",
            ),
            displayLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = TactileTokens.TypographySp.displayLg.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.6).sp,
                fontFeatureSettings = "tnum",
            ),
            headlineLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = TactileTokens.TypographySp.headlineLg.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.35).sp,
            ),
            headlineMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = TactileTokens.TypographySp.headlineMd.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.2).sp,
            ),
            headlineSm = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = TactileTokens.TypographySp.headlineSm.sp,
                lineHeight = 24.sp,
                letterSpacing = (-0.15).sp,
            ),
            titleLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = TactileTokens.TypographySp.titleLg.sp,
                lineHeight = 22.sp,
            ),
            titleMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = TactileTokens.TypographySp.titleMd.sp,
                lineHeight = 20.sp,
            ),
            bodyLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = TactileTokens.TypographySp.bodyLg.sp,
                lineHeight = 24.sp,
            ),
            bodyMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = TactileTokens.TypographySp.bodyMd.sp,
                lineHeight = 20.sp,
            ),
            bodySm = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = TactileTokens.TypographySp.bodySm.sp,
                lineHeight = 18.sp,
            ),
            labelLg = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = TactileTokens.TypographySp.labelLg.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.1.sp,
                fontFeatureSettings = "tnum",
            ),
            labelMd = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = TactileTokens.TypographySp.labelMd.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
            labelSm = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = TactileTokens.TypographySp.labelSm.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.25.sp,
                fontFeatureSettings = "tnum",
            ),
            monoSm = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = TactileTokens.TypographySp.monoSm.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Immutable
data class AppShapes(
    val card: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.card.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val sheetOuter: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.sheetOuter.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val sheetTop: Shape = ContinuousSquircleShape(
        topStart = TactileTokens.RadiusDp.sheetTop.dp,
        topEnd = TactileTokens.RadiusDp.sheetTop.dp,
        bottomEnd = 0.dp,
        bottomStart = 0.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val nestedStrip: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.nestedStrip.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val popover: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.popover.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val subRow: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.subRow.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val subCard: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.subCard.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val segment: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.segment.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val checkbox: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.checkbox.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val dockOuter: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.dockOuter.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val dockInnerTab: Shape = ContinuousSquircleShape(
        radius = TactileTokens.RadiusDp.dockInnerTab.dp,
        smoothing = TactileTokens.Shape.cornerSmoothing,
    ),
    val pill: Shape = CircleShape,
)

@Immutable
data class AppSpacing(
    val pageHorizontal: Dp = TactileTokens.SpacingDp.pageHorizontal.dp,
    val cardPadding: Dp = TactileTokens.SpacingDp.cardPadding.dp,
    val cardPaddingLarge: Dp = TactileTokens.SpacingDp.cardPaddingLarge.dp,
    val sectionGap: Dp = TactileTokens.SpacingDp.sectionGap.dp,
    val dockInternalPadding: Dp = TactileTokens.SpacingDp.dockInternalPadding.dp,
    val dockNavHeight: Dp = TactileTokens.SpacingDp.dockNavHeight.dp,
    val dockTrayHeight: Dp = TactileTokens.SpacingDp.dockTrayHeight.dp,
    val timelineGutter: Dp = TactileTokens.SpacingDp.timelineGutter.dp,
    val minTouchTarget: Dp = TactileTokens.SpacingDp.minTouchTarget.dp,
    val modalBackdropBlurRadius: Dp = TactileTokens.Glass.modalBackdropBlurRadiusDp.dp,
    val dockGlassBlurRadius: Dp = TactileTokens.Glass.dockGlassBlurRadiusDp.dp,
)

/**
 * Unit-mass (m = 1.0) spring physics bound 1:1 to [TactileTokens.Spring].
 * Honors [reducedMotion] by degrading spatial & effects springs to instant snaps.
 */
@Immutable
data class AppMotionScheme(
    val reducedMotion: Boolean = false,
    val spatialFast: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.spatialExpressiveFast.dampingRatio,
        stiffness = TactileTokens.Spring.spatialExpressiveFast.stiffness,
    ),
    val spatialDefault: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.spatialExpressiveDefault.dampingRatio,
        stiffness = TactileTokens.Spring.spatialExpressiveDefault.stiffness,
    ),
    val spatialSlow: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.spatialExpressiveSlow.dampingRatio,
        stiffness = TactileTokens.Spring.spatialExpressiveSlow.stiffness,
    ),
    val standardFast: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.spatialStandardFast.dampingRatio,
        stiffness = TactileTokens.Spring.spatialStandardFast.stiffness,
    ),
    val standardDefault: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.spatialStandardDefault.dampingRatio,
        stiffness = TactileTokens.Spring.spatialStandardDefault.stiffness,
    ),
    val effectsFast: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.effectsFast.dampingRatio,
        stiffness = TactileTokens.Spring.effectsFast.stiffness,
    ),
    val effectsDefault: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.effectsDefault.dampingRatio,
        stiffness = TactileTokens.Spring.effectsDefault.stiffness,
    ),
    val effectsSlow: SpringSpec<Float> = spring(
        dampingRatio = TactileTokens.Spring.effectsSlow.dampingRatio,
        stiffness = TactileTokens.Spring.effectsSlow.stiffness,
    ),
) {
    fun <T> resolve(spec: SpringSpec<T>): AnimationSpec<T> =
        if (reducedMotion) snap() else spec

    companion object {
        const val OVERDRAG_MAX_DP = TactileTokens.Spring.overdragMaxDp
        const val OVERDRAG_RESISTANCE = TactileTokens.Spring.overdragResistance

        /**
         * Hyperbolic overdrag resistance delegating to [HyperbolicRubberBand.clamp]:
         * y(Δ) = dMax * (1 - 1 / (k * |Δ| / dMax + 1)) * sign(Δ)
         */
        fun hyperbolicOverdrag(
            deltaDp: Float,
            dMaxDp: Float = OVERDRAG_MAX_DP,
            kResist: Float = OVERDRAG_RESISTANCE,
        ): Float {
            if (deltaDp == 0f || dMaxDp <= 0f || kResist <= 0f) return 0f
            return HyperbolicRubberBand.clamp(
                offset = deltaDp.toDouble(),
                dimension = dMaxDp.toDouble(),
                coefficient = kResist.toDouble(),
            ).toFloat()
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
    glassClarity: GlassClarity = GlassClarity.REGULAR,
    glassRenderTier: GlassRenderTier? = null,
    tactileHaptics: TactileHapticsEngine = NoOpTactileHapticsEngine,
    animationEngine: TuduAnimationEngine = TuduAnimationEngine.Default,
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
    val resolvedGlassTier = glassRenderTier ?: when {
        reducedTransparency || !supportsGlassBlur || highContrast || glassClarity == GlassClarity.SOLID ->
            GlassRenderTier.STATIC_MATTE
        else -> GlassRenderTier.HIGH
    }

    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalAppTypography provides typography,
        LocalAppShapes provides AppShapes(),
        LocalAppSpacing provides AppSpacing(),
        LocalAppMotion provides motion,
        LocalReducedMotion provides reducedMotion,
        LocalReducedTransparency provides reducedTransparency,
        LocalSupportsGlassBlur provides supportsGlassBlur,
        LocalGlassClarity provides glassClarity,
        LocalGlassRenderTier provides resolvedGlassTier,
        LocalTactileHaptics provides tactileHaptics,
        LocalTactileReducedMotion provides reducedMotion,
        LocalTuduAnimationEngine provides animationEngine,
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
