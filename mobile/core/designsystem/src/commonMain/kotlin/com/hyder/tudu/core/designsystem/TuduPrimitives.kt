package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.LocalGlassClarity
import com.hyder.tudu.tactile.compose.glass.curvedScrollEdgeFade
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.overlay.LocalTuduModalOverlayHost
import com.hyder.tudu.tactile.compose.overlay.TuduAnchoredDropdownOverlay
import com.hyder.tudu.tactile.compose.overlay.rememberAnchorBoundsHolder
import com.hyder.tudu.tactile.compose.overlay.trackAnchorBounds
import com.hyder.tudu.tactile.compose.shape.ContinuousSquircleShape
import com.hyder.tudu.tactile.compose.shape.ProvideConcentricContainerRadius
import com.hyder.tudu.tactile.compose.shape.rememberConcentricShape
import com.hyder.tudu.tactile.haptics.HapticDebounceGate
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.physics.HyperbolicRubberBand
import com.hyder.tudu.tactile.tokens.TactileTokens
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * Standardized pill size scale shared by all interactive and status pills.
 * Optical horizontal padding gives text edges slightly more breathing room than icon edges.
 */
enum class TuduPillSize(
    val visualHeight: Dp,
    val iconSize: Dp,
    val padTextH: Dp,
    val padIconH: Dp,
) {
    SM(32.dp, 14.dp, 12.dp, 10.dp),
    MD(40.dp, 18.dp, 16.dp, 14.dp),
    LG(48.dp, 20.dp, 20.dp, 18.dp),
    FAB(56.dp, 22.dp, 22.dp, 20.dp),
    ;

    /**
     * Icon-only pills are strictly circular (`width == height == visualHeight`).
     */
    val circularDiameter: Dp
        get() = visualHeight

    /**
     * Minimum width floor for short-text pills (e.g., "5m", "1h", "S", "M", "T") so they are
     * always at least as wide as they are tall and never warp into vertical ovals.
     */
    val minTextPillWidth: Dp
        get() = visualHeight

    /**
     * Guaranteed clickable touch target clearing Android's 48dp accessibility minimum.
     */
    fun touchTargetSize(minTouchTarget: Dp = 48.dp): Dp =
        if (visualHeight >= minTouchTarget) visualHeight else minTouchTarget
}

enum class TuduPillVariant {
    GLASS,
    PRIMARY,
    TONAL,
    OUTLINED,
    DANGER,
    GHOST,
}

enum class MenuDensityStyle {
    GROUPED_CARDS,
    COMPACT_LIST,
    MINIMAL,
}

