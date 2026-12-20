package com.hyder.tudu.feature.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduDestructivePill
import com.hyder.tudu.core.designsystem.TuduDoublePillSelector
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSubtaskConnectorRow
import com.hyder.tudu.core.designsystem.TuduTagChip
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.RecurrenceEndMode
import com.hyder.tudu.shared.RecurrenceFrequency
import com.hyder.tudu.shared.ReminderOffsetUnit
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.TaskPriority

private val FOCUS_PRESET_MINUTES = listOf(15, 25, 45, 60)

/**
 * Footer toggle pill rendered inside [FloatingBottomNavBar]'s `composerFooterAction` slot
 * during Basic D1 mode (Stitch screens 03–05).
 * Displays Calendar + Bell glyphs and inverts to `primaryAction` / `onPrimaryAction` when expanded.
 */
@Composable
fun TaskComposerDueDateFooterButton(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val bg = if (expanded) colors.primaryAction else colors.bgSurface1
    val fg = if (expanded) colors.onPrimaryAction else colors.textMuted
    val border = if (expanded) colors.primaryAction else colors.borderHairline

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
            .semantics { contentDescription = "Due date and reminder" }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 36.dp)
                .pillMotionFeedback(
                    interactionSource = interactionSource,
                    preset = PillAnimationPreset.POP,
                    shape = CircleShape,
                )
                .clip(CircleShape)
                .background(bg, CircleShape)
                .border(1.dp, border, CircleShape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TuduIcon(glyph = TuduIconGlyph.CALENDAR, tint = fg, size = 15.dp)
            TuduIcon(glyph = TuduIconGlyph.BELL, tint = fg, size = 15.dp)
        }
    }
}

