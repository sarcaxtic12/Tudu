package com.hyder.tudu.feature.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChipFlowRow
import com.hyder.tudu.core.designsystem.TuduFrostedGlassSurface
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSubtaskConnectorRow
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTagChip
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.LocalGlassClarity
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.matteSurface
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.tactile.compose.overlay.LocalTuduModalOverlayHost
import com.hyder.tudu.tactile.compose.overlay.TuduAnchoredDropdownOverlay
import com.hyder.tudu.tactile.compose.shape.ProvideConcentricContainerRadius
import com.hyder.tudu.tactile.tokens.TactileTokens

/**
 * Tab 1 — Tasks Screen matching Stitch screens 01, 02, and 10:
 * - Sticky header: "Tasks" (`headlineLg`), logical date (`Dec 20`, `tnum`), right `Filter` pill
 *   opening a frosted filter popover (priority, tag, show completed).
 * - Pill-shaped (`CircleShape`) task rows with circular checkbox (`sagePositive` when completed),
 *   title + Focus/due/subtask subtitle, semantic priority badge (`High`/`Med`), and `tnum` duration.
 * - Two-tap subtask interaction: 1st tap on a task with subtasks highlights the pill and expands
 *   `TuduSubtaskConnectorRow` (`↳`) toggleable pills; 2nd tap opens Edit Task. Tasks with zero
 *   subtasks open Edit Task directly on 1st tap.
 * - Collapsible `Yesterday Archive · N archived` Est-vs-Act accordion with paired horizontal bars
 *   (`sagePositive` actual fill) + subtle "View full archive" pill.
 */