@Composable
fun TuduMatteCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AppTheme.colors.bgSurface1,
    accentRailColor: Color? = null,
    contentPadding: Dp = AppTheme.spacing.cardPadding,
    shape: Shape = AppTheme.shapes.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val railModifier = if (accentRailColor != null) {
        Modifier.drawBehind {
            val railW = 3.dp.toPx()
            drawRoundRect(
                color = accentRailColor,
                topLeft = Offset(0f, 12.dp.toPx()),
                size = Size(railW, (size.height - 24.dp.toPx()).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(railW, railW),
            )
        }
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .matteSurface(shape = shape, containerColor = containerColor)
            .then(railModifier)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Universal parameterized pill primitive modeled on the translucent tinted backdrop + crisp 1dp
 * lighter outer outline aesthetic.
 *
 * Enforces:
 * - Strict circular geometry (`width == height == size.visualHeight`, `CircleShape`) when
 *   [label] and [prefixLabel] are both null.
 * - Minimum 48dp interactive hit target when [onClick] is non-null.
 * - Phase-deferred spring press feedback via [pillMotionFeedback] and [LocalTuduHaptics].
 */
@Composable
fun TuduPill(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: TuduPillSize = TuduPillSize.MD,
    variant: TuduPillVariant = TuduPillVariant.GLASS,
    leadingGlyph: TuduIconGlyph? = null,
    trailingGlyph: TuduIconGlyph? = null,
    label: String? = null,
    prefixLabel: String? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    outlineColor: Color? = null,
    badgeDot: Boolean = false,
    badgeColor: Color? = null,
    animationPreset: PillAnimationPreset = PillAnimationPreset.SETTLE,
    enableHaptics: Boolean = true,
    enabled: Boolean = true,
    selected: Boolean = false,
    contentDescription: String? = null,
    spreadContent: Boolean = false,
    fillWidth: Boolean = false,
    compactVerticalApron: Boolean = false,
) {
    TuduPillCore(
        onClick = onClick,
        modifier = modifier,
        size = size,
        variant = variant,
        leadingGlyph = leadingGlyph,
        leadingDotColor = null,
        trailingGlyph = trailingGlyph,
        trailingGlyphRotation = null,
        label = label,
        prefixLabel = prefixLabel,
        containerColor = containerColor,
        contentColor = contentColor,
        outlineColor = outlineColor,
        badgeDot = badgeDot,
        badgeColor = badgeColor,
        animationPreset = animationPreset,
        enableHaptics = enableHaptics,
        enabled = enabled,
        selected = selected,
        contentDescription = contentDescription,
        role = Role.Button,
        spreadContent = spreadContent,
        fillWidth = fillWidth,
        compactVerticalApron = compactVerticalApron,
    )
}

@Composable
private fun TuduPillCore(
    onClick: (() -> Unit)?,
    modifier: Modifier,
    size: TuduPillSize,
    variant: TuduPillVariant,
    leadingGlyph: TuduIconGlyph?,
    leadingDotColor: Color?,
    trailingGlyph: TuduIconGlyph?,
    trailingGlyphRotation: (() -> Float)?,
    label: String?,
    prefixLabel: String?,
    containerColor: Color?,
    contentColor: Color?,
    outlineColor: Color?,
    badgeDot: Boolean,
    badgeColor: Color?,
    animationPreset: PillAnimationPreset,
    enableHaptics: Boolean,
    enabled: Boolean,
    selected: Boolean,
    contentDescription: String?,
    role: Role,
    spreadContent: Boolean = false,
    fillWidth: Boolean = false,
    compactVerticalApron: Boolean = false,
) {
    val colors = AppTheme.colors
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val buttonConfig = LocalTuduAnimationEngine.current.buttons
    val interactionSource = remember { MutableInteractionSource() }
    val isIconOnly = label == null && prefixLabel == null
    val isInteractive = onClick != null

    val defaultBg = when (variant) {
        TuduPillVariant.GLASS -> if (selected) {
            colors.bgSurface2.copy(alpha = 0.94f)
        } else {
            colors.bgSurface1.copy(alpha = 0.88f)
        }
        TuduPillVariant.PRIMARY -> colors.primaryAction
        TuduPillVariant.TONAL -> if (selected) colors.bgSurface3 else colors.bgSurface2
        TuduPillVariant.OUTLINED -> if (selected) colors.bgSurface2.copy(alpha = 0.65f) else Color.Transparent
        TuduPillVariant.DANGER -> colors.alertContainer
        TuduPillVariant.GHOST -> if (selected) colors.bgSurface2.copy(alpha = 0.48f) else Color.Transparent
    }

    val defaultFg = when (variant) {
        TuduPillVariant.GLASS -> colors.textPrimary
        TuduPillVariant.PRIMARY -> colors.onPrimaryAction
        TuduPillVariant.TONAL -> if (selected) colors.textPrimary else colors.textSecondary
        TuduPillVariant.OUTLINED -> colors.textPrimary
        TuduPillVariant.DANGER -> colors.alertAccent
        TuduPillVariant.GHOST -> if (selected) colors.textPrimary else colors.textSecondary
    }

    val defaultOutline = when (variant) {
        TuduPillVariant.GLASS -> if (selected) {
            colors.primaryAction.copy(alpha = 0.65f)
        } else {
            colors.borderOutline
        }
        TuduPillVariant.PRIMARY -> if (selected) colors.accentPrimary else Color.Transparent
        TuduPillVariant.TONAL -> if (selected) colors.borderOutline else colors.borderHairline
        TuduPillVariant.OUTLINED -> if (selected) colors.primaryAction.copy(alpha = 0.65f) else colors.borderOutline
        TuduPillVariant.DANGER -> colors.alertAccent.copy(alpha = 0.40f)
        TuduPillVariant.GHOST -> Color.Transparent
    }

    val resolvedBgBase = containerColor ?: defaultBg
    val resolvedBg = when {
        enabled -> resolvedBgBase
        variant == TuduPillVariant.PRIMARY -> colors.bgSurface3.copy(alpha = 0.72f)
        else -> resolvedBgBase.copy(alpha = resolvedBgBase.alpha * 0.6f)
    }
    val resolvedFg = if (enabled) (contentColor ?: defaultFg) else colors.textMuted
    val resolvedOutline = when {
        !enabled && variant == TuduPillVariant.PRIMARY -> colors.borderHairline
        else -> outlineColor ?: defaultOutline
    }
    val resolvedBadgeColor = badgeColor ?: colors.priorityPin

    val textStyle = when (size) {
        TuduPillSize.SM -> AppTheme.typography.labelSm
        TuduPillSize.MD -> AppTheme.typography.labelMd
        TuduPillSize.LG, TuduPillSize.FAB -> AppTheme.typography.labelLg
    }

    val pillShape = CircleShape
    val surfaceMod = when {
        variant == TuduPillVariant.GLASS -> Modifier.liquidGlassSurface(
            shape = pillShape,
            baseColor = resolvedBg,
            rimColor = resolvedOutline,
        )
        resolvedOutline != Color.Transparent -> Modifier
            .clip(pillShape)
            .background(resolvedBg, pillShape)
            .border(1.dp, resolvedOutline, pillShape)
        else -> Modifier
            .clip(pillShape)
            .background(resolvedBg, pillShape)
    }

    val motionMod = if (isInteractive) {
        Modifier.pillMotionFeedback(
            interactionSource = interactionSource,
            preset = animationPreset,
            enabled = enabled,
            shape = pillShape,
        )
    } else {
        Modifier
    }

    val semanticsMod = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = {
                if (enableHaptics) {
                    val token = when (animationPreset) {
                        PillAnimationPreset.SETTLE -> buttonConfig.pressHaptic
                        PillAnimationPreset.POP, PillAnimationPreset.BOUNCE -> HapticToken.DETENT_TICK
                    }
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, token)
                }
                onClick()
            },
        )
    } else {
        Modifier
    }

    val minTouch = size.touchTargetSize(AppTheme.spacing.minTouchTarget)

    if (isIconOnly) {
        val touchSizeMod = if (isInteractive && !compactVerticalApron) {
            Modifier.defaultMinSize(minWidth = minTouch, minHeight = minTouch)
        } else {
            Modifier
        }
        Box(
            modifier = modifier
                .then(touchSizeMod)
                .then(semanticsMod)
                .then(clickMod),
            contentAlignment = Alignment.Center,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(size.circularDiameter)
                        .then(motionMod)
                        .then(surfaceMod),
                    contentAlignment = Alignment.Center,
                ) {
                    val glyph = leadingGlyph ?: trailingGlyph
                    if (glyph != null) {
                        TuduIcon(
                            glyph = glyph,
                            tint = resolvedFg,
                            size = size.iconSize,
                            modifier = if (trailingGlyphRotation != null && glyph == trailingGlyph) {
                                Modifier.graphicsLayer { rotationZ = trailingGlyphRotation() }
                            } else {
                                Modifier
                            },
                        )
                    } else if (leadingDotColor != null) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(leadingDotColor, CircleShape),
                        )
                    }
                }
                if (badgeDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 1.dp, y = (-1).dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(resolvedBadgeColor, CircleShape)
                            .border(1.dp, colors.bgCanvas, CircleShape),
                    )
                }
            }
        }
    } else {
        val apronV = if (isInteractive && !compactVerticalApron && size.visualHeight < minTouch) {
            (minTouch - size.visualHeight) / 2
        } else {
            0.dp
        }
        val touchMinWidthMod = if (isInteractive) {
            Modifier.defaultMinSize(minWidth = minTouch)
        } else {
            Modifier
        }
        val hasLeading = leadingGlyph != null || leadingDotColor != null
        val hasTrailing = trailingGlyph != null
        val startPad = if (spreadContent) size.padTextH else if (hasLeading) size.padIconH else size.padTextH
        val endPad = if (spreadContent) size.padTextH else if (hasTrailing) size.padIconH else size.padTextH
        val itemGap = if (size == TuduPillSize.SM) 5.dp else 6.dp
        val prefixColor = if (variant == TuduPillVariant.PRIMARY) {
            resolvedFg.copy(alpha = 0.72f)
        } else {
            colors.textSecondary
        }

        Box(
            modifier = modifier
                .then(touchMinWidthMod)
                .then(semanticsMod)
                .then(clickMod)
                .padding(vertical = apronV),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .then(if (spreadContent || fillWidth) Modifier.fillMaxWidth() else Modifier)
                    .defaultMinSize(minWidth = size.minTextPillWidth)
                    .height(size.visualHeight)
                    .then(motionMod)
                    .then(surfaceMod)
                    .padding(start = startPad, end = endPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (spreadContent) Arrangement.SpaceBetween else Arrangement.Center,
            ) {
                if (spreadContent) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (leadingGlyph != null) {
                            TuduIcon(
                                glyph = leadingGlyph,
                                tint = resolvedFg,
                                size = size.iconSize,
                            )
                            Spacer(modifier = Modifier.width(itemGap))
                        } else if (leadingDotColor != null) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(leadingDotColor, CircleShape),
                            )
                            Spacer(modifier = Modifier.width(itemGap))
                        }

                        if (prefixLabel != null && label != null) {
                            BasicText(
                                text = "$prefixLabel:",
                                style = textStyle.copy(color = if (enabled) prefixColor else colors.textMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            BasicText(
                                text = label,
                                style = textStyle.copy(color = resolvedFg),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            val text = label ?: prefixLabel.orEmpty()
                            BasicText(
                                text = text,
                                style = textStyle.copy(color = resolvedFg),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    if (leadingGlyph != null) {
                        TuduIcon(
                            glyph = leadingGlyph,
                            tint = resolvedFg,
                            size = size.iconSize,
                        )
                        Spacer(modifier = Modifier.width(itemGap))
                    } else if (leadingDotColor != null) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(leadingDotColor, CircleShape),
                        )
                        Spacer(modifier = Modifier.width(itemGap))
                    }

                    if (prefixLabel != null && label != null) {
                        BasicText(
                            text = "$prefixLabel:",
                            style = textStyle.copy(color = if (enabled) prefixColor else colors.textMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        BasicText(
                            text = label,
                            style = textStyle.copy(color = resolvedFg),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val text = label ?: prefixLabel.orEmpty()
                        BasicText(
                            text = text,
                            style = textStyle.copy(color = resolvedFg),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (trailingGlyph != null) {
                    Spacer(modifier = Modifier.width(itemGap))
                    TuduIcon(
                        glyph = trailingGlyph,
                        tint = if (variant == TuduPillVariant.PRIMARY) resolvedFg else colors.textSecondary,
                        size = size.iconSize,
                        modifier = if (trailingGlyphRotation != null) {
                            Modifier.graphicsLayer { rotationZ = trailingGlyphRotation() }
                        } else {
                            Modifier
                        },
                    )
                }
            }

            if (badgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 1.dp, y = (-1).dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(resolvedBadgeColor, CircleShape)
                        .border(1.dp, colors.bgCanvas, CircleShape),
                )
            }
        }
    }
}

/**
 * Direct two-state mode toggle button using the dual-arrow swap glyph (`⇄`) and [PillAnimationPreset.BOUNCE].
 * Immediately switches modes on tap without opening a dropdown menu.
 */
@Composable
fun TuduModeTogglePill(
    valueLabel: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    prefixLabel: String? = null,
    leadingGlyph: TuduIconGlyph? = null,
    size: TuduPillSize = TuduPillSize.MD,
    variant: TuduPillVariant = TuduPillVariant.GLASS,
    enabled: Boolean = true,
    selected: Boolean = false,
    contentDescription: String? = null,
) {
    TuduPill(
        onClick = onToggle,
        modifier = modifier,
        size = size,
        variant = variant,
        leadingGlyph = leadingGlyph,
        trailingGlyph = TuduIconGlyph.MODE_SWAP,
        label = valueLabel,
        prefixLabel = prefixLabel,
        animationPreset = PillAnimationPreset.BOUNCE,
        enableHaptics = true,
        enabled = enabled,
        selected = selected,
        contentDescription = contentDescription,
    )
}

enum class TuduButtonStyle {
    PRIMARY_MONOCHROME,
    SECONDARY_GLASS,
    GHOST,
}

/**
 * Compatibility wrapper delegating to [TuduPill] (`LG` size).
 */
@Composable
fun TuduButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TuduButtonStyle = TuduButtonStyle.PRIMARY_MONOCHROME,
    enabled: Boolean = true,
    leadingGlyph: TuduIconGlyph? = null,
) {
    val variant = when (style) {
        TuduButtonStyle.PRIMARY_MONOCHROME -> TuduPillVariant.PRIMARY
        TuduButtonStyle.SECONDARY_GLASS -> TuduPillVariant.GLASS
        TuduButtonStyle.GHOST -> TuduPillVariant.GHOST
    }
    TuduPill(
        onClick = onClick,
        modifier = modifier,
        size = TuduPillSize.LG,
        variant = variant,
        leadingGlyph = leadingGlyph,
        label = text,
        animationPreset = if (style == TuduButtonStyle.PRIMARY_MONOCHROME) {
            PillAnimationPreset.POP
        } else {
            PillAnimationPreset.SETTLE
        },
        enabled = enabled,
    )
}

enum class TuduChipStyle {
    NEUTRAL,
    PRIORITY_PIN,
    OVERDUE,
    GLASS_PILL,
}

/**
 * Compatibility wrapper delegating to [TuduPill] (`SM` size).
 */
@Composable
fun TuduChip(
    text: String,
    modifier: Modifier = Modifier,
    style: TuduChipStyle = TuduChipStyle.NEUTRAL,
    dotColor: Color? = null,
    leadingGlyph: TuduIconGlyph? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val variant = when (style) {
        TuduChipStyle.NEUTRAL -> TuduPillVariant.TONAL
        TuduChipStyle.PRIORITY_PIN -> TuduPillVariant.TONAL
        TuduChipStyle.OVERDUE -> TuduPillVariant.DANGER
        TuduChipStyle.GLASS_PILL -> TuduPillVariant.GLASS
    }
    val containerOverride = if (style == TuduChipStyle.PRIORITY_PIN) {
        colors.priorityPin.copy(alpha = 0.14f)
    } else {
        null
    }
    val contentOverride = if (style == TuduChipStyle.PRIORITY_PIN) {
        colors.priorityPin
    } else {
        null
    }
    val outlineOverride = if (style == TuduChipStyle.PRIORITY_PIN) {
        colors.priorityPin.copy(alpha = 0.28f)
    } else {
        null
    }

    TuduPillCore(
        onClick = onClick,
        modifier = modifier,
        size = TuduPillSize.SM,
        variant = variant,
        leadingGlyph = leadingGlyph,
        leadingDotColor = if (leadingGlyph == null) dotColor else null,
        trailingGlyph = null,
        trailingGlyphRotation = null,
        label = text,
        prefixLabel = null,
        containerColor = containerOverride,
        contentColor = contentOverride,
        outlineColor = outlineOverride,
        badgeDot = false,
        badgeColor = null,
        animationPreset = PillAnimationPreset.SETTLE,
        enableHaptics = onClick != null,
        enabled = true,
        selected = false,
        contentDescription = null,
        role = Role.Button,
    )
}

/**
 * Pill-in-a-pill or compact rectangular segmented switcher with spring-gliding active lens
 * deferred strictly to graphicsLayer and interactive horizontal finger-drag scrubbing.
 */
@Composable
fun <T> TuduSegmentedSwitcher(
    options: List<T>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    labelFor: (T) -> String,
    modifier: Modifier = Modifier,
    compactRectangular: Boolean = false,
) {
    require(options.isNotEmpty()) { "TuduSegmentedSwitcher requires at least one option" }
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val pagesConfig = LocalTuduAnimationEngine.current.pages
    val reducedMotion = LocalTactileReducedMotion.current || motion.reducedMotion
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val scope = rememberCoroutineScope()
    val selectedIndex = options.indexOf(selectedOption).coerceAtLeast(0)

    val currentOptions by rememberUpdatedState(options)
    val currentSelectedOption by rememberUpdatedState(selectedOption)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentPagesConfig by rememberUpdatedState(pagesConfig)
    val currentReducedMotion by rememberUpdatedState(reducedMotion)

    val outerShape = if (compactRectangular) AppTheme.shapes.subCard else AppTheme.shapes.pill
    val innerShape = if (compactRectangular) AppTheme.shapes.segment else AppTheme.shapes.pill
    val padding = 3.dp
    val height = if (compactRectangular) 38.dp else 40.dp

    val lensIndex = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex, isDragging, currentPagesConfig, currentReducedMotion) {
        if (!isDragging) {
            lensIndex.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = currentPagesConfig.navLensSpring.toComposeSpec(currentReducedMotion),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(outerShape)
            .background(colors.bgSurface1, outerShape)
            .border(1.dp, colors.borderHairline, outerShape)
            .padding(padding),
    ) {
        val segmentWidth = maxWidth / options.size
        val segmentWidthPx = with(LocalDensity.current) { segmentWidth.toPx() }

        // Gliding active lens positioned in Layout/Draw phase via graphicsLayer
        Box(
            modifier = Modifier
                .width(segmentWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    val idx = lensIndex.value
                    translationX = idx * segmentWidthPx
                    if (!motion.reducedMotion) {
                        val frac = idx - floor(idx)
                        val transitStretch = (1f - abs(2f * frac - 1f)).coerceIn(0f, 1f)
                        val dragBoost = if (isDragging) 0.04f else 0f
                        scaleX = 1f + dragBoost + transitStretch * 0.04f
                    }
                }
                .clip(innerShape)
                .background(colors.bgSurface2, innerShape)
                .border(1.dp, colors.borderOutline, innerShape),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .pointerInput(options.size, segmentWidthPx) {
                    var lastCrossedIndex = selectedIndex
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isDragging = true
                            lastCrossedIndex = lensIndex.value
                                .roundToInt()
                                .coerceIn(0, currentOptions.lastIndex)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            if (segmentWidthPx > 0f) {
                                val next = (lensIndex.value + dragAmount / segmentWidthPx)
                                    .coerceIn(0f, currentOptions.lastIndex.toFloat())
                                scope.launch { lensIndex.snapTo(next) }
                                val nearest = next.roundToInt().coerceIn(0, currentOptions.lastIndex)
                                if (nearest != lastCrossedIndex) {
                                    lastCrossedIndex = nearest
                                    performTactileOrLegacyHaptic(
                                        tactileHaptics,
                                        legacyHaptics,
                                        currentPagesConfig.tabChangeHaptic,
                                    )
                                }
                            }
                        },
                        onDragEnd = {
                            val targetIndex = lensIndex.value
                                .roundToInt()
                                .coerceIn(0, currentOptions.lastIndex)
                            val targetOption = currentOptions[targetIndex]
                            if (targetOption != currentSelectedOption) {
                                currentOnSelect(targetOption)
                            }
                            scope.launch {
                                lensIndex.animateTo(
                                    targetValue = targetIndex.toFloat(),
                                    animationSpec = currentPagesConfig.navLensSpring.toComposeSpec(currentReducedMotion),
                                )
                                isDragging = false
                            }
                        },
                        onDragCancel = {
                            val fallbackIndex = currentOptions.indexOf(currentSelectedOption).coerceAtLeast(0)
                            scope.launch {
                                lensIndex.animateTo(
                                    targetValue = fallbackIndex.toFloat(),
                                    animationSpec = currentPagesConfig.navLensSpring.toComposeSpec(currentReducedMotion),
                                )
                                isDragging = false
                            }
                        },
                    )
                },
        ) {
            options.forEach { option ->
                val isSelected = option == selectedOption
                val interactionSource = remember(option) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(innerShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (!isSelected) {
                                    performTactileOrLegacyHaptic(
                                        tactileHaptics,
                                        legacyHaptics,
                                        pagesConfig.tabChangeHaptic,
                                    )
                                }
                                onSelect(option)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = labelFor(option),
                        style = AppTheme.typography.labelMd.copy(
                            color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Magnetic spring-physics sliding toggle using [AppMotionScheme.spatialFast] (ζ=0.60, k=800).
 * Supports both instant tap toggling and 1:1 horizontal finger-drag scrubbing with magnetic
 * pill stretch read strictly inside [graphicsLayer].
 * Provides full [Role.Switch] toggleable semantics, 48dp minimum touch target, and crisp click haptics.
 */
@Composable
fun TuduSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val buttonsConfig = LocalTuduAnimationEngine.current.buttons
    val reducedMotion = LocalTactileReducedMotion.current || motion.reducedMotion
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val currentButtonsConfig by rememberUpdatedState(buttonsConfig)
    val currentReducedMotion by rememberUpdatedState(reducedMotion)

    val thumbProgress = remember { Animatable(if (checked) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(checked, isDragging, currentButtonsConfig, currentReducedMotion) {
        if (!isDragging) {
            thumbProgress.animateTo(
                targetValue = if (checked) 1f else 0f,
                animationSpec = currentButtonsConfig.releaseSpring.toComposeSpec(currentReducedMotion),
            )
        }
    }

    val pressStretchState = animateFloatAsState(
        targetValue = if ((isPressed || isDragging) && enabled) 1f else 0f,
        animationSpec = buttonsConfig.releaseSpring.toComposeSpec(reducedMotion),
        label = "switchThumbPressStretch",
    )

    val density = LocalDensity.current
    val trackWidth = 48.dp
    val trackHeight = 28.dp
    val trackPadding = 3.dp
    val thumbDiameter = 22.dp
    val travelPx = with(density) { (trackWidth - trackPadding * 2 - thumbDiameter).toPx() }

    val visualChecked = if (isDragging) thumbProgress.value >= 0.5f else checked

    val dragMod = if (enabled) {
        Modifier.pointerInput(travelPx) {
            var didDrag = false
            detectHorizontalDragGestures(
                onDragStart = {
                    isDragging = true
                    didDrag = false
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    didDrag = true
                    if (travelPx > 0f) {
                        val next = (thumbProgress.value + dragAmount / travelPx).coerceIn(0f, 1f)
                        scope.launch { thumbProgress.snapTo(next) }
                    }
                },
                onDragEnd = {
                    val targetChecked = thumbProgress.value >= 0.5f
                    if (targetChecked != currentChecked) {
                        performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.DETENT_TICK)
                        currentOnCheckedChange(targetChecked)
                    } else if (didDrag) {
                        performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.DETENT_TICK)
                    }
                    scope.launch {
                        thumbProgress.animateTo(
                            targetValue = if (targetChecked) 1f else 0f,
                            animationSpec = currentButtonsConfig.releaseSpring.toComposeSpec(currentReducedMotion),
                        )
                        isDragging = false
                    }
                },
                onDragCancel = {
                    scope.launch {
                        thumbProgress.animateTo(
                            targetValue = if (currentChecked) 1f else 0f,
                            animationSpec = currentButtonsConfig.releaseSpring.toComposeSpec(currentReducedMotion),
                        )
                        isDragging = false
                    }
                },
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = AppTheme.spacing.minTouchTarget, minHeight = AppTheme.spacing.minTouchTarget)
            .then(dragMod)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { next ->
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.DETENT_TICK)
                    onCheckedChange(next)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                .clip(CircleShape)
                .background(
                    if (visualChecked) colors.primaryAction else colors.bgSurface2,
                    CircleShape,
                )
                .border(
                    1.dp,
                    if (visualChecked) colors.primaryAction else colors.borderOutline,
                    CircleShape,
                )
                .padding(trackPadding),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(thumbDiameter)
                    .graphicsLayer {
                        val p = thumbProgress.value
                        val clampedP = p.coerceIn(0f, 1f)
                        translationX = p * travelPx
                        if (!motion.reducedMotion) {
                            val transitStretch = (1f - abs(2f * clampedP - 1f)).coerceIn(0f, 1f)
                            val stretch = maxOf(pressStretchState.value, transitStretch * 0.7f)
                            transformOrigin = TransformOrigin(clampedP, 0.5f)
                            scaleX = 1f + stretch * 0.22f
                            scaleY = 1f - stretch * 0.06f
                        }
                    }
                    .clip(CircleShape)
                    .background(
                        if (visualChecked) colors.onPrimaryAction else colors.textMuted,
                        CircleShape,
                    ),
            )
        }
    }
}

/**
 * Pure Compose Foundation continuous or stepped numeric slider with G² continuous track,
 * tactile thumb scale physics, 30ms debounced [HapticToken.SCRUB_MICRO] ticks via
 * [LocalTactileHaptics], and full accessibility semantics. Zero Material 3 dependency.
 */
@Composable
fun TuduSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    label: String? = null,
    valueText: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val buttonsConfig = LocalTuduAnimationEngine.current.buttons
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current

    val startMark = remember { TimeSource.Monotonic.markNow() }
    val scrubDebounceGate = remember(startMark) {
        HapticDebounceGate(clockMs = { startMark.elapsedNow().inWholeMilliseconds })
    }

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0f)
    val clampedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val valueFraction = if (span > 0f) {
        ((clampedValue - valueRange.start) / span).coerceIn(0f, 1f)
    } else {
        0f
    }

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)
    val currentTactileHaptics by rememberUpdatedState(tactileHaptics)
    val currentLegacyHaptics by rememberUpdatedState(legacyHaptics)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(valueFraction) }
    var lastStepIndex by remember(steps, valueRange) { mutableIntStateOf(-1) }

    val displayFraction = if (isDragging) dragFraction else valueFraction
    val thumbScaleState = animateFloatAsState(
        targetValue = if (isDragging && enabled) 1.14f else 1f,
        animationSpec = buttonsConfig.releaseSpring.toComposeSpec(reducedMotion),
        label = "sliderThumbScale",
    )

    fun fractionToSnappedValue(rawFraction: Float): Pair<Float, Float> {
        val clamped = rawFraction.coerceIn(0f, 1f)
        val snappedFraction = if (currentSteps > 0) {
            val segments = currentSteps + 1
            round(clamped * segments) / segments
        } else {
            clamped
        }
        val rangeSpan = currentValueRange.endInclusive - currentValueRange.start
        val snappedValue = (currentValueRange.start + snappedFraction * rangeSpan)
            .coerceIn(currentValueRange.start, currentValueRange.endInclusive)
        return snappedFraction to snappedValue
    }

    fun emitSliderHaptic(snappedFraction: Float) {
        if (currentSteps > 0) {
            val stepIdx = (snappedFraction * (currentSteps + 1)).roundToInt()
            if (lastStepIndex != -1 && stepIdx != lastStepIndex) {
                performTactileOrLegacyHaptic(currentTactileHaptics, currentLegacyHaptics, HapticToken.DETENT_TICK)
            }
            lastStepIndex = stepIdx
        } else if (scrubDebounceGate.shouldEmit(HapticToken.SCRUB_MICRO)) {
            performTactileOrLegacyHaptic(currentTactileHaptics, currentLegacyHaptics, HapticToken.SCRUB_MICRO)
        }
    }

    val trackHeight = 6.dp
    val thumbDiameter = 22.dp
    val trackShape = ContinuousSquircleShape(3.dp)
    val thumbShape = ContinuousSquircleShape(11.dp)

    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null || valueText != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (label != null) {
                    BasicText(
                        text = label,
                        style = AppTheme.typography.labelLg.copy(
                            color = if (enabled) colors.textPrimary else colors.textMuted,
                        ),
                    )
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                if (valueText != null) {
                    BasicText(
                        text = valueText,
                        style = AppTheme.typography.labelLg.tabular().copy(
                            color = if (enabled) colors.textSecondary else colors.textMuted,
                        ),
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
                .semantics(mergeDescendants = true) {
                    if (label != null) {
                        contentDescription = if (valueText != null) "$label: $valueText" else label
                    }
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = clampedValue,
                        range = valueRange,
                        steps = steps,
                    )
                    if (enabled) {
                        setProgress { target ->
                            val targetClamped = target.coerceIn(valueRange.start, valueRange.endInclusive)
                            val targetFrac = if (span > 0f) (targetClamped - valueRange.start) / span else 0f
                            val (_, snapped) = fractionToSnappedValue(targetFrac)
                            if (snapped != clampedValue) {
                                currentOnValueChange(snapped)
                                currentOnValueChangeFinished?.invoke()
                                true
                            } else {
                                false
                            }
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val density = LocalDensity.current
            val thumbPx = with(density) { thumbDiameter.toPx() }
            val totalWidthPx = with(density) { maxWidth.toPx() }
            val travelPx = (totalWidthPx - thumbPx).coerceAtLeast(1f)

            val tapMod = if (enabled) {
                Modifier.pointerInput(travelPx, thumbPx, valueRange, steps) {
                    detectTapGestures { offset ->
                        val rawFrac = ((offset.x - thumbPx / 2f) / travelPx).coerceIn(0f, 1f)
                        val (snappedFrac, snappedVal) = fractionToSnappedValue(rawFrac)
                        dragFraction = snappedFrac
                        performTactileOrLegacyHaptic(
                            currentTactileHaptics,
                            currentLegacyHaptics,
                            HapticToken.DETENT_TICK,
                        )
                        currentOnValueChange(snappedVal)
                        currentOnValueChangeFinished?.invoke()
                    }
                }
            } else {
                Modifier
            }

            val dragMod = if (enabled) {
                Modifier.pointerInput(travelPx, thumbPx, valueRange, steps) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val rawFrac = ((startOffset.x - thumbPx / 2f) / travelPx).coerceIn(0f, 1f)
                            val (snappedFrac, snappedVal) = fractionToSnappedValue(rawFrac)
                            dragFraction = snappedFrac
                            lastStepIndex = if (currentSteps > 0) {
                                (snappedFrac * (currentSteps + 1)).roundToInt()
                            } else {
                                -1
                            }
                            performTactileOrLegacyHaptic(
                                currentTactileHaptics,
                                currentLegacyHaptics,
                                HapticToken.PRESS_GLASS,
                            )
                            currentOnValueChange(snappedVal)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val rawFrac = ((change.position.x - thumbPx / 2f) / travelPx).coerceIn(0f, 1f)
                            val (snappedFrac, snappedVal) = fractionToSnappedValue(rawFrac)
                            if (snappedFrac != dragFraction) {
                                dragFraction = snappedFrac
                                emitSliderHaptic(snappedFrac)
                                currentOnValueChange(snappedVal)
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            lastStepIndex = -1
                            currentOnValueChangeFinished?.invoke()
                        },
                        onDragCancel = {
                            isDragging = false
                            lastStepIndex = -1
                            currentOnValueChangeFinished?.invoke()
                        },
                    )
                }
            } else {
                Modifier
            }

            val activeTrackColor = if (enabled) colors.primaryAction else colors.bgSurface3
            val inactiveTrackColor = if (enabled) colors.bgSurface3 else colors.bgSurface2
            val activeTickColor = colors.onPrimaryAction.copy(alpha = 0.55f)
            val inactiveTickColor = colors.textMuted.copy(alpha = 0.55f)
            val thumbFillColor = if (enabled) colors.primaryAction else colors.textMuted

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AppTheme.spacing.minTouchTarget)
                    .then(tapMod)
                    .then(dragMod),
                contentAlignment = Alignment.CenterStart,
            ) {
                // G² continuous track + active fill + optional step ticks
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = thumbDiameter / 2)
                        .height(trackHeight)
                        .clip(trackShape)
                        .background(inactiveTrackColor, trackShape)
                        .drawBehind {
                            val activeW = (size.width * displayFraction).coerceIn(0f, size.width)
                            if (activeW > 0f) {
                                drawRoundRect(
                                    color = activeTrackColor,
                                    topLeft = Offset.Zero,
                                    size = Size(activeW, size.height),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                )
                            }
                            if (steps > 0) {
                                val segments = steps + 1
                                val tickRadius = 1.5.dp.toPx()
                                for (i in 1 until segments) {
                                    val frac = i.toFloat() / segments.toFloat()
                                    val cx = size.width * frac
                                    drawCircle(
                                        color = if (frac <= displayFraction) activeTickColor else inactiveTickColor,
                                        radius = tickRadius,
                                        center = Offset(cx, size.height / 2f),
                                    )
                                }
                            }
                        },
                )

                // Tactile thumb positioned strictly in Draw/Layout phase via graphicsLayer
                Box(
                    modifier = Modifier
                        .size(thumbDiameter)
                        .graphicsLayer {
                            translationX = displayFraction * travelPx
                            val s = thumbScaleState.value
                            scaleX = s
                            scaleY = s
                        }
                        .clip(thumbShape)
                        .background(thumbFillColor, thumbShape)
                        .border(1.dp, colors.borderOutline, thumbShape),
                )
            }
        }
    }
}

