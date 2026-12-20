package com.hyder.tudu.feature.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hyder.tudu.app.ComposerMode
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduModeTogglePill
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.shared.RecurrenceFrequency
import com.hyder.tudu.shared.RecurrenceRule
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskSubtask
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7

private val TASK_DURATION_OPTIONS_MINUTES: List<Int> = listOf(15, 25, 45, 60, 90)
private val TASK_REMINDER_OPTIONS_MINUTES: List<Int> = listOf(15, 60, 180)
private val TASK_REPEAT_OPTIONS: List<RecurrenceFrequency> = listOf(
    RecurrenceFrequency.DAILY,
    RecurrenceFrequency.WEEKLY,
)

private enum class DueDateBucket(val label: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    IN_THREE_DAYS("+3 days"),
}

/**
 * Bottom-anchored Task Composer Card with Basic & Advanced modes.
 * - Header: "New task" (or "Edit task" when editing).
 * - Control row: `Priority` [TuduDropdown] (bound to SharedDropdownState) + `Options` [TuduModeTogglePill].
 * - Basic mode: Compact "Describe your task..." field.
 * - Advanced mode: Smoothly expands Duration [TuduDropdown], Due & Repeat dropdowns, inline
 *   sub-tasks (`↳ item (×)` + `↳ + Add a sub-task`), Notes, Reminder dropdown, and Focus switch.
 * - Submission & dismissal are handled by the bottom floating row's `Add` and `X` pills.
 */