@Composable
fun TasksScreen(
    state: TasksUiState,
    activeFocusTaskId: String?,
    haptics: AppHaptics?,
    onToggleFilterMenu: () -> Unit,
    onCloseFilterMenu: () -> Unit,
    onSelectPriorityFilter: (TaskPriority?) -> Unit,
    onSelectTagFilter: (String?) -> Unit,
    onToggleShowCompleted: () -> Unit,
    onClearFilters: () -> Unit,
    onTaskRowClick: (TaskItem) -> Unit,
    onToggleCompleteTask: (String) -> Unit,
    onToggleSubtask: (String, String) -> Unit,
    onToggleYesterdayArchive: () -> Unit,
    onOpenFullArchive: () -> Unit,
    onQuickAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors

    Column(modifier = modifier.fillMaxSize()) {
        // Sticky Header
        TasksHeaderBar(
            dateLabel = state.headerDateLabel,
            activeFilterCount = state.activeFilterCount,
            isFilterMenuOpen = state.isFilterMenuOpen,
            activePriorityFilter = state.activePriorityFilter,
            activeTagFilter = state.activeTagFilter,
            showCompleted = state.showCompleted,
            availableTags = state.availableTags,
            onToggleFilterMenu = onToggleFilterMenu,
            onCloseFilterMenu = onCloseFilterMenu,
            onSelectPriorityFilter = onSelectPriorityFilter,
            onSelectTagFilter = onSelectTagFilter,
            onToggleShowCompleted = onToggleShowCompleted,
            onClearFilters = onClearFilters,
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 16.dp,
                bottom = 220.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hasAnyVisibleTasks = state.displayTodayTasks.isNotEmpty() ||
                state.upcomingTasks.isNotEmpty() ||
                state.noDueDateTasks.isNotEmpty()

            if (!hasAnyVisibleTasks) {
                item(key = "empty_today") {
                    TuduMatteCard(containerColor = colors.bgSurface1) {
                        BasicText(
                            text = if (state.activeFilterCount > 0) "No tasks match your filters" else "Clear slate",
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = if (state.activeFilterCount > 0) {
                                "Try clearing a priority or tag filter to see all tasks."
                            } else {
                                "Tap the + button below to capture your next priority or schedule a Focus block."
                            },
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        if (state.activeFilterCount > 0) {
                            TuduButton(
                                text = "Clear filters",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                onClick = onClearFilters,
                            )
                        } else {
                            TuduButton(
                                text = "Add first task",
                                style = TuduButtonStyle.SECONDARY_GLASS,
                                leadingGlyph = TuduIconGlyph.PLUS,
                                onClick = onQuickAddClick,
                            )
                        }
                    }
                }
            }

            // Dynamic Today Section (only tasks due today / overdue or completed today)
            if (state.displayTodayTasks.isNotEmpty()) {
                item(key = "section_today_header") {
                    TasksSectionHeader(
                        title = "Today",
                        countLabel = formatTaskCount(state.displayTodayTasks.size),
                    )
                }
                items(
                    items = state.displayTodayTasks,
                    key = { "today_${it.id}" },
                ) { task ->
                    val isExpanded = state.expandedTaskId == task.id && task.subtasks.isNotEmpty()
                    val isActiveInFocus = activeFocusTaskId != null && task.id == activeFocusTaskId && task.isOpen
                    TaskPillRowWithSubtasks(
                        task = task,
                        todayLogicalDate = state.todayLogicalDate,
                        isExpanded = isExpanded,
                        isActiveInFocus = isActiveInFocus,
                        haptics = haptics,
                        onRowClick = { onTaskRowClick(task) },
                        onToggleComplete = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onToggleCompleteTask(task.id)
                        },
                        onToggleSubtask = { subId ->
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onToggleSubtask(task.id, subId)
                        },
                    )
                }
            }

            // Dynamic Future Section (tasks scheduled after today)
            if (state.upcomingTasks.isNotEmpty()) {
                item(key = "section_upcoming_header") {
                    TasksSectionHeader(
                        title = "Future",
                        countLabel = formatTaskCount(state.upcomingTasks.size),
                    )
                }
                items(
                    items = state.upcomingTasks,
                    key = { "upcoming_${it.id}" },
                ) { task ->
                    val isExpanded = state.expandedTaskId == task.id && task.subtasks.isNotEmpty()
                    val isActiveInFocus = activeFocusTaskId != null && task.id == activeFocusTaskId && task.isOpen
                    TaskPillRowWithSubtasks(
                        task = task,
                        todayLogicalDate = state.todayLogicalDate,
                        isExpanded = isExpanded,
                        isActiveInFocus = isActiveInFocus,
                        haptics = haptics,
                        onRowClick = { onTaskRowClick(task) },
                        onToggleComplete = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onToggleCompleteTask(task.id)
                        },
                        onToggleSubtask = { subId ->
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onToggleSubtask(task.id, subId)
                        },
                    )
                }
            }

            // Dynamic No Due Date Section (undated tasks)
            if (state.noDueDateTasks.isNotEmpty()) {
                item(key = "section_no_due_date_header") {
                    TasksSectionHeader(
                        title = "No due date",
                        countLabel = formatTaskCount(state.noDueDateTasks.size),
                    )
                }
                items(
                    items = state.noDueDateTasks,
                    key = { "nodate_${it.id}" },
                ) { task ->
                    val isExpanded = state.expandedTaskId == task.id && task.subtasks.isNotEmpty()
                    val isActiveInFocus = activeFocusTaskId != null && task.id == activeFocusTaskId && task.isOpen
                    TaskPillRowWithSubtasks(
                        task = task,
                        todayLogicalDate = state.todayLogicalDate,
                        isExpanded = isExpanded,
                        isActiveInFocus = isActiveInFocus,
                        haptics = haptics,
                        onRowClick = { onTaskRowClick(task) },
                        onToggleComplete = {
                            haptics?.perform(HapticCue.CONFIRM)
                            onToggleCompleteTask(task.id)
                        },
                        onToggleSubtask = { subId ->
                            haptics?.perform(HapticCue.SEGMENT_TICK)
                            onToggleSubtask(task.id, subId)
                        },
                    )
                }
            }

            // Collapsible Yesterday Archive Accordion
            item(key = "yesterday_archive_accordion") {
                YesterdayArchiveAccordion(
                    items = state.yesterdayArchivedTasks,
                    totalLocalArchivedCount = state.archivedTasksLocal.size,
                    expanded = state.isYesterdayArchiveExpanded,
                    onToggleExpanded = onToggleYesterdayArchive,
                    onOpenFullArchive = onOpenFullArchive,
                )
            }
        }
    }
}

