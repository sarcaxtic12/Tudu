package com.hyder.tudu.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable
fun TuduMatteCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AppTheme.colors.bgSurfaceLow,
    accentRailColor: Color? = null,
    contentPadding: Dp = AppTheme.spacing.cardPadding,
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
            .matteSurface(shape = AppTheme.shapes.card, containerColor = containerColor)
            .then(railModifier)
            .padding(contentPadding),
        content = content,
    )
}

enum class TuduButtonStyle {
    PRIMARY_MONOCHROME,
    SECONDARY_GLASS,
    GHOST,
}

@Composable
fun TuduButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TuduButtonStyle = TuduButtonStyle.PRIMARY_MONOCHROME,
    enabled: Boolean = true,
    leadingGlyph: TuduIconGlyph? = null,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    val (bg, fg, border) = when (style) {
        TuduButtonStyle.PRIMARY_MONOCHROME -> Triple(colors.primaryAction, colors.onPrimaryAction, Color.Transparent)
        TuduButtonStyle.SECONDARY_GLASS -> Triple(colors.bgSurface2, colors.textPrimary, colors.borderGlassRim)
        TuduButtonStyle.GHOST -> Triple(Color.Transparent, colors.textSecondary, Color.Transparent)
    }

    val shape = AppTheme.shapes.pill
    val containerMod = when (style) {
        TuduButtonStyle.SECONDARY_GLASS -> Modifier.liquidGlassSurface(
            shape = shape,
            baseColor = bg.copy(alpha = 0.78f),
            rimColor = border,
        )
        else -> Modifier
            .clip(shape)
            .background(bg, shape)
    }

    Row(
        modifier = modifier
            .defaultMinSize(minWidth = AppTheme.spacing.minTouchTarget, minHeight = AppTheme.spacing.minTouchTarget)
            .then(containerMod)
            .pillPressFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingGlyph != null) {
            TuduIcon(glyph = leadingGlyph, tint = fg, size = 16.dp)
            Spacer(modifier = Modifier.width(8.dp))
        }
        BasicText(
            text = text,
            style = AppTheme.typography.labelLg.copy(color = if (enabled) fg else colors.textMuted),
        )
    }
}

enum class TuduChipStyle {
    NEUTRAL,
    PRIORITY_PIN,
    OVERDUE,
    GLASS_PILL,
}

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
    val interactionSource = remember { MutableInteractionSource() }
    val (bg, fg, border) = when (style) {
        TuduChipStyle.NEUTRAL -> Triple(colors.bgSurface2, colors.textSecondary, colors.borderHairline)
        TuduChipStyle.PRIORITY_PIN -> Triple(colors.priorityPin.copy(alpha = 0.14f), colors.priorityPin, colors.priorityPin.copy(alpha = 0.28f))
        TuduChipStyle.OVERDUE -> Triple(colors.priorityUrgentContainer.copy(alpha = 0.35f), colors.priorityUrgent, colors.priorityUrgent.copy(alpha = 0.25f))
        TuduChipStyle.GLASS_PILL -> Triple(colors.bgSurface2.copy(alpha = 0.72f), colors.textPrimary, colors.borderGlassRim)
    }

    val clickableMod = if (onClick != null) {
        Modifier
            .defaultMinSize(minHeight = 44.dp)
            .pillPressFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .clip(AppTheme.shapes.pill)
            .background(bg, AppTheme.shapes.pill)
            .border(1.dp, border, AppTheme.shapes.pill)
            .then(clickableMod)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingGlyph != null) {
            TuduIcon(glyph = leadingGlyph, tint = fg, size = 13.dp)
        } else if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor, CircleShape),
            )
        }
        BasicText(
            text = text,
            style = AppTheme.typography.labelSm.copy(color = fg),
        )
    }
}