@Composable
fun TuduTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    tabularNumerals: Boolean = false,
    shape: Shape = AppTheme.shapes.subCard,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    var focused by remember { mutableStateOf(false) }
    val borderColor = if (focused) colors.primaryAction else colors.borderOutline
    val baseTextStyle = if (tabularNumerals) {
        AppTheme.typography.bodyMd.tabular()
    } else {
        AppTheme.typography.bodyMd
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clip(shape)
            .background(colors.bgSurface1, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                BasicText(
                    text = placeholder,
                    style = baseTextStyle.copy(color = colors.textMuted),
                    maxLines = maxLines,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = maxLines,
                textStyle = baseTextStyle.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Universal dropdown selector backed by a translucent tinted popup menu styled to [AppTheme.colors]
 * with a crisp 1dp lighter outer outline and phase-deferred chevron rotation (0° <-> 180°).
 * Displays [noneLabel] (`"None"`) whenever [selected] is null.
 */
@Composable
fun <T> TuduDropdown(
    selected: T?,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
    prefixLabel: String? = null,
    noneLabel: String = "None",
    allowNone: Boolean = false,
    leadingGlyph: TuduIconGlyph? = null,
    size: TuduPillSize = TuduPillSize.MD,
    variant: TuduPillVariant = TuduPillVariant.GLASS,
    openUpward: Boolean = false,
    fillWidth: Boolean = false,
    popoverWidth: Dp = 224.dp,
    enabled: Boolean = true,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val selectedText = selected?.let(optionLabel) ?: noneLabel
    TuduDropdownInternal(
        selectedText = selectedText,
        selected = selected,
        options = options,
        optionLabel = optionLabel,
        onSelectOption = { onSelect(it) },
        onSelectNone = { onSelect(null) },
        modifier = modifier,
        prefixLabel = prefixLabel,
        noneLabel = noneLabel,
        allowNone = allowNone,
        leadingGlyph = leadingGlyph,
        size = size,
        variant = variant,
        openUpward = openUpward,
        fillWidth = fillWidth,
        popoverWidth = popoverWidth,
        enabled = enabled,
        footerContent = footerContent,
    )
}

/**
 * Dropdown pill preserving existing call-site compatibility while supporting [selected],
 * [prefixLabel], [noneLabel], and [allowNone].
 */
@Composable
fun <T> TuduDropdownPill(
    label: String? = null,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    selected: T? = null,
    prefixLabel: String? = null,
    noneLabel: String = "None",
    allowNone: Boolean = false,
    onClearSelection: (() -> Unit)? = null,
    leadingGlyph: TuduIconGlyph? = null,
    size: TuduPillSize = TuduPillSize.MD,
    variant: TuduPillVariant = TuduPillVariant.GLASS,
    openUpward: Boolean = false,
    fillWidth: Boolean = false,
    popoverWidth: Dp = 224.dp,
    enabled: Boolean = true,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val selectedText = when {
        !label.isNullOrBlank() -> label
        selected != null -> optionLabel(selected)
        else -> noneLabel
    }
    TuduDropdownInternal(
        selectedText = selectedText,
        selected = selected,
        options = options,
        optionLabel = optionLabel,
        onSelectOption = onSelect,
        onSelectNone = { onClearSelection?.invoke() },
        modifier = modifier,
        prefixLabel = prefixLabel,
        noneLabel = noneLabel,
        allowNone = allowNone,
        leadingGlyph = leadingGlyph,
        size = size,
        variant = variant,
        openUpward = openUpward,
        fillWidth = fillWidth,
        popoverWidth = popoverWidth,
        enabled = enabled,
        footerContent = footerContent,
    )
}

@Composable
private fun <T> TuduDropdownInternal(
    selectedText: String,
    selected: T?,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelectOption: (T) -> Unit,
    onSelectNone: () -> Unit,
    modifier: Modifier,
    prefixLabel: String?,
    noneLabel: String,
    allowNone: Boolean,
    leadingGlyph: TuduIconGlyph?,
    size: TuduPillSize,
    variant: TuduPillVariant,
    openUpward: Boolean,
    fillWidth: Boolean,
    popoverWidth: Dp,
    enabled: Boolean,
    footerContent: (@Composable ColumnScope.() -> Unit)?,
) {
    val colors = AppTheme.colors
    val popupsConfig = LocalTuduAnimationEngine.current.popups
    val reducedMotion = LocalTactileReducedMotion.current
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    var expanded by remember { mutableStateOf(false) }
    val anchorHolder = rememberAnchorBoundsHolder()
    var openAnchorBounds by remember { mutableStateOf(Rect.Zero) }

    val chevronRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = popupsConfig.enterSpatialSpring.toComposeSpec(reducedMotion),
        label = "dropdownChevron",
    )

    Box(
        modifier = modifier.trackAnchorBounds(anchorHolder),
    ) {
        TuduPillCore(
            onClick = {
                val next = !expanded
                if (next) {
                    openAnchorBounds = anchorHolder.resolveBoundsInRoot()
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, popupsConfig.openHaptic)
                }
                expanded = next
            },
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            size = size,
            variant = variant,
            leadingGlyph = leadingGlyph,
            leadingDotColor = null,
            trailingGlyph = TuduIconGlyph.CHEVRON_DOWN,
            trailingGlyphRotation = { chevronRotationState.value },
            label = selectedText,
            prefixLabel = prefixLabel,
            containerColor = null,
            contentColor = null,
            outlineColor = null,
            badgeDot = false,
            badgeColor = null,
            animationPreset = PillAnimationPreset.SETTLE,
            enableHaptics = true,
            enabled = enabled,
            selected = expanded,
            contentDescription = null,
            role = Role.DropdownList,
            spreadContent = fillWidth,
        )

        if (expanded) {
            val menuContent: @Composable () -> Unit = {
                val currentClarity = LocalGlassClarity.current
                val popoverClarity = if (currentClarity == GlassClarity.REGULAR) {
                    GlassClarity.TINTED
                } else {
                    currentClarity
                }
                CompositionLocalProvider(LocalGlassClarity provides popoverClarity) {
                    ProvideConcentricContainerRadius(TactileTokens.RadiusDp.popover.dp) {
                        TuduFrostedGlassSurface(
                            modifier = Modifier
                                .width(popoverWidth)
                                .heightIn(max = 280.dp),
                            shape = AppTheme.shapes.popover,
                            baseColor = colors.glassDockBase,
                            rimColor = colors.borderOutline,
                            blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                            cornerRadius = TactileTokens.RadiusDp.popover.dp,
                            contentAlignment = Alignment.TopStart,
                        ) {
                            val dropdownScrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .curvedScrollEdgeFade(
                                        scrollState = dropdownScrollState,
                                        topFade = 20.dp,
                                        bottomFade = 20.dp,
                                        topRamp = 10.dp,
                                        bottomRamp = 10.dp,
                                        edgeBlurRadius = 5.dp,
                                    )
                                    .verticalScroll(dropdownScrollState)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (allowNone) {
                                    DropdownMenuRow(
                                        text = noneLabel,
                                        isSelected = selected == null,
                                        onClick = {
                                            performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.DETENT_TICK)
                                            expanded = false
                                            onSelectNone()
                                        },
                                    )
                                }
                                options.forEach { option ->
                                    DropdownMenuRow(
                                        text = optionLabel(option),
                                        isSelected = selected != null && option == selected,
                                        onClick = {
                                            performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, HapticToken.DETENT_TICK)
                                            expanded = false
                                            onSelectOption(option)
                                        },
                                    )
                                }
                                if (footerContent != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp, horizontal = 6.dp)
                                            .height(1.dp)
                                            .background(colors.borderHairline),
                                    )
                                    footerContent()
                                }
                            }
                        }
                    }
                }
            }

            if (LocalTuduModalOverlayHost.current != null && openAnchorBounds != Rect.Zero) {
                TuduAnchoredDropdownOverlay(
                    anchorBoundsInRoot = openAnchorBounds,
                    onDismissRequest = { expanded = false },
                    content = menuContent,
                )
            } else {
                val offsetY = with(LocalDensity.current) {
                    if (openUpward) (-56).dp.roundToPx() else 52.dp.roundToPx()
                }
                Popup(
                    alignment = if (openUpward) Alignment.BottomStart else Alignment.TopStart,
                    offset = IntOffset(0, offsetY),
                    onDismissRequest = { expanded = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    menuContent()
                }
            }
        }
    }
}