@Composable
private fun TasksHeaderBar(
    dateLabel: String,
    activeFilterCount: Int,
    isFilterMenuOpen: Boolean,
    activePriorityFilter: TaskPriority?,
    activeTagFilter: String?,
    showCompleted: Boolean,
    availableTags: List<String>,
    onToggleFilterMenu: () -> Unit,
    onCloseFilterMenu: () -> Unit,
    onSelectPriorityFilter: (TaskPriority?) -> Unit,
    onSelectTagFilter: (String?) -> Unit,
    onToggleShowCompleted: () -> Unit,
    onClearFilters: () -> Unit,
) {
    val colors = AppTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bgCanvas.copy(alpha = 0.92f))
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = "Tasks",
                    style = AppTheme.typography.headlineLg.copy(color = colors.textPrimary),
                )
                BasicText(
                    text = dateLabel,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                )
            }

            var filterAnchorBounds by remember { mutableStateOf(Rect.Zero) }
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val bounds = coords.boundsInRoot()
                        if (filterAnchorBounds != bounds) {
                            filterAnchorBounds = bounds
                        }
                    }
                },
            ) {
                val filterActive = activeFilterCount > 0
                TuduPill(
                    onClick = onToggleFilterMenu,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    leadingGlyph = TuduIconGlyph.FILTER,
                    label = if (filterActive) "Filter ($activeFilterCount)" else "Filter",
                    badgeDot = filterActive,
                    selected = isFilterMenuOpen || filterActive,
                    animationPreset = PillAnimationPreset.POP,
                    contentDescription = "Filter tasks",
                )

                if (isFilterMenuOpen) {
                    val filterMenuContent: @Composable () -> Unit = {
                        val currentClarity = LocalGlassClarity.current
                        val popoverClarity = if (currentClarity == GlassClarity.REGULAR) {
                            GlassClarity.TINTED
                        } else {
                            currentClarity
                        }
                        CompositionLocalProvider(LocalGlassClarity provides popoverClarity) {
                            ProvideConcentricContainerRadius(TactileTokens.RadiusDp.popover.dp) {
                                TuduFrostedGlassSurface(
                                    modifier = Modifier.width(292.dp),
                                    shape = AppTheme.shapes.popover,
                                    baseColor = colors.glassDockBase,
                                    rimColor = colors.borderOutline,
                                    blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                                    cornerRadius = TactileTokens.RadiusDp.popover.dp,
                                    contentAlignment = Alignment.TopStart,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            BasicText(
                                                text = "Filter tasks",
                                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                            )
                                            if (filterActive) {
                                                TuduPill(
                                                    onClick = onClearFilters,
                                                    size = TuduPillSize.SM,
                                                    variant = TuduPillVariant.GHOST,
                                                    label = "Reset",
                                                    compactVerticalApron = true,
                                                )
                                            }
                                        }

                                        // Priority Filter Pill Switcher (latest pill-in-a-pill engine)
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            BasicText(
                                                text = "Priority",
                                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                            )
                                            val priorityOptions = remember { listOf<TaskPriority?>(null) + TaskPriority.entries }
                                            TuduSegmentedSwitcher(
                                                options = priorityOptions,
                                                selectedOption = activePriorityFilter,
                                                onSelect = onSelectPriorityFilter,
                                                labelFor = { it?.label ?: "All" },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }

                                        // Tag Filter Row
                                        if (availableTags.isNotEmpty()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BasicText(
                                                    text = "Tag",
                                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                                )
                                                TuduChipFlowRow(
                                                    horizontalSpacing = 6.dp,
                                                    verticalSpacing = 6.dp,
                                                ) {
                                                    TuduTagChip(
                                                        label = "Any",
                                                        selected = activeTagFilter == null,
                                                        onClick = { onSelectTagFilter(null) },
                                                    )
                                                    availableTags.take(10).forEach { tag ->
                                                        TuduTagChip(
                                                            label = tag,
                                                            selected = activeTagFilter == tag,
                                                            onClick = { onSelectTagFilter(tag) },
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Show Completed Toggle
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            BasicText(
                                                text = "Show completed",
                                                style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                                            )
                                            TuduSwitch(
                                                checked = showCompleted,
                                                onCheckedChange = { onToggleShowCompleted() },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (LocalTuduModalOverlayHost.current != null && filterAnchorBounds != Rect.Zero) {
                        TuduAnchoredDropdownOverlay(
                            anchorBoundsInRoot = filterAnchorBounds,
                            onDismissRequest = onCloseFilterMenu,
                            content = filterMenuContent,
                        )
                    } else {
                        val offsetY = with(LocalDensity.current) { 52.dp.roundToPx() }
                        Popup(
                            alignment = Alignment.TopEnd,
                            offset = IntOffset(0, offsetY),
                            onDismissRequest = onCloseFilterMenu,
                            properties = PopupProperties(focusable = true),
                        ) {
                            filterMenuContent()
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.borderHairline),
        )
    }
}

@Composable
private fun TasksSectionHeader(
    title: String,
    countLabel: String,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = title,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
        )
        BasicText(
            text = countLabel,
            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
        )
    }
}

@Composable
private fun TaskPillRowWithSubtasks(
    task: TaskItem,
    todayLogicalDate: String,
    isExpanded: Boolean,
    isActiveInFocus: Boolean,
    haptics: AppHaptics?,
    onRowClick: () -> Unit,
    onToggleComplete: () -> Unit,
    onToggleSubtask: (String) -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember(task.id) { MutableInteractionSource() }
    val rowBg = if (isExpanded) colors.bgSurface2 else colors.bgSurface1
    val rowBorder = if (isExpanded) colors.borderOutline else colors.borderHairline

    val subtitleText = remember(task, todayLogicalDate, isActiveInFocus) {
        buildTaskSubtitle(
            task = task,
            todayLogicalDate = todayLogicalDate,
            isActiveInFocus = isActiveInFocus,
        )
    }
    val subtitleColor = when {
        isActiveInFocus -> colors.slateFocus
        TaskLifecycleEngine.isOverdue(task.status, task.dueLocalDate, todayLogicalDate) -> colors.alertAccent
        else -> colors.textMuted
    }

    val durationLabel = remember(task.estimatedSec, task.actualFocusSec, task.isCompleted, task.hasFocusSessions) {
        when {
            task.isCompleted && task.hasFocusSessions -> TaskLifecycleEngine.formatDurationCompact(task.actualFocusSec)
            task.estimatedSec != null && task.estimatedSec > 0 -> TaskLifecycleEngine.formatDurationCompact(task.estimatedSec.toLong())
            else -> null
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .pillMotionFeedback(
                    interactionSource = interactionSource,
                    preset = PillAnimationPreset.SETTLE,
                    shape = CircleShape,
                )
                .clip(CircleShape)
                .background(rowBg, CircleShape)
                .border(1.dp, rowBorder, CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        onRowClick()
                    },
                )
                .padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TaskCircularCheckbox(
                checked = task.isCompleted,
                onClick = onToggleComplete,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(
                    text = task.title,
                    style = AppTheme.typography.titleMd.copy(
                        color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitleText != null) {
                    BasicText(
                        text = subtitleText,
                        style = AppTheme.typography.bodySm.tabular().copy(color = subtitleColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!task.isCompleted && (task.priority != TaskPriority.NONE || durationLabel != null)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (task.priority == TaskPriority.HIGH) {
                        PriorityMicroBadge(
                            label = "High",
                            containerColor = colors.priorityContainer,
                            contentColor = colors.priorityAccent,
                        )
                    } else if (task.priority == TaskPriority.MEDIUM) {
                        PriorityMicroBadge(
                            label = "Med",
                            containerColor = colors.slateContainer,
                            contentColor = colors.slateFocus,
                        )
                    }
                    if (durationLabel != null) {
                        BasicText(
                            text = durationLabel,
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                        )
                    }
                }
            }
        }

        // Expanded Subtasks (revealed on 1st tap for tasks with subtasks)
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                task.subtasks.forEach { subtask ->
                    TuduSubtaskConnectorRow(
                        text = subtask.title,
                        completed = subtask.completed,
                        onToggle = { onToggleSubtask(subtask.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskCircularCheckbox(
    checked: Boolean,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = if (checked) "Completed" else "Mark task complete" }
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
                    if (checked) colors.sagePositive else Color.Transparent,
                    CircleShape,
                )
                .border(
                    width = 1.5.dp,
                    color = if (checked) colors.sagePositive else colors.borderOutline,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                TuduIcon(
                    glyph = TuduIconGlyph.CHECK,
                    tint = colors.onPrimaryAction,
                    size = 12.dp,
                )
            }
        }
    }
}

@Composable
private fun PriorityMicroBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = contentColor),
            maxLines = 1,
        )
    }
}

@Composable
private fun YesterdayArchiveAccordion(
    items: List<YesterdayArchiveItem>,
    totalLocalArchivedCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenFullArchive: () -> Unit,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Collapsible Header Trigger
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .matteSurface(
                    shape = AppTheme.shapes.card,
                    containerColor = colors.bgSurface1,
                    borderColor = if (expanded) colors.borderOutline else colors.borderHairline,
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggleExpanded,
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "Yesterday Archive",
                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                )
                BasicText(
                    text = "· ${items.size} archived",
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                )
            }
            TuduIcon(
                glyph = if (expanded) TuduIconGlyph.CHEVRON_UP else TuduIconGlyph.CHEVRON_DOWN,
                tint = colors.textMuted,
                size = 18.dp,
            )
        }

        // Expanded Panel (Est vs Act paired horizontal bars)
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            TuduMatteCard(containerColor = colors.bgSurface1) {
                if (items.isEmpty()) {
                    BasicText(
                        text = if (totalLocalArchivedCount > 0) {
                            "No tasks archived from yesterday."
                        } else {
                            "Completed tasks archive here after your logical day cutoff."
                        },
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    )
                } else {
                    items.forEachIndexed { index, archiveItem ->
                        if (index > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp)
                                    .height(1.dp)
                                    .background(colors.borderHairline),
                            )
                        }
                        YesterdayArchiveRow(item = archiveItem)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    TuduPill(
                        onClick = onOpenFullArchive,
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        leadingGlyph = TuduIconGlyph.ARCHIVE,
                        label = "View full archive",
                    )
                }
            }
        }
    }
}

@Composable
private fun YesterdayArchiveRow(item: YesterdayArchiveItem) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = item.task.title,
                style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            val caption = if (item.hasFocusRun) {
                if (item.estimatedSec > 0L) {
                    "Est ${TaskLifecycleEngine.formatDurationCompact(item.estimatedSec)} · Act ${TaskLifecycleEngine.formatDurationCompact(item.actualFocusSec)}"
                } else {
                    "Act ${TaskLifecycleEngine.formatDurationCompact(item.actualFocusSec)}"
                }
            } else {
                "No Focus run"
            }
            BasicText(
                text = caption,
                style = AppTheme.typography.bodySm.tabular().copy(color = colors.textMuted),
                maxLines = 1,
            )
        }

        if (item.hasFocusRun) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.estimatedSec > 0L) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(colors.bgSurface2, CircleShape),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.estimatedFraction.coerceIn(0.04f, 1f))
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(colors.borderOutline, CircleShape),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(colors.bgSurface2, CircleShape),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.actualFraction.coerceIn(0.04f, 1f))
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(colors.sagePositive, CircleShape),
                    )
                }
            }
        }
    }
}

