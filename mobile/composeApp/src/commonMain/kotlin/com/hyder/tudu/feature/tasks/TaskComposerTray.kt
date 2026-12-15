package com.hyder.tudu.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.DockDetent
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.shared.RecurrenceFrequency
import com.hyder.tudu.shared.RecurrenceRule
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskSubtask
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7

/**
 * Interactive Dock Composer supporting:
 * - D1 (DockDetent.HALF): Compact Quick-Add (title + priority + due + estimate + Add/Expand).
 * - D2 (DockDetent.FULL): Full Composer (notes, subtasks, tags, recurrence, OS reminder, schedule into Focus).
 */
@Composable
fun TaskComposerTray(
    draft: TaskDraft,
    detent: DockDetent,
    todayLogicalDate: String,
    nowUtcProvider: () -> Long,
    onDraftChange: ((TaskDraft) -> TaskDraft) -> Unit,
    onExpandToFull: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = AppTheme.colors
    val isFull = detent == DockDetent.FULL
    val isEditing = draft.id != null
    val tomorrowDate = remember(todayLogicalDate) { Temporal.addDays(todayLogicalDate, 1) }
    val nextWeekDate = remember(todayLogicalDate) { Temporal.addDays(todayLogicalDate, 3) }

    var newSubtaskTitle by remember { mutableStateOf("") }
    var newTagInput by remember { mutableStateOf("") }
    var selectedReminderPresetMin by remember(draft.id) {
        mutableStateOf<Int?>(if (draft.reminderAtUtc != null) 60 else null)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = when {
                    isEditing -> "Edit Task"
                    isFull -> "New Task"
                    else -> "Quick Add"
                },
                style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isFull) {
                    TuduChip(
                        text = "More options",
                        style = TuduChipStyle.GLASS_PILL,
                        onClick = onExpandToFull,
                    )
                }
                TuduButton(
                    text = "Cancel",
                    style = TuduButtonStyle.GHOST,
                    onClick = onCancel,
                )
            }
        }

        // Title input
        TuduTextField(
            value = draft.title,
            onValueChange = { text -> onDraftChange { it.copy(title = text) } },
            placeholder = "What needs focus?",
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (draft.title.isNotBlank()) onSave()
            }),
        )

        // Priority selector (High auto-pins to top)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TaskPriority.entries.forEach { priority ->
                val selected = draft.priority == priority
                TuduChip(
                    text = if (priority == TaskPriority.HIGH) "High · Pin" else priority.label,
                    style = when {
                        selected && priority == TaskPriority.HIGH -> TuduChipStyle.PRIORITY_PIN
                        selected -> TuduChipStyle.GLASS_PILL
                        else -> TuduChipStyle.NEUTRAL
                    },
                    leadingGlyph = if (priority == TaskPriority.HIGH) TuduIconGlyph.PIN else null,
                    onClick = {
                        onDraftChange { current ->
                            // Suggest persistent OS reminder when selecting High priority if unset
                            val suggestedReminder = if (priority == TaskPriority.HIGH && current.reminderAtUtc == null) {
                                nowUtcProvider() + 60 * 60_000L
                            } else {
                                current.reminderAtUtc
                            }
                            current.copy(priority = priority, reminderAtUtc = suggestedReminder)
                        }
                    },
                )
            }
        }

        // Due Date + Duration Estimate compact pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduChip(
                text = "Today",
                style = if (draft.dueLocalDate == todayLogicalDate) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                leadingGlyph = TuduIconGlyph.CALENDAR,
                onClick = { onDraftChange { it.copy(dueLocalDate = todayLogicalDate) } },
            )
            TuduChip(
                text = "Tomorrow",
                style = if (draft.dueLocalDate == tomorrowDate) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                onClick = { onDraftChange { it.copy(dueLocalDate = tomorrowDate) } },
            )
            TuduChip(
                text = "+3 days",
                style = if (draft.dueLocalDate == nextWeekDate) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                onClick = { onDraftChange { it.copy(dueLocalDate = nextWeekDate) } },
            )
            TuduChip(
                text = "No date",
                style = if (draft.dueLocalDate == null) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                onClick = { onDraftChange { it.copy(dueLocalDate = null) } },
            )
        }

        // Duration Estimates
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(15, 30, 45, 60, 90, 120).forEach { mins ->
                val selected = draft.estimatedMinutes == mins
                val label = if (mins >= 60) {
                    val h = mins / 60
                    val rem = mins % 60
                    if (rem == 0) "${h}h" else "${h}h ${rem}m"
                } else {
                    "${mins}m"
                }
                TuduChip(
                    text = label,
                    style = if (selected) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                    leadingGlyph = if (selected) TuduIconGlyph.CLOCK else null,
                    onClick = {
                        onDraftChange { it.copy(estimatedMinutes = if (it.estimatedMinutes == mins) null else mins) }
                    },
                )
            }
        }

        // Full Composer (D2) extra fields
        if (isFull) {
            // Notes
            TuduTextField(
                value = draft.notes,
                onValueChange = { notes -> onDraftChange { it.copy(notes = notes) } },
                placeholder = "Notes or acceptance criteria...",
                singleLine = false,
                maxLines = 3,
            )

            // Subtasks Editor
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = "SUBTASKS",
                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                )
                draft.subtasks.forEach { st ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AppTheme.shapes.subCard)
                            .background(colors.bgSurfaceLow, AppTheme.shapes.subCard)
                            .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = st.title,
                            style = AppTheme.typography.bodySm.copy(color = colors.textPrimary),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        onDraftChange { cur -> cur.copy(subtasks = cur.subtasks.filterNot { it.id == st.id }) }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            TuduIcon(glyph = TuduIconGlyph.CLOSE, tint = colors.textMuted, size = 14.dp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TuduTextField(
                        value = newSubtaskTitle,
                        onValueChange = { newSubtaskTitle = it },
                        placeholder = "Add subtask...",
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val clean = newSubtaskTitle.trim()
                            if (clean.isNotEmpty()) {
                                onDraftChange { cur ->
                                    cur.copy(subtasks = cur.subtasks + TaskSubtask(UuidV7.generate(nowUtcProvider()), clean, false))
                                }
                                newSubtaskTitle = ""
                            }
                        }),
                    )
                    TuduButton(
                        text = "Add",
                        style = TuduButtonStyle.SECONDARY_GLASS,
                        enabled = newSubtaskTitle.isNotBlank(),
                        onClick = {
                            val clean = newSubtaskTitle.trim()
                            if (clean.isNotEmpty()) {
                                onDraftChange { cur ->
                                    cur.copy(subtasks = cur.subtasks + TaskSubtask(UuidV7.generate(nowUtcProvider()), clean, false))
                                }
                                newSubtaskTitle = ""
                            }
                        },
                    )
                }
            }

            // Tags Editor
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = "TAGS",
                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                )
                if (draft.tags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        draft.tags.forEach { tag ->
                            TuduChip(
                                text = "$tag ×",
                                style = TuduChipStyle.GLASS_PILL,
                                onClick = {
                                    onDraftChange { cur -> cur.copy(tags = cur.tags - tag) }
                                },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TuduTextField(
                        value = newTagInput,
                        onValueChange = { newTagInput = it },
                        placeholder = "Tag (e.g. School, Work, Finance)",
                        modifier = Modifier.weight(1f),
                    )
                    TuduButton(
                        text = "+ Tag",
                        style = TuduButtonStyle.SECONDARY_GLASS,
                        enabled = newTagInput.isNotBlank(),
                        onClick = {
                            val clean = newTagInput.trim()
                            if (clean.isNotEmpty()) {
                                onDraftChange { cur -> cur.copy(tags = (cur.tags + clean).distinct()) }
                                newTagInput = ""
                            }
                        },
                    )
                }
            }

            // Recurrence Rule
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = "RECURRENCE",
                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                )
                val currentFreq = draft.recurrence?.frequency ?: RecurrenceFrequency.NONE
                TuduSegmentedSwitcher(
                    options = RecurrenceFrequency.entries,
                    selectedOption = currentFreq,
                    onSelect = { freq ->
                        onDraftChange { cur ->
                            val nextRule = when (freq) {
                                RecurrenceFrequency.NONE -> null
                                RecurrenceFrequency.DAILY -> RecurrenceRule(RecurrenceFrequency.DAILY)
                                RecurrenceFrequency.WEEKLY -> RecurrenceRule(RecurrenceFrequency.WEEKLY, cur.recurrence?.daysOfWeek.orEmpty())
                            }
                            cur.copy(recurrence = nextRule)
                        }
                    },
                    labelFor = { it.label },
                    modifier = Modifier.fillMaxWidth(),
                    compactRectangular = true,
                )
                if (currentFreq == RecurrenceFrequency.WEEKLY) {
                    val selectedDays = draft.recurrence?.daysOfWeek.orEmpty()
                    val dayLabels = listOf(0 to "Sun", 1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat")
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        dayLabels.forEach { (dayIdx, label) ->
                            val isSelected = dayIdx in selectedDays
                            TuduChip(
                                text = label,
                                style = if (isSelected) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = {
                                    val nextDays = if (isSelected) selectedDays - dayIdx else selectedDays + dayIdx
                                    onDraftChange { cur ->
                                        cur.copy(recurrence = RecurrenceRule(RecurrenceFrequency.WEEKLY, nextDays))
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Persistent OS Reminder presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = "PERSISTENT OS REMINDER",
                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val hasReminder = draft.reminderAtUtc != null
                    TuduChip(
                        text = "Off",
                        style = if (!hasReminder) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                        onClick = {
                            selectedReminderPresetMin = null
                            onDraftChange { it.copy(reminderAtUtc = null) }
                        },
                    )
                    listOf(15 to "In 15m", 60 to "In 1h", 180 to "In 3h").forEach { (mins, label) ->
                        val isPresetActive = hasReminder && selectedReminderPresetMin == mins
                        TuduChip(
                            text = label,
                            style = if (isPresetActive) TuduChipStyle.PRIORITY_PIN else TuduChipStyle.NEUTRAL,
                            leadingGlyph = TuduIconGlyph.BELL,
                            onClick = {
                                selectedReminderPresetMin = mins
                                onDraftChange { it.copy(reminderAtUtc = nowUtcProvider() + mins * 60_000L) }
                            },
                        )
                    }
                }
            }

            // Queue into Focus toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Schedule into Focus",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Queue directly into today's Work Segmenter",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                }
                TuduSwitch(
                    checked = draft.scheduleIntoFocus,
                    onCheckedChange = { checked -> onDraftChange { it.copy(scheduleIntoFocus = checked) } },
                )
            }
        }

        // Primary Save CTA
        TuduButton(
            text = when {
                isEditing -> "Save Changes"
                draft.scheduleIntoFocus -> "Add & Queue in Focus"
                else -> "Add Task"
            },
            style = TuduButtonStyle.PRIMARY_MONOCHROME,
            enabled = draft.title.isNotBlank(),
            onClick = onSave,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}