@Composable
fun TaskComposerCard(
    draft: TaskDraft,
    composerMode: ComposerMode,
    selectedPriority: TaskPriority?,
    selectedDurationMinutes: Int?,
    todayLogicalDate: String,
    nowUtcProvider: () -> Long,
    onSelectPriority: (TaskPriority?) -> Unit,
    onSelectDurationMinutes: (Int?) -> Unit,
    onToggleComposerMode: () -> Unit,
    onDraftChange: ((TaskDraft) -> TaskDraft) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val isEditing = draft.id != null
    val tomorrowDate = remember(todayLogicalDate) { Temporal.addDays(todayLogicalDate, 1) }
    val plusThreeDate = remember(todayLogicalDate) { Temporal.addDays(todayLogicalDate, 3) }

    var newSubtaskTitle by remember(draft.id) { mutableStateOf("") }
    var newTagInput by remember(draft.id) { mutableStateOf("") }
    var selectedReminderMinutes by remember(draft.id) {
        mutableStateOf<Int?>(if (draft.reminderAtUtc != null) 60 else null)
    }

    val selectedDueBucket = when (draft.dueLocalDate) {
        todayLogicalDate -> DueDateBucket.TODAY
        tomorrowDate -> DueDateBucket.TOMORROW
        plusThreeDate -> DueDateBucket.IN_THREE_DAYS
        else -> null
    }

    val selectedRepeat = draft.recurrence?.frequency?.takeIf { it != RecurrenceFrequency.NONE }

    val expandSpec: FiniteAnimationSpec<IntSize> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.spatialDefault.dampingRatio,
            stiffness = motion.spatialDefault.stiffness,
        )
    }
    val shrinkSpec: FiniteAnimationSpec<IntSize> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.standardDefault.dampingRatio,
            stiffness = motion.standardDefault.stiffness,
        )
    }
    val fadeEnterSpec: FiniteAnimationSpec<Float> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.effectsDefault.dampingRatio,
            stiffness = motion.effectsDefault.stiffness,
        )
    }
    val fadeExitSpec: FiniteAnimationSpec<Float> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.effectsFast.dampingRatio,
            stiffness = motion.effectsFast.stiffness,
        )
    }

    fun commitSubtask() {
        val clean = newSubtaskTitle.trim()
        if (clean.isEmpty()) return
        onDraftChange { cur ->
            cur.copy(
                subtasks = cur.subtasks + TaskSubtask(
                    UuidV7.generate(nowUtcProvider()),
                    clean,
                    false,
                ),
            )
        }
        newSubtaskTitle = ""
    }

    fun commitTag() {
        val clean = newTagInput.trim()
        if (clean.isEmpty()) return
        onDraftChange { cur -> cur.copy(tags = (cur.tags + clean).distinct()) }
        newTagInput = ""
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        BasicText(
            text = if (isEditing) "Edit task" else "New task",
            style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
        )

        // Control Row: Priority Dropdown + Options Basic/Advanced Direct Mode Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduDropdown(
                selected = selectedPriority,
                options = TaskPriority.entries,
                optionLabel = { if (it == TaskPriority.HIGH) "High · Pin" else it.label },
                onSelect = { chosen ->
                    onSelectPriority(chosen)
                    onDraftChange { current ->
                        val resolved = chosen ?: TaskPriority.NONE
                        val suggestedReminder = if (resolved == TaskPriority.HIGH && current.reminderAtUtc == null) {
                            nowUtcProvider() + 60 * 60_000L
                        } else {
                            current.reminderAtUtc
                        }
                        current.copy(priority = resolved, reminderAtUtc = suggestedReminder)
                    }
                },
                prefixLabel = "Priority",
                noneLabel = "None",
                allowNone = true,
                openUpward = true,
                size = TuduPillSize.MD,
                variant = TuduPillVariant.GLASS,
            )

            TuduModeTogglePill(
                prefixLabel = "Options",
                valueLabel = if (composerMode == ComposerMode.BASIC) "Basic" else "Advanced",
                onToggle = onToggleComposerMode,
                size = TuduPillSize.MD,
                variant = TuduPillVariant.GLASS,
                selected = composerMode == ComposerMode.ADVANCED,
                contentDescription = if (composerMode == ComposerMode.BASIC) {
                    "Switch to Advanced options"
                } else {
                    "Switch to Basic options"
                },
            )
        }

        // Primary Title Input (Basic & Advanced)
        TuduTextField(
            value = draft.title,
            onValueChange = { text -> onDraftChange { it.copy(title = text) } },
            placeholder = "Describe your task...",
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (draft.title.isNotBlank()) onSubmit()
                },
            ),
        )

        // Advanced Mode Expansion
        AnimatedVisibility(
            visible = composerMode == ComposerMode.ADVANCED,
            enter = expandVertically(animationSpec = expandSpec) + fadeIn(animationSpec = fadeEnterSpec),
            exit = shrinkVertically(animationSpec = shrinkSpec) + fadeOut(animationSpec = fadeExitSpec),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Duration, Due bucket, Repeat & Reminder dropdowns (zero raw chip walls)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TuduDropdown(
                        selected = selectedDurationMinutes,
                        options = TASK_DURATION_OPTIONS_MINUTES,
                        optionLabel = { "${it}m" },
                        onSelect = { mins ->
                            onSelectDurationMinutes(mins)
                            onDraftChange { it.copy(estimatedMinutes = mins) }
                        },
                        prefixLabel = "Duration",
                        noneLabel = "None",
                        allowNone = true,
                        openUpward = true,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                    )

                    TuduDropdown(
                        selected = selectedDueBucket,
                        options = DueDateBucket.entries,
                        optionLabel = { it.label },
                        onSelect = { bucket ->
                            val resolvedDate = when (bucket) {
                                DueDateBucket.TODAY -> todayLogicalDate
                                DueDateBucket.TOMORROW -> tomorrowDate
                                DueDateBucket.IN_THREE_DAYS -> plusThreeDate
                                null -> null
                            }
                            onDraftChange { it.copy(dueLocalDate = resolvedDate) }
                        },
                        prefixLabel = "Due",
                        noneLabel = "None",
                        allowNone = true,
                        openUpward = true,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                    )

                    TuduDropdown(
                        selected = selectedRepeat,
                        options = TASK_REPEAT_OPTIONS,
                        optionLabel = { it.label },
                        onSelect = { freq ->
                            onDraftChange { cur ->
                                val nextRule = when (freq) {
                                    RecurrenceFrequency.DAILY -> RecurrenceRule(RecurrenceFrequency.DAILY)
                                    RecurrenceFrequency.WEEKDAYS -> RecurrenceRule(RecurrenceFrequency.WEEKDAYS)
                                    RecurrenceFrequency.WEEKLY -> RecurrenceRule(
                                        RecurrenceFrequency.WEEKLY,
                                        cur.recurrence?.daysOfWeek.orEmpty(),
                                    )
                                    RecurrenceFrequency.MONTHLY -> RecurrenceRule(RecurrenceFrequency.MONTHLY)
                                    RecurrenceFrequency.YEARLY -> RecurrenceRule(RecurrenceFrequency.YEARLY)
                                    RecurrenceFrequency.NONE, null -> null
                                }
                                cur.copy(recurrence = nextRule)
                            }
                        },
                        prefixLabel = "Repeat",
                        noneLabel = "None",
                        allowNone = true,
                        openUpward = true,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                    )

                    TuduDropdown(
                        selected = if (draft.reminderAtUtc != null) selectedReminderMinutes else null,
                        options = TASK_REMINDER_OPTIONS_MINUTES,
                        optionLabel = { mins ->
                            if (mins >= 60) "In ${mins / 60}h" else "In ${mins}m"
                        },
                        onSelect = { mins ->
                            selectedReminderMinutes = mins
                            onDraftChange {
                                it.copy(
                                    reminderAtUtc = mins?.let { m -> nowUtcProvider() + m * 60_000L },
                                )
                            }
                        },
                        prefixLabel = "Reminder",
                        noneLabel = "Off",
                        allowNone = true,
                        openUpward = true,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                    )
                }

                // Weekly recurrence day-of-week selector when Weekly is chosen
                if (selectedRepeat == RecurrenceFrequency.WEEKLY) {
                    val selectedDays = draft.recurrence.daysOfWeek
                    val dayLabels = listOf(
                        0 to "Sun",
                        1 to "Mon",
                        2 to "Tue",
                        3 to "Wed",
                        4 to "Thu",
                        5 to "Fri",
                        6 to "Sat",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dayLabels.forEach { (dayIdx, label) ->
                            val isSelected = dayIdx in selectedDays
                            TuduPill(
                                onClick = {
                                    val nextDays = if (isSelected) selectedDays - dayIdx else selectedDays + dayIdx
                                    onDraftChange { cur ->
                                        cur.copy(recurrence = RecurrenceRule(RecurrenceFrequency.WEEKLY, nextDays))
                                    }
                                },
                                size = TuduPillSize.SM,
                                variant = if (isSelected) TuduPillVariant.GLASS else TuduPillVariant.TONAL,
                                label = label,
                                selected = isSelected,
                                animationPreset = PillAnimationPreset.SETTLE,
                            )
                        }
                    }
                }

                // Inline Sub-tasks (`↳ item (×)` + `↳ + Add a sub-task`)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    draft.subtasks.forEach { subtask ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppTheme.shapes.subCard)
                                .background(colors.bgSurfaceLow.copy(alpha = 0.85f), AppTheme.shapes.subCard)
                                .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicText(
                                text = "↳",
                                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                            )
                            BasicText(
                                text = subtask.title,
                                style = AppTheme.typography.bodySm.copy(color = colors.textPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TuduPill(
                                onClick = {
                                    onDraftChange { cur ->
                                        cur.copy(subtasks = cur.subtasks.filterNot { it.id == subtask.id })
                                    }
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.GHOST,
                                leadingGlyph = TuduIconGlyph.CLOSE,
                                animationPreset = PillAnimationPreset.SETTLE,
                                contentDescription = "Remove sub-task",
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicText(
                            text = "↳",
                            style = AppTheme.typography.bodyMd.copy(color = colors.textMuted),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        TuduTextField(
                            value = newSubtaskTitle,
                            onValueChange = { newSubtaskTitle = it },
                            placeholder = "+ Add a sub-task",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { commitSubtask() }),
                            modifier = Modifier.weight(1f),
                            trailingContent = if (newSubtaskTitle.isNotBlank()) {
                                {
                                    TuduPill(
                                        onClick = ::commitSubtask,
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.TONAL,
                                        leadingGlyph = TuduIconGlyph.PLUS,
                                        animationPreset = PillAnimationPreset.POP,
                                        contentDescription = "Add sub-task",
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }

                // Notes
                TuduTextField(
                    value = draft.notes,
                    onValueChange = { notes -> onDraftChange { it.copy(notes = notes) } },
                    placeholder = "Notes (optional)...",
                    singleLine = false,
                    maxLines = 3,
                )

                // Tags (compact inline)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (draft.tags.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            draft.tags.forEach { tag ->
                                TuduPill(
                                    onClick = {
                                        onDraftChange { cur -> cur.copy(tags = cur.tags - tag) }
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.GLASS,
                                    label = tag,
                                    trailingGlyph = TuduIconGlyph.CLOSE,
                                    animationPreset = PillAnimationPreset.SETTLE,
                                    contentDescription = "Remove tag $tag",
                                )
                            }
                        }
                    }
                    TuduTextField(
                        value = newTagInput,
                        onValueChange = { newTagInput = it },
                        placeholder = "Add tag (optional)...",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { commitTag() }),
                        trailingContent = if (newTagInput.isNotBlank()) {
                            {
                                TuduPill(
                                    onClick = ::commitTag,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    leadingGlyph = TuduIconGlyph.PLUS,
                                    animationPreset = PillAnimationPreset.POP,
                                    contentDescription = "Add tag",
                                )
                            }
                        } else {
                            null
                        },
                    )
                }

                // Schedule into Focus toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = "Queue in Focus",
                            style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                        )
                        BasicText(
                            text = "Add straight to today's Focus schedule",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                    }
                    TuduSwitch(
                        checked = draft.scheduleIntoFocus,
                        onCheckedChange = { checked ->
                            onDraftChange { it.copy(scheduleIntoFocus = checked) }
                        },
                    )
                }
            }
        }
    }
}
