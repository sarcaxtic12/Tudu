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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduTopUtilityBar
import com.hyder.tudu.core.designsystem.pillPressFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskSubtask

/**
 * Tab 1 — Tasks Screen modeled directly on Stitch's `tudu_tasks` calm matte-2D hierarchy.
 * - Slim top bar: Date + tabular completion ratio, frosted Filter pill, circular Settings button.
 * - Pinned High-Priority zone at top (subtle muted amber pin + "High" micro-pill, capped at 3 with expander).
 * - Today (including overdue/rolled-over recurring tasks and crossed-out completed-today tasks) + Upcoming groups.
 * - Collapsed Midnight Auto-Archive summary pill at the bottom of the list.
 */
@Composable
fun TasksScreen(
    state: TasksUiState,
    haptics: AppHaptics?,
    onOpenSettings: () -> Unit,
    onToggleFilterDrawer: () -> Unit,
    onSelectPriorityFilter: (TaskPriority?) -> Unit,
    onSelectTagFilter: (String?) -> Unit,
    onToggleOverdueFilter: () -> Unit,
    onToggleShowCompletedToday: () -> Unit,
    onClearFilters: () -> Unit,
    onToggleShowAllPinned: () -> Unit,
    onToggleExpandTask: (String) -> Unit,
    onToggleCompleteTask: (String) -> Unit,
    onToggleSubtask: (String, String) -> Unit,
    onTogglePinTask: (String) -> Unit,
    onMoveTask: (List<String>, String, Int) -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onStartFocusNow: (TaskItem) -> Unit,
    onQueueInFocus: (TaskItem) -> Unit,
    onOpenArchive: () -> Unit,
    onQuickAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val visiblePinned = if (state.showAllPinned) state.pinnedTasks else state.pinnedTasks.take(3)
    val hiddenPinnedCount = (state.pinnedTasks.size - visiblePinned.size).coerceAtLeast(0)
    val pinnedIds = remember(state.pinnedTasks) { state.pinnedTasks.map { it.id } }
    val todayIds = remember(state.todayTasks) { state.todayTasks.map { it.id } }

    Column(modifier = modifier.fillMaxSize()) {
        // Slim Top Utility Bar matching tudu_tasks/code.html
        TuduTopUtilityBar(
            title = state.headerDateLabel,
            onSettingsClick = onOpenSettings,
            leadingContent = {
                BasicText(
                    text = state.headerDateLabel,
                    style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                )
                BasicText(
                    text = "${state.completedTodayCount}/${state.totalTodayCount}",
                    style = AppTheme.typography.labelMd.tabular().copy(color = colors.textMuted),
                )
            },
            trailingActions = {
                val filterActive = state.filter.activeFilterCount > 0
                TuduPill(
                    onClick = onToggleFilterDrawer,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    leadingGlyph = TuduIconGlyph.FILTER,
                    badgeDot = filterActive,
                    selected = state.showFilterDrawer || filterActive,
                    animationPreset = PillAnimationPreset.POP,
                    contentDescription = "Filter tasks",
                )
            },
        )

        // Collapsible Filter Chip Drawer
        AnimatedVisibility(
            visible = state.showFilterDrawer,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            TaskFilterDrawer(
                filter = state.filter,
                availableTags = state.availableTags,
                onSelectPriority = onSelectPriorityFilter,
                onSelectTag = onSelectTagFilter,
                onToggleOverdue = onToggleOverdueFilter,
                onToggleShowCompleted = onToggleShowCompletedToday,
                onClear = onClearFilters,
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 12.dp,
                bottom = 240.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Section 1: Pinned Priority Zone
            if (visiblePinned.isNotEmpty()) {
                item(key = "header_pinned") {
                    SectionHeaderRow(
                        title = "PINNED PRIORITY",
                        count = state.pinnedTasks.size,
                    )
                }
                items(visiblePinned, key = { "pinned_${it.id}" }) { task ->
                    val expanded = task.id in state.expandedTaskIds
                    val index = pinnedIds.indexOf(task.id)
                    PinnedPriorityTaskCard(
                        task = task,
                        todayLogicalDate = state.todayLogicalDate,
                        expanded = expanded,
                        canMoveUp = index > 0,
                        canMoveDown = index in 0 until pinnedIds.lastIndex,
                        onToggleExpand = { onToggleExpandTask(task.id) },
                        onToggleComplete = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onToggleCompleteTask(task.id)
                        },
                        onToggleSubtask = { subId ->
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onToggleSubtask(task.id, subId)
                        },
                        onStartFocus = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onStartFocusNow(task)
                        },
                        onQueueFocus = {
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onQueueInFocus(task)
                        },
                        onUnpin = { onTogglePinTask(task.id) },
                        onMoveUp = { onMoveTask(pinnedIds, task.id, -1) },
                        onMoveDown = { onMoveTask(pinnedIds, task.id, 1) },
                        onEdit = { onEditTask(task) },
                        onDelete = { onDeleteTask(task.id) },
                    )
                }
                if (hiddenPinnedCount > 0 || (state.showAllPinned && state.pinnedTasks.size > 3)) {
                    item(key = "pinned_expander") {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TuduPill(
                                onClick = onToggleShowAllPinned,
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                label = if (state.showAllPinned) "Show fewer pinned" else "+$hiddenPinnedCount more pinned",
                            )
                        }
                    }
                }
            }

            // Section 2: Today Group
            item(key = "header_today") {
                SectionHeaderRow(
                    title = "TODAY",
                    count = state.todayTasks.size,
                )
            }
            if (state.todayTasks.isEmpty() && state.pinnedTasks.isEmpty()) {
                item(key = "empty_today") {
                    TuduMatteCard(containerColor = colors.bgSurface1) {
                        BasicText(
                            text = "Clear slate for today",
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = "Tap the + button below to capture your next priority or schedule a Focus block.",
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        TuduButton(
                            text = "Add first task",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            leadingGlyph = TuduIconGlyph.PLUS,
                            onClick = onQuickAddClick,
                        )
                    }
                }
            } else if (state.todayTasks.isNotEmpty()) {
                item(key = "today_group_card") {
                    GroupedTaskMatteCard(
                        tasks = state.todayTasks,
                        sectionIds = todayIds,
                        todayLogicalDate = state.todayLogicalDate,
                        expandedIds = state.expandedTaskIds,
                        haptics = haptics,
                        onToggleExpand = onToggleExpandTask,
                        onToggleComplete = onToggleCompleteTask,
                        onToggleSubtask = onToggleSubtask,
                        onTogglePin = onTogglePinTask,
                        onMoveTask = onMoveTask,
                        onEditTask = onEditTask,
                        onDeleteTask = onDeleteTask,
                        onStartFocusNow = onStartFocusNow,
                        onQueueInFocus = onQueueInFocus,
                    )
                }
            }

            // Section 3: Upcoming Group
            if (state.upcomingTasks.isNotEmpty()) {
                item(key = "header_upcoming") {
                    SectionHeaderRow(
                        title = "UPCOMING",
                        count = state.upcomingTasks.size,
                    )
                }
                item(key = "upcoming_group_card") {
                    val upcomingIds = state.upcomingTasks.map { it.id }
                    GroupedTaskMatteCard(
                        tasks = state.upcomingTasks,
                        sectionIds = upcomingIds,
                        todayLogicalDate = state.todayLogicalDate,
                        expandedIds = state.expandedTaskIds,
                        haptics = haptics,
                        onToggleExpand = onToggleExpandTask,
                        onToggleComplete = onToggleCompleteTask,
                        onToggleSubtask = onToggleSubtask,
                        onTogglePin = onTogglePinTask,
                        onMoveTask = onMoveTask,
                        onEditTask = onEditTask,
                        onDeleteTask = onDeleteTask,
                        onStartFocusNow = onStartFocusNow,
                        onQueueInFocus = onQueueInFocus,
                    )
                }
            }

            // Footer: Collapsed Midnight Auto-Archive Summary Pill
            item(key = "archive_summary_pill") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TuduPill(
                        onClick = onOpenArchive,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.TONAL,
                        leadingGlyph = TuduIconGlyph.ARCHIVE,
                        label = state.archiveSummary.formatText(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    count: Int,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = title,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
        )
        BasicText(
            text = count.toString(),
            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
        )
    }
}

private enum class TaskStatusFilterOption(
    val label: String,
    val overdueOnly: Boolean,
    val showCompletedToday: Boolean,
) {
    ALL("All", overdueOnly = false, showCompletedToday = true),
    OVERDUE_ONLY("Overdue only", overdueOnly = true, showCompletedToday = true),
    OPEN_ONLY("Hide done", overdueOnly = false, showCompletedToday = false),
    OVERDUE_OPEN("Overdue & open", overdueOnly = true, showCompletedToday = false),
}

private fun taskPriorityLabel(priority: TaskPriority): String = when (priority) {
    TaskPriority.LOW -> "Low"
    TaskPriority.NORMAL -> "Normal"
    TaskPriority.MEDIUM -> "Medium"
    TaskPriority.HIGH -> "High"
}

@Composable
private fun TaskFilterDrawer(
    filter: TaskFilterState,
    availableTags: List<String>,
    onSelectPriority: (TaskPriority?) -> Unit,
    onSelectTag: (String?) -> Unit,
    onToggleOverdue: () -> Unit,
    onToggleShowCompleted: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = AppTheme.colors
    val currentStatus = TaskStatusFilterOption.entries.firstOrNull {
        it.overdueOnly == filter.overdueOnly && it.showCompletedToday == filter.showCompletedToday
    } ?: TaskStatusFilterOption.ALL

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bgSurfaceLow.copy(alpha = 0.90f))
            .border(1.dp, colors.borderHairline)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduDropdown(
                selected = filter.priority,
                options = TaskPriority.entries,
                optionLabel = ::taskPriorityLabel,
                onSelect = { chosen ->
                    if (chosen != filter.priority) {
                        onSelectPriority(chosen)
                    }
                },
                prefixLabel = "Priority",
                noneLabel = "All",
                allowNone = true,
                size = TuduPillSize.SM,
                fillWidth = true,
                modifier = Modifier.weight(1f),
            )
            TuduDropdown(
                selected = currentStatus,
                options = TaskStatusFilterOption.entries,
                optionLabel = { it.label },
                onSelect = { chosen ->
                    if (chosen != null) {
                        if (chosen.overdueOnly != filter.overdueOnly) onToggleOverdue()
                        if (chosen.showCompletedToday != filter.showCompletedToday) onToggleShowCompleted()
                    }
                },
                prefixLabel = "Status",
                size = TuduPillSize.SM,
                fillWidth = true,
                modifier = Modifier.weight(1f),
            )
        }

        if (availableTags.isNotEmpty() || filter.activeFilterCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (availableTags.isNotEmpty()) {
                    TuduDropdown(
                        selected = filter.tag,
                        options = availableTags,
                        optionLabel = { it },
                        onSelect = { chosen ->
                            if (chosen != filter.tag) {
                                onSelectTag(chosen)
                            }
                        },
                        prefixLabel = "Tag",
                        noneLabel = "All",
                        allowNone = true,
                        size = TuduPillSize.SM,
                        fillWidth = true,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                if (filter.activeFilterCount > 0) {
                    TuduPill(
                        onClick = onClear,
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.OUTLINED,
                        leadingGlyph = TuduIconGlyph.CLOSE,
                        label = "Clear filters",
                    )
                }
            }
        }
    }
}