/**
 * Pill-in-a-pill or compact rectangular segmented switcher with spring-gliding active lens
 * deferred strictly to graphicsLayer.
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
    val selectedIndex = options.indexOf(selectedOption).coerceAtLeast(0)

    val outerShape = if (compactRectangular) AppTheme.shapes.subCard else AppTheme.shapes.pill
    val innerShape = if (compactRectangular) AppTheme.shapes.segment else AppTheme.shapes.pill
    val padding = 3.dp
    val height = if (compactRectangular) 38.dp else 40.dp

    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = motion.resolve(motion.spatialFast),
        label = "segmentedLensIndex",
    )

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(outerShape)
            .background(colors.bgSurface2.copy(alpha = 0.72f), outerShape)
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
                    translationX = animatedIndex * segmentWidthPx
                }
                .clip(innerShape)
                .background(colors.bgSurface3, innerShape)
                .border(1.dp, colors.borderGlassRim, innerShape),
        )

        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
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
                            onClick = { onSelect(option) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = labelFor(option),
                        style = AppTheme.typography.labelMd.copy(
                            color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
fun TuduSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val interactionSource = remember { MutableInteractionSource() }
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = motion.resolve(motion.standardFast),
        label = "switchThumbProgress",
    )
    val density = LocalDensity.current
    val travelPx = with(density) { 20.dp.toPx() }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(if (checked) colors.primaryAction else colors.bgSurface3, CircleShape)
                .border(1.dp, if (checked) colors.primaryAction else colors.borderGlassRim, CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        translationX = thumbProgress * travelPx
                    }
                    .clip(CircleShape)
                    .background(if (checked) colors.onPrimaryAction else colors.textSecondary, CircleShape),
            )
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
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    var focused by remember { mutableStateOf(false) }
    val borderColor = if (focused) colors.borderGlassRim else colors.borderHairline

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clip(AppTheme.shapes.subCard)
            .background(colors.bgSurface2.copy(alpha = 0.80f), AppTheme.shapes.subCard)
            .border(1.dp, borderColor, AppTheme.shapes.subCard)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                BasicText(
                    text = placeholder,
                    style = AppTheme.typography.bodyMd.copy(color = colors.textMuted),
                    maxLines = maxLines,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = maxLines,
                textStyle = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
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

@Composable
fun <T> TuduDropdownPill(
    label: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    openUpward: Boolean = false,
    fillWidth: Boolean = false,
    popoverWidth: Dp = 224.dp,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    var expanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.resolve(motion.standardFast),
        label = "dropdownChevron",
    )

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.pill,
                    baseColor = if (expanded) colors.bgSurface3.copy(alpha = 0.88f) else colors.bgSurface2.copy(alpha = 0.70f),
                    rimColor = colors.borderGlassRim,
                )
                .pillPressFeedback(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.DropdownList,
                    onClick = { expanded = !expanded },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            BasicText(
                text = label,
                style = AppTheme.typography.labelLg.copy(color = colors.textPrimary),
            )
            Spacer(modifier = Modifier.width(6.dp))
            TuduIcon(
                glyph = TuduIconGlyph.CHEVRON_DOWN,
                tint = colors.textSecondary,
                size = 16.dp,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        }

        if (expanded) {
            val offsetY = with(LocalDensity.current) {
                if (openUpward) (-56).dp.roundToPx() else 52.dp.roundToPx()
            }
            Popup(
                alignment = if (openUpward) Alignment.BottomStart else Alignment.TopStart,
                offset = IntOffset(0, offsetY),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    modifier = Modifier
                        .width(popoverWidth)
                        .liquidGlassSurface(
                            shape = AppTheme.shapes.popover,
                            baseColor = colors.bgSurface2.copy(alpha = 0.94f),
                            rimColor = colors.borderGlassRim,
                        )
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    options.forEach { option ->
                        val itemInteraction = remember(option) { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
                                .clip(AppTheme.shapes.subCard)
                                .pillPressFeedback(itemInteraction)
                                .clickable(
                                    interactionSource = itemInteraction,
                                    indication = null,
                                    onClick = {
                                        expanded = false
                                        onSelect(option)
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = optionLabel(option),
                                style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                            )
                        }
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

/**
 * Consistent Top Utility Bar shared across Tasks, Focus, and Spend with a guaranteed
 * 48dp touch-target frosted Settings trigger on the trailing edge.
 */
@Composable
fun TuduTopUtilityBar(
    title: String,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingContent: (@Composable RowScope.() -> Unit)? = null,
    trailingActions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val settingsInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.bgCanvas.copy(alpha = 0.94f))
            .statusBarsPadding()
            .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (leadingContent != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = leadingContent,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    text = title,
                    style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                )
                if (subtitle != null) {
                    BasicText(
                        text = subtitle,
                        style = AppTheme.typography.labelMd.copy(color = colors.textSecondary),
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (trailingActions != null) {
                trailingActions()
            }
            Box(
                modifier = Modifier
                    .size(AppTheme.spacing.minTouchTarget)
                    .pillPressFeedback(settingsInteraction)
                    .clickable(
                        interactionSource = settingsInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onSettingsClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .liquidGlassSurface(
                            shape = CircleShape,
                            baseColor = colors.bgSurface2.copy(alpha = 0.72f),
                            rimColor = colors.borderGlassRim,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    TuduIcon(
                        glyph = TuduIconGlyph.SETTINGS,
                        tint = colors.textSecondary,
                        contentDescription = "Settings",
                        size = 18.dp,
                    )
                }
            }
        }
    }
}