private fun formatTaskCount(count: Int): String =
    if (count == 1) "1 task" else "$count tasks"

private fun buildTaskSubtitle(
    task: TaskItem,
    todayLogicalDate: String,
    isActiveInFocus: Boolean,
): String? {
    val subtaskCount = task.subtasks.size
    if (isActiveInFocus) {
        return if (subtaskCount > 0) {
            val label = if (subtaskCount == 1) "1 subtask" else "$subtaskCount subtasks"
            "Active in Focus · $label"
        } else {
            "Active in Focus"
        }
    }
    if (task.isCompleted) {
        return if (task.hasFocusSessions) {
            "Completed · Act ${TaskLifecycleEngine.formatDurationCompact(task.actualFocusSec)}"
        } else {
            "Completed"
        }
    }

    val parts = mutableListOf<String>()
    val recLabel = task.recurrence?.shortLabel()?.takeIf { it.isNotEmpty() }
    if (recLabel != null) {
        parts.add(recLabel)
    } else if (task.dueLocalDate != null) {
        val dueLabel = when {
            TaskLifecycleEngine.isOverdue(task.status, task.dueLocalDate, todayLogicalDate) ->
                "Overdue · ${TasksViewModel.formatMonthDay(task.dueLocalDate)}"
            task.dueLocalDate == todayLogicalDate -> "Due today"
            else -> "Due ${TasksViewModel.formatMonthDay(task.dueLocalDate)}"
        }
        parts.add(dueLabel)
    }

    if (subtaskCount > 0) {
        val doneCount = task.subtasks.count { it.completed }
        val subText = if (doneCount > 0) {
            "$doneCount/$subtaskCount subtasks"
        } else if (subtaskCount == 1) {
            "1 subtask"
        } else {
            "$subtaskCount subtasks"
        }
        parts.add(subText)
    }

    if (parts.isEmpty() && task.tags.isNotEmpty()) {
        parts.add(task.tags.first())
    }

    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