@Composable
private fun PinnedPriorityTaskCard(
    task: TaskItem,
    todayLogicalDate: String,
    expanded: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleExpand: () -> Unit,
    onToggleComplete: () -> Unit,
    onToggleSubtask: (String) -> Unit,
    onStartFocus: () -> Unit,
    onQueueFocus: () -> Unit,
    onUnpin: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AppTheme.colors
    val isOverdue = TaskLifecycleEngine.isOverdue(task.status, task.dueLocalDate, todayLogicalDate)
    val completedSubs = task.subtasks.count { it.completed }

    TuduMatteCard(
        containerColor = colors.bgSurface1,
        accentRailColor = colors.priorityPin,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleExpand,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TaskCheckRing(checked = task.isCompleted, onClick = onToggleComplete)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(
                    text = task.title,
                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TuduChip(
                        text = "High",
                        style = TuduChipStyle.PRIORITY_PIN,
                        leadingGlyph = TuduIconGlyph.PIN,
                    )
                    if (isOverdue) {
                        TuduChip(text = "Overdue", style = TuduChipStyle.OVERDUE)
                    }
                    if (task.subtasks.isNotEmpty()) {
                        BasicText(
                            text = "$completedSubs/${task.subtasks.size} subtasks",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                        )
                    }
                    if (task.recurrence != null) {
                        TuduIcon(glyph = TuduIconGlyph.REPEAT, tint = colors.textMuted, size = 13.dp)
                    }
                    if (task.reminderAtUtc != null) {
                        TuduIcon(glyph = TuduIconGlyph.BELL, tint = colors.priorityPin, size = 13.dp)
                    }
                }
            }
            if (!expanded && task.estimatedSec != null) {
                BasicText(
                    text = TaskLifecycleEngine.formatDurationCompact(task.estimatedSec.toLong()),
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!task.notes.isNullOrBlank()) {
                    BasicText(
                        text = task.notes,
                        style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        modifier = Modifier.padding(start = 32.dp),
                    )
                }

                if (task.subtasks.isNotEmpty()) {
                    SubtaskChecklist(
                        subtasks = task.subtasks,
                        onToggleSubtask = onToggleSubtask,
                    )
                }

                if (task.tags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(start = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        task.tags.take(3).forEach { tag ->
                            TuduChip(text = tag, style = TuduChipStyle.NEUTRAL)
                        }
                    }
                }

                // Footer row: Due & Est on left, solid monochrome Start Focus CTA on right (Stitch tudu_tasks)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val metaParts = buildList {
                        task.dueLocalDate?.let { d ->
                            add(if (d == todayLogicalDate) "Due Today" else "Due ${TasksViewModel.formatHeaderDate(d)}")
                        }
                        task.estimatedSec?.let { add("Est ${TaskLifecycleEngine.formatDurationCompact(it.toLong())}") }
                    }
                    BasicText(
                        text = metaParts.joinToString(" · ").ifEmpty { "Ready for Focus" },
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                        modifier = Modifier.weight(1f),
                    )
                    TuduButton(
                        text = "Start Focus",
                        style = TuduButtonStyle.PRIMARY_MONOCHROME,
                        leadingGlyph = TuduIconGlyph.PLAY,
                        onClick = onStartFocus,
                    )
                }

                // Quiet utility actions row
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TuduPill(onClick = onQueueFocus, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "Queue Focus")
                    TuduPill(onClick = onEdit, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, leadingGlyph = TuduIconGlyph.EDIT, label = "Edit")
                    TuduPill(onClick = onUnpin, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "Unpin")
                    if (canMoveUp) TuduPill(onClick = onMoveUp, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "Move Up")
                    if (canMoveDown) TuduPill(onClick = onMoveDown, size = TuduPillSize.SM, variant = TuduPillVariant.TONAL, label = "Move Down")
                    TuduPill(onClick = onDelete, size = TuduPillSize.SM, variant = TuduPillVariant.DANGER, leadingGlyph = TuduIconGlyph.TRASH, label = "Delete")
                }
            }
        }
    }
}