/**
 * Concentric D1 / D1+ / D2 Task Composer & Edit Task sheet body (Stitch screens 03, 04, 05, 06, 11, 12).
 * Lives inside [FloatingBottomNavBar]'s concentric 36dp frosted housing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskComposerCard(
    state: TaskComposerState,
    availableTags: List<String>,
    onUpdateState: ((TaskComposerState) -> TaskComposerState) -> Unit,
    onToggleAdvancedMode: () -> Unit,
    onSelectFocusDurationPreset: (Int?) -> Unit,
    onUpdateFocusDurationCustom: (String, FocusDurationUnit) -> Unit,
    onAddSubtask: () -> Unit,
    onUpdateSubtask: (String, String) -> Unit,
    onRemoveSubtask: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onSetAddingTag: (Boolean) -> Unit,
    onUpdateNewTagDraft: (String) -> Unit,
    onConfirmCustomTag: (String) -> Unit,
    onSubmit: () -> Unit,
    onDeleteTask: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var priorityMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header: "New task" / "Edit task" + top-right Add / Save primary pill when title non-blank
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = if (state.isEditing) "Edit task" else "New task",
                style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
            )
            AnimatedVisibility(
                visible = state.canSubmit,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                TuduPill(
                    onClick = onSubmit,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.PRIMARY,
                    label = if (state.isEditing) "Save" else "Add",
                    animationPreset = PillAnimationPreset.POP,
                )
            }
        }

        // 2-col TuduDoublePillSelector: Priority + Options (Basic ⇅ Advanced)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                val (pBg, pFg) = when (state.priority) {
                    TaskPriority.HIGH -> colors.priorityContainer to colors.priorityAccent
                    TaskPriority.MEDIUM -> colors.slateContainer to colors.slateFocus
                    TaskPriority.NONE -> null to null
                }
                TuduDoublePillSelector(
                    label = "Priority",
                    value = state.priority.label,
                    onClick = { priorityMenuOpen = !priorityMenuOpen },
                    isCycle = false,
                    valueContainerColor = pBg,
                    valueContentColor = pFg,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (priorityMenuOpen) {
                    val offsetY = with(LocalDensity.current) { 46.dp.roundToPx() }
                    Popup(
                        alignment = Alignment.TopStart,
                        offset = IntOffset(0, offsetY),
                        onDismissRequest = { priorityMenuOpen = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(176.dp)
                                .liquidGlassSurface(
                                    shape = AppTheme.shapes.popover,
                                    baseColor = colors.bgSurface2.copy(alpha = 0.96f),
                                    rimColor = colors.borderOutline,
                                )
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf(TaskPriority.NONE, TaskPriority.MEDIUM, TaskPriority.HIGH).forEach { tier ->
                                val selected = state.priority == tier
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 42.dp)
                                        .clip(AppTheme.shapes.subCard)
                                        .background(
                                            if (selected) colors.bgSurface3 else colors.bgSurface2.copy(alpha = 0f),
                                            AppTheme.shapes.subCard,
                                        )
                                        .clickable {
                                            priorityMenuOpen = false
                                            onUpdateState { it.copy(priority = tier) }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = tier.label,
                                        style = AppTheme.typography.bodyMd.copy(
                                            color = when {
                                                tier == TaskPriority.HIGH -> colors.priorityAccent
                                                tier == TaskPriority.MEDIUM -> colors.slateFocus
                                                selected -> colors.textPrimary
                                                else -> colors.textSecondary
                                            },
                                        ),
                                    )
                                    if (selected) {
                                        TuduIcon(glyph = TuduIconGlyph.CHECK, tint = colors.textPrimary, size = 14.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            TuduDoublePillSelector(
                label = "Options",
                value = if (state.isFullHeight) "Advanced" else "Basic",
                onClick = onToggleAdvancedMode,
                isCycle = true,
                enabled = !state.isEditing,
                modifier = Modifier.weight(1.1f),
            )
        }

        // Primary Pill Title Input
        TuduTextField(
            value = state.title,
            onValueChange = { text -> onUpdateState { it.copy(title = text) } },
            placeholder = "Describe your task...",
            singleLine = true,
            shape = CircleShape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (state.canSubmit) onSubmit()
                },
            ),
        )

        // D1+ Inline Due Date & Reminder Expansion (Stitch screens 04 & 05)
        AnimatedVisibility(
            visible = !state.isFullHeight && state.isDueDateReminderExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DueDateAndTimeSection(
                    dueDateLocal = state.dueDateLocal,
                    dueTimeLocal = state.dueTimeLocal,
                    onDueDateChange = { date -> onUpdateState { it.copy(dueDateLocal = date) } },
                    onDueTimeChange = { time -> onUpdateState { it.copy(dueTimeLocal = time) } },
                )

                // 4-pill Reminder strip: Off | At time | 15m pre | Custom
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Reminder",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    val quickPresets = listOf(
                        ReminderPreset.OFF to "Off",
                        ReminderPreset.AT_DUE_TIME to "At time",
                        ReminderPreset.MINUTES_15_BEFORE to "15m pre",
                        ReminderPreset.CUSTOM to "Custom",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        quickPresets.forEach { (preset, label) ->
                            val isSelected = state.reminderPreset == preset ||
                                (preset == ReminderPreset.CUSTOM && state.reminderPreset !in listOf(
                                    ReminderPreset.OFF,
                                    ReminderPreset.AT_DUE_TIME,
                                    ReminderPreset.MINUTES_15_BEFORE,
                                ))
                            CompactOptionPill(
                                label = label,
                                selected = isSelected,
                                onClick = { onUpdateState { it.copy(reminderPreset = preset) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Screen 05: Custom offset + unit + Repeat selector when Custom is selected
                    AnimatedVisibility(visible = state.reminderPreset == ReminderPreset.CUSTOM) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CustomReminderOffsetRow(
                                value = state.reminderCustomValue,
                                unit = state.reminderCustomUnit,
                                onValueChange = { v -> onUpdateState { it.copy(reminderCustomValue = v) } },
                                onUnitChange = { u -> onUpdateState { it.copy(reminderCustomUnit = u) } },
                                modifier = Modifier.weight(1.1f),
                            )
                            TuduDropdown(
                                selected = state.recurrenceFrequency,
                                options = RecurrenceFrequency.entries,
                                optionLabel = { repeatFrequencyLabel(it) },
                                onSelect = { chosen ->
                                    if (chosen != null) {
                                        onUpdateState { it.copy(recurrenceFrequency = chosen) }
                                    }
                                },
                                leadingGlyph = TuduIconGlyph.REPEAT,
                                openUpward = true,
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.GLASS,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // D2 Advanced & Edit Mode Content (Stitch screens 06, 11, 12)
        AnimatedVisibility(
            visible = state.isFullHeight,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Editable Sub-tasks List (`TuduSubtaskConnectorRow` + `+ Add a sub-task`)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.subtasks.forEach { subtask ->
                        TuduSubtaskConnectorRow(
                            value = subtask.title,
                            onValueChange = { next -> onUpdateSubtask(subtask.id, next) },
                            onRemove = { onRemoveSubtask(subtask.id) },
                            placeholder = "Sub-task...",
                        )
                    }
                    Row(
                        modifier = Modifier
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
                        TuduPill(
                            onClick = onAddSubtask,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.OUTLINED,
                            leadingGlyph = TuduIconGlyph.PLUS,
                            label = "Add a sub-task",
                            outlineColor = colors.borderHairline,
                            contentColor = colors.textMuted,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.borderHairline),
                )

                // Due Date & Time
                DueDateAndTimeSection(
                    dueDateLocal = state.dueDateLocal,
                    dueTimeLocal = state.dueTimeLocal,
                    onDueDateChange = { date -> onUpdateState { it.copy(dueDateLocal = date) } },
                    onDueTimeChange = { time -> onUpdateState { it.copy(dueTimeLocal = time) } },
                )

                // Reminder (all 9 presets)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "Reminder",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduDropdown(
                        selected = state.reminderPreset,
                        options = ReminderPreset.entries,
                        optionLabel = { reminderPresetDisplayLabel(it) },
                        onSelect = { chosen ->
                            if (chosen != null) {
                                onUpdateState { it.copy(reminderPreset = chosen) }
                            }
                        },
                        leadingGlyph = TuduIconGlyph.BELL,
                        openUpward = true,
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.GLASS,
                        fillWidth = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AnimatedVisibility(visible = state.reminderPreset == ReminderPreset.CUSTOM) {
                        CustomReminderOffsetRow(
                            value = state.reminderCustomValue,
                            unit = state.reminderCustomUnit,
                            onValueChange = { v -> onUpdateState { it.copy(reminderCustomValue = v) } },
                            onUnitChange = { u -> onUpdateState { it.copy(reminderCustomUnit = u) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Repeat (No repeat / Daily / Weekdays / Weekly / Monthly / Yearly + Forever / Forever until + Start / End)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "Repeat",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduDropdown(
                            selected = state.recurrenceFrequency,
                            options = RecurrenceFrequency.entries,
                            optionLabel = { repeatFrequencyLabel(it) },
                            onSelect = { chosen ->
                                if (chosen != null) {
                                    onUpdateState { cur ->
                                        cur.copy(
                                            recurrenceFrequency = chosen,
                                            recurrenceStartDate = cur.recurrenceStartDate ?: cur.dueDateLocal,
                                        )
                                    }
                                }
                            },
                            leadingGlyph = TuduIconGlyph.REPEAT,
                            openUpward = true,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.GLASS,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                        )

                        if (state.recurrenceFrequency != RecurrenceFrequency.NONE) {
                            TuduDropdown(
                                selected = state.recurrenceEndMode,
                                options = RecurrenceEndMode.entries,
                                optionLabel = {
                                    if (it == RecurrenceEndMode.UNTIL_DATE) "Forever until" else "Forever"
                                },
                                onSelect = { chosen ->
                                    if (chosen != null) {
                                        onUpdateState { it.copy(recurrenceEndMode = chosen) }
                                    }
                                },
                                openUpward = true,
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.GLASS,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Weekly day-of-week chips
                    if (state.recurrenceFrequency == RecurrenceFrequency.WEEKLY) {
                        val dayLabels = listOf(0 to "Sun", 1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            dayLabels.forEach { (idx, lbl) ->
                                val selected = idx in state.recurrenceDaysOfWeek
                                TuduTagChip(
                                    label = lbl,
                                    selected = selected,
                                    onClick = {
                                        onUpdateState { cur ->
                                            val next = if (selected) cur.recurrenceDaysOfWeek - idx else cur.recurrenceDaysOfWeek + idx
                                            cur.copy(recurrenceDaysOfWeek = next)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // Start / End dates (Start shown when repeating; End shown only when UNTIL_DATE)
                    if (state.recurrenceFrequency != RecurrenceFrequency.NONE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CompactLabeledDateField(
                                prefix = "Start",
                                value = state.recurrenceStartDate.orEmpty(),
                                placeholder = "YYYY-MM-DD",
                                onValueChange = { v -> onUpdateState { it.copy(recurrenceStartDate = v) } },
                                modifier = Modifier.weight(1f),
                            )
                            if (state.recurrenceEndMode == RecurrenceEndMode.UNTIL_DATE) {
                                CompactLabeledDateField(
                                    prefix = "End",
                                    value = state.recurrenceEndDate.orEmpty(),
                                    placeholder = "YYYY-MM-DD",
                                    onValueChange = { v -> onUpdateState { it.copy(recurrenceEndDate = v) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Focus Duration Presets (`15m / 25m / 45m / 1h / Custom` + numeric value & min/hr)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Focus duration",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    val isCustomDuration = state.estimatedMinutes != null && state.estimatedMinutes !in FOCUS_PRESET_MINUTES
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FOCUS_PRESET_MINUTES.forEach { mins ->
                            val label = if (mins == 60) "1h" else "${mins}m"
                            val selected = state.estimatedMinutes == mins
                            CompactOptionPill(
                                label = label,
                                selected = selected,
                                accentSlate = true,
                                onClick = {
                                    onSelectFocusDurationPreset(if (selected) null else mins)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        CompactOptionPill(
                            label = "Custom",
                            selected = isCustomDuration,
                            accentSlate = true,
                            onClick = {
                                if (!isCustomDuration) {
                                    onUpdateFocusDurationCustom(
                                        state.focusDurationValueInput.ifEmpty { "30" },
                                        state.focusDurationUnit,
                                    )
                                }
                            },
                            modifier = Modifier.weight(1.15f),
                        )
                    }

                    // Numeric duration value + min/hr selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 38.dp)
                            .clip(CircleShape)
                            .background(colors.bgSurface1, CircleShape)
                            .border(1.dp, colors.borderOutline, CircleShape)
                            .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TuduIcon(glyph = TuduIconGlyph.FOCUS, tint = colors.textMuted, size = 15.dp)
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.focusDurationValueInput.isEmpty()) {
                                BasicText(
                                    text = "Duration",
                                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textMuted),
                                )
                            }
                            BasicTextField(
                                value = state.focusDurationValueInput,
                                onValueChange = { txt ->
                                    onUpdateFocusDurationCustom(txt, state.focusDurationUnit)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.textPrimary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FocusDurationUnit.entries.forEach { unit ->
                                val active = state.focusDurationUnit == unit
                                CompactOptionPill(
                                    label = unit.label,
                                    selected = active,
                                    onClick = {
                                        onUpdateFocusDurationCustom(
                                            state.focusDurationValueInput.ifEmpty { "1" },
                                            unit,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // Context Tags (`TuduTagChip` multi-select + inline `+ Tag` input row — screen 12)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Tags",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    val displayTags = remember(availableTags, state.selectedTags) {
                        (availableTags + state.selectedTags).distinct()
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        displayTags.forEach { tag ->
                            TuduTagChip(
                                label = tag,
                                selected = tag in state.selectedTags,
                                onClick = { onToggleTag(tag) },
                            )
                        }
                        TuduTagChip(
                            label = "Tag",
                            selected = state.isAddingTag,
                            isAddTrigger = true,
                            onClick = { onSetAddingTag(!state.isAddingTag) },
                        )
                    }

                    AnimatedVisibility(visible = state.isAddingTag) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TuduTextField(
                                value = state.newTagDraft,
                                onValueChange = onUpdateNewTagDraft,
                                placeholder = "New tag name...",
                                singleLine = true,
                                shape = CircleShape,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = { onConfirmCustomTag(state.newTagDraft) },
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            TuduPill(
                                onClick = { onConfirmCustomTag(state.newTagDraft) },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.PRIMARY,
                                label = "Add",
                                enabled = state.newTagDraft.trim().isNotEmpty(),
                            )
                            TuduPill(
                                onClick = { onSetAddingTag(false) },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.OUTLINED,
                                leadingGlyph = TuduIconGlyph.CLOSE,
                                contentDescription = "Cancel new tag",
                            )
                        }
                    }
                }

                // Notes
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        text = "Notes",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduTextField(
                        value = state.notes,
                        onValueChange = { notes -> onUpdateState { it.copy(notes = notes) } },
                        placeholder = "Add notes, links, or context...",
                        singleLine = false,
                        maxLines = 3,
                        shape = AppTheme.shapes.subCard,
                    )
                }

                // Destructive Delete Task pill in Edit mode
                if (state.isEditing) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TuduDestructivePill(
                        label = "Delete task",
                        leadingGlyph = TuduIconGlyph.TRASH,
                        onClick = onDeleteTask,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DueDateAndTimeSection(
    dueDateLocal: String?,
    dueTimeLocal: String?,
    onDueDateChange: (String?) -> Unit,
    onDueTimeChange: (String?) -> Unit,
) {
    val colors = AppTheme.colors
    val summary = TasksViewModel.formatDueSummary(dueDateLocal, dueTimeLocal)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Due date",
                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
            )
            if (summary != null) {
                BasicText(
                    text = summary,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompactIconTextField(
                glyph = TuduIconGlyph.CALENDAR,
                value = dueDateLocal.orEmpty(),
                placeholder = "YYYY-MM-DD",
                onValueChange = { raw -> onDueDateChange(raw.ifBlank { null }) },
                modifier = Modifier.weight(1f),
            )
            CompactIconTextField(
                glyph = TuduIconGlyph.CLOCK,
                value = dueTimeLocal.orEmpty(),
                placeholder = "HH:MM",
                onValueChange = { raw -> onDueTimeChange(raw.ifBlank { null }) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CompactIconTextField(
    glyph: TuduIconGlyph,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(CircleShape)
            .background(colors.bgSurface1, CircleShape)
            .border(1.dp, if (focused) colors.primaryAction else colors.borderOutline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TuduIcon(glyph = glyph, tint = colors.textMuted, size = 15.dp)
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                BasicText(
                    text = placeholder,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = AppTheme.typography.labelSm.tabular().copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }
    }
}

@Composable
private fun CompactLabeledDateField(
    prefix: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(CircleShape)
            .background(colors.bgSurface1, CircleShape)
            .border(1.dp, if (focused) colors.primaryAction else colors.borderOutline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(
            text = prefix,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                BasicText(
                    text = placeholder,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = AppTheme.typography.labelSm.tabular().copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }
    }
}

@Composable
private fun CustomReminderOffsetRow(
    value: Int,
    unit: ReminderOffsetUnit,
    onValueChange: (Int) -> Unit,
    onUnitChange: (ReminderOffsetUnit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var textValue by remember(value) { mutableStateOf(value.toString()) }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(CircleShape)
            .background(colors.bgSurface1, CircleShape)
            .border(1.dp, colors.borderOutline, CircleShape)
            .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TuduIcon(glyph = TuduIconGlyph.BELL, tint = colors.textMuted, size = 15.dp)
        BasicTextField(
            value = textValue,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                textValue = digits
                digits.toIntOrNull()?.takeIf { it > 0 }?.let(onValueChange)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = AppTheme.typography.labelSm.tabular().copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            modifier = Modifier.width(34.dp),
        )
        TuduDropdown(
            selected = unit,
            options = ReminderOffsetUnit.entries,
            optionLabel = { "${it.label} pre" },
            onSelect = { chosen -> if (chosen != null) onUnitChange(chosen) },
            openUpward = true,
            size = TuduPillSize.SM,
            variant = TuduPillVariant.GHOST,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CompactOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentSlate: Boolean = false,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val bg = when {
        selected && accentSlate -> colors.slateContainer
        selected -> colors.bgSurface2
        else -> colors.bgSurface1
    }
    val fg = when {
        selected && accentSlate -> colors.slateFocus
        selected -> colors.textPrimary
        else -> colors.textMuted
    }
    val border = when {
        selected && accentSlate -> colors.slateFocus.copy(alpha = 0.40f)
        selected -> colors.borderOutline
        else -> colors.borderHairline
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .pillMotionFeedback(
                interactionSource = interactionSource,
                preset = PillAnimationPreset.SETTLE,
                shape = CircleShape,
            )
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(1.dp, border, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.tabular().copy(color = fg),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun reminderPresetDisplayLabel(preset: ReminderPreset): String = when (preset) {
    ReminderPreset.OFF -> "Off"
    ReminderPreset.AT_DUE_TIME -> "At due time"
    ReminderPreset.MINUTES_15_BEFORE -> "15m before"
    ReminderPreset.MINUTES_30_BEFORE -> "30m before"
    ReminderPreset.HOUR_1_BEFORE -> "1hr before"
    ReminderPreset.DAY_1_9AM -> "Day before at 9:00 AM"
    ReminderPreset.DAYS_2_9AM -> "2 days before at 9:00 AM"
    ReminderPreset.WEEK_1_BEFORE -> "Week before"
    ReminderPreset.CUSTOM -> "Custom"
}

private fun repeatFrequencyLabel(freq: RecurrenceFrequency): String = when (freq) {
    RecurrenceFrequency.NONE -> "No repeat"
    RecurrenceFrequency.DAILY -> "Daily"
    RecurrenceFrequency.WEEKDAYS -> "Weekdays"
    RecurrenceFrequency.WEEKLY -> "Weekly"
    RecurrenceFrequency.MONTHLY -> "Monthly"
    RecurrenceFrequency.YEARLY -> "Yearly"
}