@Composable
private fun DropdownMenuRow(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember(text) { MutableInteractionSource() }
    val rowShape = rememberConcentricShape(padding = 6.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
            .clip(rowShape)
            .then(
                if (isSelected) {
                    Modifier.background(colors.bgSurface3.copy(alpha = 0.72f), rowShape)
                } else {
                    Modifier
                },
            )
            .pillMotionFeedback(
                interactionSource = interactionSource,
                preset = PillAnimationPreset.SETTLE,
                shape = rowShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = text,
            style = AppTheme.typography.bodyMd.tabular().copy(
                color = if (isSelected) colors.textPrimary else colors.textSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isSelected) {
            Spacer(modifier = Modifier.width(8.dp))
            TuduIcon(
                glyph = TuduIconGlyph.CHECK,
                tint = colors.textPrimary,
                size = 15.dp,
            )
        }
    }
}

/**
 * Small circular [TuduPillSize.SM] `?` trigger that toggles a clean translucent explanation
 * popover beside section headers.
 */
@Composable
fun TuduHelpPopover(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    popoverWidth: Dp = 264.dp,
    contentDescription: String = "Help: $title",
) {
    val colors = AppTheme.colors
    val popupsConfig = LocalTuduAnimationEngine.current.popups
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    var expanded by remember { mutableStateOf(false) }
    val anchorHolder = rememberAnchorBoundsHolder()
    var openAnchorBounds by remember { mutableStateOf(Rect.Zero) }

    Box(
        modifier = modifier.trackAnchorBounds(anchorHolder),
    ) {
        TuduPill(
            onClick = {
                val next = !expanded
                if (next) {
                    openAnchorBounds = anchorHolder.resolveBoundsInRoot()
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, popupsConfig.openHaptic)
                }
                expanded = next
            },
            size = TuduPillSize.SM,
            variant = TuduPillVariant.GLASS,
            leadingGlyph = TuduIconGlyph.HELP_QUESTION,
            animationPreset = PillAnimationPreset.POP,
            selected = expanded,
            contentDescription = contentDescription,
        )

        if (expanded) {
            val popoverContent: @Composable () -> Unit = {
                ProvideConcentricContainerRadius(TactileTokens.RadiusDp.popover.dp) {
                    Column(
                        modifier = Modifier
                            .width(popoverWidth)
                            .liquidGlassSurface(
                                shape = AppTheme.shapes.popover,
                                baseColor = colors.bgSurface1.copy(alpha = 0.90f),
                                rimColor = colors.borderOutline,
                                blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                                cornerRadius = TactileTokens.RadiusDp.popover.dp,
                            )
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(
                                text = title,
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TuduPill(
                                onClick = { expanded = false },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.GHOST,
                                leadingGlyph = TuduIconGlyph.CLOSE,
                                animationPreset = PillAnimationPreset.SETTLE,
                                contentDescription = "Close help",
                            )
                        }
                        BasicText(
                            text = body,
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        )
                    }
                }
            }

            if (LocalTuduModalOverlayHost.current != null && openAnchorBounds != Rect.Zero) {
                TuduAnchoredDropdownOverlay(
                    anchorBoundsInRoot = openAnchorBounds,
                    onDismissRequest = { expanded = false },
                    content = popoverContent,
                )
            } else {
                val offsetY = with(LocalDensity.current) { 50.dp.roundToPx() }
                Popup(
                    alignment = Alignment.TopEnd,
                    offset = IntOffset(0, offsetY),
                    onDismissRequest = { expanded = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    popoverContent()
                }
            }
        }
    }
}

/**
 * Universal double-pill selector paired with a zero-recomposition frosted glass anchored dropdown
 * ([TuduAnchoredDropdownOverlay] + [rememberAnchorBoundsHolder] + [curvedScrollEdgeFade]).
 * Replaces ad-hoc composer dropdown boilerplate across Tasks and Spend.
 */
@Composable
fun <T> TuduDoublePillDropdown(
    label: String,
    selected: T,
    options: List<T>,
    valueLabel: (T) -> String,
    optionLabel: (T) -> String = valueLabel,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    valueContainerColor: Color? = null,
    valueContentColor: Color? = null,
    valueOutlineColor: Color? = null,
    optionTextColor: @Composable (option: T, selected: Boolean) -> Color = { _, isSel ->
        if (isSel) AppTheme.colors.textPrimary else AppTheme.colors.textSecondary
    },
    checkTint: Color = AppTheme.colors.textPrimary,
    popoverWidth: Dp = 200.dp,
    maxMenuHeight: Dp = 240.dp,
    enabled: Boolean = true,
) {
    val colors = AppTheme.colors
    val popupsConfig = LocalTuduAnimationEngine.current.popups
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    var expanded by remember { mutableStateOf(false) }
    val anchorHolder = rememberAnchorBoundsHolder()
    var openAnchorBounds by remember { mutableStateOf(Rect.Zero) }

    Box(
        modifier = modifier.trackAnchorBounds(anchorHolder),
    ) {
        TuduDoublePillSelector(
            label = label,
            value = valueLabel(selected),
            onClick = {
                val next = !expanded
                if (next) {
                    openAnchorBounds = anchorHolder.resolveBoundsInRoot()
                    performTactileOrLegacyHaptic(tactileHaptics, legacyHaptics, popupsConfig.openHaptic)
                }
                expanded = next
            },
            isCycle = false,
            valueContainerColor = valueContainerColor,
            valueContentColor = valueContentColor,
            valueOutlineColor = valueOutlineColor,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )

        if (expanded && openAnchorBounds != Rect.Zero) {
            TuduAnchoredDropdownOverlay(
                anchorBoundsInRoot = openAnchorBounds,
                onDismissRequest = { expanded = false },
            ) {
                val currentClarity = LocalGlassClarity.current
                val popoverClarity = if (currentClarity == GlassClarity.REGULAR) {
                    GlassClarity.TINTED
                } else {
                    currentClarity
                }
                CompositionLocalProvider(LocalGlassClarity provides popoverClarity) {
                    ProvideConcentricContainerRadius(TactileTokens.RadiusDp.popover.dp) {
                        TuduFrostedGlassSurface(
                            modifier = Modifier
                                .width(popoverWidth)
                                .heightIn(max = maxMenuHeight),
                            shape = AppTheme.shapes.popover,
                            baseColor = colors.glassDockBase,
                            rimColor = colors.borderOutline,
                            blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                            cornerRadius = TactileTokens.RadiusDp.popover.dp,
                            contentAlignment = Alignment.TopStart,
                        ) {
                            val menuScrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .curvedScrollEdgeFade(
                                        scrollState = menuScrollState,
                                        topFade = 20.dp,
                                        bottomFade = 20.dp,
                                        topRamp = 10.dp,
                                        bottomRamp = 10.dp,
                                        edgeBlurRadius = 4.dp,
                                    )
                                    .verticalScroll(menuScrollState)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                options.forEach { option ->
                                    val isSelected = option == selected
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 42.dp)
                                            .clip(AppTheme.shapes.subCard)
                                            .background(
                                                if (isSelected) colors.bgSurface3 else Color.Transparent,
                                                AppTheme.shapes.subCard,
                                            )
                                            .clickable(role = Role.Button) {
                                                performTactileOrLegacyHaptic(
                                                    tactileHaptics,
                                                    legacyHaptics,
                                                    HapticToken.DETENT_TICK,
                                                )
                                                expanded = false
                                                onSelect(option)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(
                                            text = optionLabel(option),
                                            style = AppTheme.typography.bodyMd.copy(
                                                color = optionTextColor(option, isSelected),
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isSelected) {
                                            TuduIcon(
                                                glyph = TuduIconGlyph.CHECK,
                                                tint = checkTint,
                                                size = 14.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Double-pill selector: outer [CircleShape] housing with 1dp [AppColors.borderOutline], left label
 * (`labelLg`), and nested inner outlined value pill (`bgSurface2` + 1dp `borderOutline`, or
 * optional semantic container/accent pair) with chevron (`CHEVRON_DOWN` for dropdowns or
 * `CHEVRONS_UP_DOWN` for direct cycling).
 */
@Composable
fun TuduDoublePillSelector(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCycle: Boolean = false,
    valueContainerColor: Color? = null,
    valueContentColor: Color? = null,
    valueOutlineColor: Color? = null,
    enabled: Boolean = true,
    contentDescription: String? = "$label: $value",
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val visualHeight = 38.dp
    val minTouch = AppTheme.spacing.minTouchTarget
    val apronV = ((minTouch - visualHeight) / 2).coerceAtLeast(0.dp)

    val resolvedInnerBg = valueContainerColor ?: colors.bgSurface2
    val resolvedInnerFg = if (enabled) (valueContentColor ?: colors.textPrimary) else colors.textMuted
    val resolvedInnerOutline = valueOutlineColor ?: colors.borderOutline
    val chevronGlyph = if (isCycle) TuduIconGlyph.CHEVRONS_UP_DOWN else TuduIconGlyph.CHEVRON_DOWN

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = minTouch)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = if (isCycle) Role.Button else Role.DropdownList,
                onClick = {
                    haptics.lightTick()
                    onClick()
                },
            )
            .padding(vertical = apronV),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(visualHeight)
                .pillMotionFeedback(
                    interactionSource = interactionSource,
                    preset = if (isCycle) PillAnimationPreset.BOUNCE else PillAnimationPreset.SETTLE,
                    enabled = enabled,
                    shape = CircleShape,
                )
                .clip(CircleShape)
                .background(colors.bgSurface1, CircleShape)
                .border(1.dp, colors.borderOutline, CircleShape)
                .padding(start = 10.dp, end = 3.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = label,
                style = AppTheme.typography.labelMd.copy(
                    color = if (enabled) colors.textPrimary else colors.textMuted,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(end = 4.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(resolvedInnerBg, CircleShape)
                    .border(1.dp, resolvedInnerOutline, CircleShape)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BasicText(
                    text = value,
                    style = AppTheme.typography.labelMd.copy(color = resolvedInnerFg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TuduIcon(
                    glyph = chevronGlyph,
                    tint = if (valueContentColor != null) resolvedInnerFg else colors.textSecondary,
                    size = 13.dp,
                )
            }
        }
    }
}

/**
 * Grouped settings/menu card container adapting to [MenuDensityStyle]:
 * - [MenuDensityStyle.GROUPED_CARDS]: 20dp matte card (`bgSurface1`) with 1dp `borderHairline`.
 * - [MenuDensityStyle.COMPACT_LIST]: tighter 14dp container with compact row rhythm.
 * - [MenuDensityStyle.MINIMAL]: flat borderless typographic grouping.
 */
@Composable
fun TuduGroupedCard(
    modifier: Modifier = Modifier,
    densityStyle: MenuDensityStyle = MenuDensityStyle.GROUPED_CARDS,
    sectionTitle: String? = null,
    shape: Shape? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (densityStyle == MenuDensityStyle.COMPACT_LIST) 6.dp else 8.dp),
    ) {
        if (sectionTitle != null) {
            BasicText(
                text = sectionTitle,
                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        val containerMod = when (densityStyle) {
            MenuDensityStyle.GROUPED_CARDS -> Modifier
                .fillMaxWidth()
                .matteSurface(
                    shape = shape ?: AppTheme.shapes.card,
                    containerColor = colors.bgSurface1,
                    borderColor = colors.borderHairline,
                )
            MenuDensityStyle.COMPACT_LIST -> Modifier
                .fillMaxWidth()
                .matteSurface(
                    shape = shape ?: AppTheme.shapes.subRow,
                    containerColor = colors.bgSurface1,
                    borderColor = colors.borderHairline,
                )
            MenuDensityStyle.MINIMAL -> Modifier.fillMaxWidth()
        }
        Column(
            modifier = containerMod,
            content = content,
        )
    }
}

/**
 * Settings / menu row designed to sit inside [TuduGroupedCard] across all 3 [MenuDensityStyle] modes.
 * Supports leading icon, title, optional subtitle, top hairline divider, tap action, and trailing slot
 * (switch, cycle pill, badge, or chevron).
 */
@Composable
fun TuduSettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingGlyph: TuduIconGlyph? = null,
    densityStyle: MenuDensityStyle = MenuDensityStyle.GROUPED_CARDS,
    showTopDivider: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }

    val horizontalPad = when (densityStyle) {
        MenuDensityStyle.GROUPED_CARDS -> 16.dp
        MenuDensityStyle.COMPACT_LIST -> 14.dp
        MenuDensityStyle.MINIMAL -> 4.dp
    }
    val verticalPad = when (densityStyle) {
        MenuDensityStyle.GROUPED_CARDS -> 14.dp
        MenuDensityStyle.COMPACT_LIST -> 10.dp
        MenuDensityStyle.MINIMAL -> 10.dp
    }

    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = {
                haptics.lightTick()
                onClick()
            },
        )
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showTopDivider && densityStyle != MenuDensityStyle.MINIMAL) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.borderHairline),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
                .then(clickMod)
                .padding(horizontal = horizontalPad, vertical = verticalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingGlyph != null) {
                TuduIcon(
                    glyph = leadingGlyph,
                    tint = colors.textMuted,
                    size = 20.dp,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(
                    text = title,
                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null && densityStyle != MenuDensityStyle.COMPACT_LIST) {
                    BasicText(
                        text = subtitle,
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = trailing,
                )
            }
        }
    }
}

/**
 * Toggleable subtask pill row with indented `↳` connector (`SUBDIRECTORY_ARROW`) and [CircleShape]
 * pill body for task lists and detail view mode.
 */
@Composable
fun TuduSubtaskConnectorRow(
    text: String,
    completed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TuduIcon(
            glyph = TuduIconGlyph.SUBDIRECTORY_ARROW,
            tint = colors.textMuted,
            size = 16.dp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Checkbox,
                    onClick = {
                        haptics.crispClick()
                        onToggle()
                    },
                )
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .pillMotionFeedback(
                        interactionSource = interactionSource,
                        preset = PillAnimationPreset.SETTLE,
                        shape = CircleShape,
                    )
                    .clip(CircleShape)
                    .background(colors.bgSurface1, CircleShape)
                    .border(1.dp, colors.borderHairline, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(
                            if (completed) colors.sageContainer else Color.Transparent,
                            CircleShape,
                        )
                        .border(
                            1.dp,
                            if (completed) colors.sagePositive else colors.borderOutline,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (completed) {
                        TuduIcon(
                            glyph = TuduIconGlyph.CHECK,
                            tint = colors.sagePositive,
                            size = 12.dp,
                        )
                    }
                }
                BasicText(
                    text = text,
                    style = AppTheme.typography.bodySm.copy(
                        color = if (completed) colors.textMuted else colors.textPrimary,
                        textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Editable subtask pill row with indented `↳` connector (`SUBDIRECTORY_ARROW`), [CircleShape] text
 * input, and circular `×` remove action for task composers and editors.
 */
@Composable
fun TuduSubtaskConnectorRow(
    value: String,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Sub-task...",
) {
    val colors = AppTheme.colors
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TuduIcon(
            glyph = TuduIconGlyph.SUBDIRECTORY_ARROW,
            tint = colors.textMuted,
            size = 16.dp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 38.dp)
                .clip(CircleShape)
                .background(colors.bgSurface1, CircleShape)
                .border(
                    1.dp,
                    if (focused) colors.borderOutline else colors.borderHairline,
                    CircleShape,
                )
                .padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                BasicText(
                    text = placeholder,
                    style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = AppTheme.typography.bodySm.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        TuduPill(
            onClick = onRemove,
            size = TuduPillSize.SM,
            variant = TuduPillVariant.OUTLINED,
            leadingGlyph = TuduIconGlyph.CLOSE,
            outlineColor = colors.borderHairline,
            contentColor = colors.textMuted,
            animationPreset = PillAnimationPreset.SETTLE,
            contentDescription = "Remove sub-task",
        )
    }
}

/**
 * Isolated destructive full-pill action using institutional mauve-ash `alertContainer` fill,
 * `alertAccent` foreground, and 1dp `alertAccent` (40% alpha) outline.
 */
@Composable
fun TuduDestructivePill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingGlyph: TuduIconGlyph? = null,
    enabled: Boolean = true,
    fillWidth: Boolean = true,
) {
    val colors = AppTheme.colors
    TuduPill(
        onClick = onClick,
        modifier = modifier,
        size = TuduPillSize.LG,
        variant = TuduPillVariant.DANGER,
        leadingGlyph = leadingGlyph,
        label = label,
        containerColor = colors.alertContainer,
        contentColor = colors.alertAccent,
        fillWidth = fillWidth,
        outlineColor = colors.alertAccent.copy(alpha = 0.40f),
        animationPreset = PillAnimationPreset.SETTLE,
        enabled = enabled,
    )
}

/**
 * Compact wrapping chip row with uniform horizontal and vertical spacing.
 * Pair with `TuduPill(..., compactVerticalApron = true)` or [TuduTagChip] to avoid inflated
 * vertical touch-apron gaps across wrapped rows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TuduChipFlowRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 8.dp,
    verticalSpacing: Dp = 8.dp,
    content: @Composable FlowRowScope.() -> Unit,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

/**
 * Selectable context tag pill chip (`slateContainer`/`slateFocus` when active, `bgSurface2`/
 * `textSecondary` when idle) with an optional `+ Tag` trigger variant ([isAddTrigger]).
 */
@Composable
fun TuduTagChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isAddTrigger: Boolean = false,
    enabled: Boolean = true,
    compactVerticalApron: Boolean = true,
) {
    val colors = AppTheme.colors
    val containerColor = when {
        isAddTrigger -> colors.bgSurface1
        selected -> colors.slateContainer
        else -> colors.bgSurface2
    }
    val contentColor = when {
        isAddTrigger -> colors.textMuted
        selected -> colors.slateFocus
        else -> colors.textSecondary
    }
    val outlineColor = when {
        isAddTrigger -> colors.borderHairline
        selected -> colors.slateFocus.copy(alpha = 0.40f)
        else -> colors.borderHairline
    }

    TuduPill(
        onClick = onClick,
        modifier = modifier,
        size = TuduPillSize.SM,
        variant = TuduPillVariant.TONAL,
        leadingGlyph = if (isAddTrigger) TuduIconGlyph.PLUS else null,
        label = label,
        containerColor = containerColor,
        contentColor = contentColor,
        outlineColor = outlineColor,
        animationPreset = PillAnimationPreset.SETTLE,
        enabled = enabled,
        selected = selected,
        compactVerticalApron = compactVerticalApron,
    )
}

/**
 * Universal zero-Material-3 tactile pull-to-refresh container using [HyperbolicRubberBand]
 * resistance, [HapticToken.THRESHOLD_ARM] / [HapticToken.CONFIRM_CALM] feedback, and
 * draw-phase deferred [graphicsLayer] indicator motion.
 */
@Composable
fun TuduPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = AppTheme.colors
    val density = LocalDensity.current
    val tactileHaptics = LocalTactileHaptics.current
    val legacyHaptics = LocalTuduHaptics.current
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    val buttonsMotion = LocalTuduAnimationEngine.current.buttons
    val scope = rememberCoroutineScope()

    val triggerThresholdPx = with(density) { 76.dp.toPx() }
    val maxDragPx = with(density) { 180.dp.toPx() }
    val restingRefreshingPx = with(density) { 56.dp.toPx() }

    val pullOffset = remember { Animatable(0f) }
    var rawPullAccumulated by remember { mutableFloatStateOf(0f) }
    var armedHapticFired by remember { mutableStateOf(false) }

    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsRefreshing by rememberUpdatedState(isRefreshing)
    val currentTactileHaptics by rememberUpdatedState(tactileHaptics)
    val currentLegacyHaptics by rememberUpdatedState(legacyHaptics)

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            pullOffset.animateTo(
                targetValue = restingRefreshingPx,
                animationSpec = buttonsMotion.releaseSpring.toComposeSpec(reducedMotion),
            )
        } else {
            rawPullAccumulated = 0f
            armedHapticFired = false
            pullOffset.animateTo(
                targetValue = 0f,
                animationSpec = buttonsMotion.releaseSpring.toComposeSpec(reducedMotion),
            )
        }
    }

    val nestedScrollConnection = remember(triggerThresholdPx, maxDragPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!currentEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y < 0f && rawPullAccumulated > 0f && !currentIsRefreshing) {
                    val prev = rawPullAccumulated
                    rawPullAccumulated = (rawPullAccumulated + available.y).coerceAtLeast(0f)
                    val damped = HyperbolicRubberBand.clamp(rawPullAccumulated.toDouble(), maxDragPx.toDouble()).toFloat()
                    scope.launch { pullOffset.snapTo(damped) }
                    if (damped < triggerThresholdPx) {
                        armedHapticFired = false
                    }
                    return Offset(0f, rawPullAccumulated - prev)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!currentEnabled || currentIsRefreshing || source != NestedScrollSource.UserInput) {
                    return Offset.Zero
                }
                if (available.y > 0f) {
                    rawPullAccumulated = (rawPullAccumulated + available.y).coerceAtLeast(0f)
                    val damped = HyperbolicRubberBand.clamp(rawPullAccumulated.toDouble(), maxDragPx.toDouble()).toFloat()
                    scope.launch { pullOffset.snapTo(damped) }
                    if (damped >= triggerThresholdPx && !armedHapticFired) {
                        armedHapticFired = true
                        performTactileOrLegacyHaptic(
                            currentTactileHaptics,
                            currentLegacyHaptics,
                            HapticToken.THRESHOLD_ARM,
                        )
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!currentEnabled || currentIsRefreshing) return Velocity.Zero
                val currentDamped = pullOffset.value
                rawPullAccumulated = 0f
                if (currentDamped >= triggerThresholdPx) {
                    armedHapticFired = false
                    performTactileOrLegacyHaptic(
                        currentTactileHaptics,
                        currentLegacyHaptics,
                        HapticToken.CONFIRM_CALM,
                    )
                    currentOnRefresh()
                    pullOffset.animateTo(
                        targetValue = restingRefreshingPx,
                        animationSpec = buttonsMotion.releaseSpring.toComposeSpec(reducedMotion),
                    )
                } else if (currentDamped > 0f) {
                    armedHapticFired = false
                    pullOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = buttonsMotion.releaseSpring.toComposeSpec(reducedMotion),
                    )
                }
                return Velocity.Zero
            }
        }
    }

    val showIndicator by remember(isRefreshing) {
        derivedStateOf { isRefreshing || pullOffset.value > 2f }
    }
    val isReleaseArmed by remember(triggerThresholdPx) {
        derivedStateOf { pullOffset.value >= triggerThresholdPx }
    }

    Box(
        modifier = modifier.nestedScroll(nestedScrollConnection),
    ) {
        content()

        if (showIndicator) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp)
                    .graphicsLayer {
                        val y = pullOffset.value
                        val progress = (y / triggerThresholdPx).coerceIn(0f, 1.25f)
                        translationY = (y - restingRefreshingPx * 0.45f).coerceAtLeast(-24f)
                        alpha = if (isRefreshing) 1f else (y / (triggerThresholdPx * 0.6f)).coerceIn(0f, 1f)
                        val s = if (isRefreshing) 1f else (0.88f + 0.12f * progress.coerceAtMost(1f))
                        scaleX = s
                        scaleY = s
                    },
            ) {
                TuduPill(
                    onClick = null,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.GLASS,
                    leadingGlyph = TuduIconGlyph.SYNC,
                    label = when {
                        isRefreshing -> "Syncing..."
                        isReleaseArmed -> "Release to sync"
                        else -> "Pull to sync"
                    },
                    containerColor = colors.bgSurface1.copy(alpha = 0.94f),
                    outlineColor = if (isReleaseArmed || isRefreshing) colors.slateFocus else colors.borderOutline,
                    compactVerticalApron = true,
                )
            }
        }
    }
}