@Composable
private fun GroupedTaskMatteCard(
    tasks: List<TaskItem>,
    sectionIds: List<String>,
    todayLogicalDate: String,
    expandedIds: Set<String>,
    haptics: AppHaptics?,
    onToggleExpand: (String) -> Unit,
    onToggleComplete: (String) -> Unit,
    onToggleSubtask: (String, String) -> Unit,
    onTogglePin: (String) -> Unit,
    onMoveTask: (List<String>, String, Int) -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onStartFocusNow: (TaskItem) -> Unit,
    onQueueInFocus: (TaskItem) -> Unit,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        containerColor = colors.bgSurface1,
        contentPadding = 0.dp,
    ) {
        tasks.forEachIndexed { index, task ->
            val expanded = task.id in expandedIds
            val isOverdue = TaskLifecycleEngine.isOverdue(task.status, task.dueLocalDate, todayLogicalDate)
            val completedSubs = task.subtasks.count { it.completed }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onToggleExpand(task.id) },
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TaskCheckRing(
                        checked = task.isCompleted,
                        onClick = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onToggleComplete(task.id)
                        },
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = task.title,
                                style = AppTheme.typography.bodyMd.copy(
                                    color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
                                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                                ),
                                maxLines = if (expanded) 3 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isOverdue) {
                                    TuduChip(text = "Overdue", style = TuduChipStyle.OVERDUE)
                                }
                                if (task.recurrence != null) {
                                    TuduIcon(glyph = TuduIconGlyph.REPEAT, tint = colors.textMuted, size = 14.dp)
                                }
                                if (task.reminderAtUtc != null && task.isOpen) {
                                    TuduIcon(glyph = TuduIconGlyph.BELL, tint = colors.textSecondary, size = 14.dp)
                                }
                            }
                        }

                        // Metadata chips row (tags capped cleanly to 2 at rest)
                        val visibleTags = task.tags.take(2)
                        val extraTagCount = (task.tags.size - visibleTags.size).coerceAtLeast(0)
                        val hasMeta = visibleTags.isNotEmpty() || task.estimatedSec != null ||
                            task.dueLocalDate != null || task.subtasks.isNotEmpty()
                        if (hasMeta) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                visibleTags.forEach { tag ->
                                    TuduChip(text = tag, style = TuduChipStyle.NEUTRAL)
                                }
                                if (extraTagCount > 0) {
                                    TuduChip(text = "+$extraTagCount", style = TuduChipStyle.NEUTRAL)
                                }
                                task.estimatedSec?.let { est ->
                                    TuduChip(
                                        text = TaskLifecycleEngine.formatDurationCompact(est.toLong()),
                                        style = TuduChipStyle.NEUTRAL,
                                    )
                                }
                                task.dueLocalDate?.takeIf { it != todayLogicalDate }?.let { due ->
                                    TuduChip(
                                        text = TasksViewModel.formatHeaderDate(due),
                                        style = if (isOverdue) TuduChipStyle.OVERDUE else TuduChipStyle.NEUTRAL,
                                    )
                                }
                                if (task.subtasks.isNotEmpty()) {
                                    BasicText(
                                        text = "$completedSubs/${task.subtasks.size}",
                                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!task.notes.isNullOrBlank()) {
                            BasicText(
                                text = task.notes,
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                                modifier = Modifier.padding(start = 32.dp),
                            )
                        }
                        if (task.subtasks.isNotEmpty()) {
                            SubtaskChecklist(
                                subtasks = task.subtasks,
                                onToggleSubtask = { subId ->
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    onToggleSubtask(task.id, subId)
                                },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (task.isOpen) {
                                TuduPill(
                                    onClick = { onStartFocusNow(task) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.GLASS,
                                    leadingGlyph = TuduIconGlyph.PLAY,
                                    label = "Start Focus",
                                    animationPreset = PillAnimationPreset.POP,
                                )
                                TuduPill(
                                    onClick = { onQueueInFocus(task) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    label = "Queue",
                                )
                                TuduPill(
                                    onClick = { onTogglePin(task.id) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    leadingGlyph = TuduIconGlyph.PIN,
                                    label = "Pin High",
                                    contentColor = colors.priorityPin,
                                )
                            }
                            TuduPill(
                                onClick = { onEditTask(task) },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                leadingGlyph = TuduIconGlyph.EDIT,
                                label = "Edit",
                            )
                            if (index > 0 && task.isOpen) {
                                TuduPill(
                                    onClick = { onMoveTask(sectionIds, task.id, -1) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    label = "Up",
                                )
                            }
                            if (index < tasks.lastIndex && task.isOpen) {
                                TuduPill(
                                    onClick = { onMoveTask(sectionIds, task.id, 1) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    label = "Down",
                                )
                            }
                            TuduPill(
                                onClick = { onDeleteTask(task.id) },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.DANGER,
                                leadingGlyph = TuduIconGlyph.TRASH,
                                label = "Delete",
                            )
                        }
                    }
                }
            }

            if (index < tasks.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.borderHairline),
                )
            }
        }
    }
}

@Composable
private fun SubtaskChecklist(
    subtasks: List<TaskSubtask>,
    onToggleSubtask: (String) -> Unit,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 15.dp)
            .drawBehind {
                drawLine(
                    color = colors.borderHairline,
                    start = Offset(0f, 0f),
                    end = Offset(0f, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(start = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        subtasks.forEach { st ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onToggleSubtask(st.id) },
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(
                            if (st.completed) colors.primaryAction else androidx.compose.ui.graphics.Color.Transparent,
                            CircleShape,
                        )
                        .border(
                            1.5.dp,
                            if (st.completed) colors.primaryAction else colors.textMuted.copy(alpha = 0.55f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (st.completed) {
                        TuduIcon(glyph = TuduIconGlyph.CHECK, tint = colors.onPrimaryAction, size = 10.dp)
                    }
                }
                BasicText(
                    text = st.title,
                    style = AppTheme.typography.bodySm.copy(
                        color = if (st.completed) colors.textMuted else colors.textSecondary,
                        textDecoration = if (st.completed) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TaskCheckRing(
    checked: Boolean,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(AppTheme.spacing.minTouchTarget)
            .pillPressFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    if (checked) colors.primaryAction else androidx.compose.ui.graphics.Color.Transparent,
                    CircleShape,
                )
                .border(
                    1.5.dp,
                    if (checked) colors.primaryAction else colors.textMuted.copy(alpha = 0.65f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                TuduIcon(glyph = TuduIconGlyph.CHECK, tint = colors.onPrimaryAction, size = 12.dp)
            }
        }
    }
}
