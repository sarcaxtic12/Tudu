package com.hyder.tudu.feature.tasks

import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.RecurrenceEndMode
import com.hyder.tudu.shared.RecurrenceFrequency
import com.hyder.tudu.shared.RecurrenceRule
import com.hyder.tudu.shared.ReminderOffsetUnit
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskReminderAction
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.TaskSubtask
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UserSettingsDocument
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.computeReminderAtUtcMillis
import com.hyder.tudu.shared.sync.ArchivePageState
import com.hyder.tudu.shared.sync.ArchivePager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

enum class FocusDurationUnit(val label: String) {
    MIN("min"),
    HR("hr"),
}

enum class TaskTapOutcome {
    EXPANDED_SUBTASKS,
    OPEN_EDIT,
}

data class TaskComposerState(
    val editingTaskId: String? = null,
    val isAdvancedMode: Boolean = false,
    val isDueDateReminderExpanded: Boolean = false,
    val title: String = "",
    val priority: TaskPriority = TaskPriority.NONE,
    val subtasks: List<TaskSubtask> = emptyList(),
    val dueDateLocal: String? = null,
    val dueTimeLocal: String? = null,
    val reminderPreset: ReminderPreset = ReminderPreset.OFF,
    val reminderCustomValue: Int = 30,
    val reminderCustomUnit: ReminderOffsetUnit = ReminderOffsetUnit.MIN,
    val recurrenceFrequency: RecurrenceFrequency = RecurrenceFrequency.NONE,
    val recurrenceDaysOfWeek: Set<Int> = emptySet(),
    val recurrenceEndMode: RecurrenceEndMode = RecurrenceEndMode.FOREVER,
    val recurrenceStartDate: String? = null,
    val recurrenceEndDate: String? = null,
    val estimatedMinutes: Int? = null,
    val focusDurationValueInput: String = "",
    val focusDurationUnit: FocusDurationUnit = FocusDurationUnit.MIN,
    val selectedTags: Set<String> = emptySet(),
    val isAddingTag: Boolean = false,
    val newTagDraft: String = "",
    val notes: String = "",
    val scheduleIntoFocus: Boolean = false,
    val explicitReminderAtUtc: Long? = null,
) {
    val isEditing: Boolean get() = editingTaskId != null
    val isFullHeight: Boolean get() = isAdvancedMode || isEditing
    val canSubmit: Boolean get() = title.trim().isNotEmpty()

    fun toRecurrenceRule(): RecurrenceRule? {
        if (recurrenceFrequency == RecurrenceFrequency.NONE) return null
        return RecurrenceRule(
            frequency = recurrenceFrequency,
            daysOfWeek = if (recurrenceFrequency == RecurrenceFrequency.WEEKLY) recurrenceDaysOfWeek else emptySet(),
            startDate = recurrenceStartDate?.trim()?.takeIf { it.isNotEmpty() },
            endDate = if (recurrenceEndMode == RecurrenceEndMode.UNTIL_DATE) {
                recurrenceEndDate?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            },
            endMode = recurrenceEndMode,
        )
    }

    fun toTaskDraft(tzIana: String): TaskDraft {
        val computedReminder = if (reminderPreset != ReminderPreset.OFF) {
            computeReminderAtUtcMillis(
                dueDate = dueDateLocal,
                dueTime = dueTimeLocal,
                timeZoneId = tzIana,
                preset = reminderPreset,
                customValue = if (reminderPreset == ReminderPreset.CUSTOM) reminderCustomValue else null,
                customUnit = if (reminderPreset == ReminderPreset.CUSTOM) reminderCustomUnit else null,
            ) ?: explicitReminderAtUtc
        } else {
            explicitReminderAtUtc
        }

        return TaskDraft(
            id = editingTaskId,
            title = title,
            priority = priority,
            dueLocalDate = dueDateLocal?.trim()?.takeIf { it.isNotEmpty() },
            dueTimeLocal = dueTimeLocal?.trim()?.takeIf { it.isNotEmpty() },
            estimatedMinutes = estimatedMinutes,
            notes = notes,
            subtasks = subtasks,
            tags = selectedTags.toList(),
            recurrence = toRecurrenceRule(),
            reminderAtUtc = computedReminder,
            reminderPreset = reminderPreset,
            reminderCustomValue = if (reminderPreset == ReminderPreset.CUSTOM) reminderCustomValue else null,
            reminderCustomUnit = if (reminderPreset == ReminderPreset.CUSTOM) reminderCustomUnit else null,
            scheduleIntoFocus = scheduleIntoFocus,
        )
    }

    companion object {
        fun fromTaskItem(task: TaskItem): TaskComposerState {
            val estMins = task.estimatedSec?.let { sec -> (sec / 60).coerceAtLeast(1) }
            val (durVal, durUnit) = when {
                estMins == null -> "" to FocusDurationUnit.MIN
                estMins >= 60 && estMins % 60 == 0 -> (estMins / 60).toString() to FocusDurationUnit.HR
                else -> estMins.toString() to FocusDurationUnit.MIN
            }
            val rec = task.recurrence
            return TaskComposerState(
                editingTaskId = task.id,
                isAdvancedMode = true,
                isDueDateReminderExpanded = false,
                title = task.title,
                priority = task.priority,
                subtasks = task.subtasks,
                dueDateLocal = task.dueLocalDate,
                dueTimeLocal = task.dueTimeLocal,
                reminderPreset = task.reminderPreset,
                reminderCustomValue = task.reminderCustomValue ?: 30,
                reminderCustomUnit = task.reminderCustomUnit ?: ReminderOffsetUnit.MIN,
                recurrenceFrequency = rec?.frequency ?: RecurrenceFrequency.NONE,
                recurrenceDaysOfWeek = rec?.daysOfWeek.orEmpty(),
                recurrenceEndMode = rec?.endMode ?: RecurrenceEndMode.FOREVER,
                recurrenceStartDate = rec?.startDate ?: task.dueLocalDate,
                recurrenceEndDate = rec?.endDate,
                estimatedMinutes = estMins,
                focusDurationValueInput = durVal,
                focusDurationUnit = durUnit,
                selectedTags = task.tags.toSet(),
                isAddingTag = false,
                newTagDraft = "",
                notes = task.notes.orEmpty(),
                scheduleIntoFocus = false,
                explicitReminderAtUtc = if (task.reminderPreset == ReminderPreset.OFF) task.reminderAtUtc else null,
            )
        }

        fun fromDraft(draft: TaskDraft, current: TaskComposerState): TaskComposerState {
            val estMins = draft.estimatedMinutes
            val (durVal, durUnit) = when {
                estMins == null -> "" to FocusDurationUnit.MIN
                estMins >= 60 && estMins % 60 == 0 -> (estMins / 60).toString() to FocusDurationUnit.HR
                else -> estMins.toString() to FocusDurationUnit.MIN
            }
            val rec = draft.recurrence
            return current.copy(
                editingTaskId = draft.id,
                title = draft.title,
                priority = draft.priority,
                subtasks = draft.subtasks,
                dueDateLocal = draft.dueLocalDate,
                dueTimeLocal = draft.dueTimeLocal,
                reminderPreset = draft.reminderPreset,
                reminderCustomValue = draft.reminderCustomValue ?: current.reminderCustomValue,
                reminderCustomUnit = draft.reminderCustomUnit ?: current.reminderCustomUnit,
                recurrenceFrequency = rec?.frequency ?: RecurrenceFrequency.NONE,
                recurrenceDaysOfWeek = rec?.daysOfWeek.orEmpty(),
                recurrenceEndMode = rec?.endMode ?: RecurrenceEndMode.FOREVER,
                recurrenceStartDate = rec?.startDate ?: current.recurrenceStartDate,
                recurrenceEndDate = rec?.endDate,
                estimatedMinutes = estMins,
                focusDurationValueInput = durVal,
                focusDurationUnit = durUnit,
                selectedTags = draft.tags.toSet(),
                notes = draft.notes,
                scheduleIntoFocus = draft.scheduleIntoFocus,
                explicitReminderAtUtc = draft.reminderAtUtc,
            )
        }
    }
}

data class TaskFilterState(
    val priority: TaskPriority? = null,
    val tag: String? = null,
    val overdueOnly: Boolean = false,
    val showCompletedToday: Boolean = true,
) {
    val activeFilterCount: Int
        get() = (if (priority != null) 1 else 0) +
            (if (tag != null) 1 else 0) +
            (if (overdueOnly) 1 else 0) +
            (if (!showCompletedToday) 1 else 0)
}

data class YesterdayArchiveItem(
    val task: TaskItem,
    val estimatedSec: Long,
    val actualFocusSec: Long,
    val hasFocusRun: Boolean,
) {
    val estimatedFraction: Float
        get() {
            val maxSec = maxOf(1L, estimatedSec, actualFocusSec)
            return (estimatedSec.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
        }

    val actualFraction: Float
        get() {
            val maxSec = maxOf(1L, estimatedSec, actualFocusSec)
            return (actualFocusSec.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
        }
}

data class ArchiveSummaryPill(
    val count: Int,
    val totalEstimatedSec: Long,
    val totalActualSec: Long,
    val labelPrefix: String,
) {
    fun formatText(): String {
        if (count == 0) return "Archive · 0 completed"
        val base = "$labelPrefix · $count archived"
        return if (totalActualSec > 0L) {
            "$base · Est ${TaskLifecycleEngine.formatDurationCompact(totalEstimatedSec)} vs Act ${TaskLifecycleEngine.formatDurationCompact(totalActualSec)}"
        } else {
            base
        }
    }
}

data class RemoteArchivedTaskItem(
    val id: String,
    val title: String,
    val completedLogicalDate: String?,
    val estimatedSec: Int?,
)

data class TasksUiState(
    val todayLogicalDate: String = "2026-12-20",
    val headerDateLabel: String = "Dec 20",
    val completedTodayCount: Int = 0,
    val totalTodayCount: Int = 0,
    val pinnedTasks: List<TaskItem> = emptyList(),
    val todayTasks: List<TaskItem> = emptyList(),
    val displayTodayTasks: List<TaskItem> = emptyList(),
    val upcomingTasks: List<TaskItem> = emptyList(),
    val noDueDateTasks: List<TaskItem> = emptyList(),
    val archivedTasksLocal: List<TaskItem> = emptyList(),
    val yesterdayArchivedTasks: List<YesterdayArchiveItem> = emptyList(),
    val isYesterdayArchiveExpanded: Boolean = false,
    val allOpenTasks: List<TaskItem> = emptyList(),
    val baseTags: List<String> = UserSettingsDocument.DEFAULT_BASE_TAGS,
    val customTags: List<String> = emptyList(),
    val availableTags: List<String> = UserSettingsDocument.DEFAULT_BASE_TAGS,
    val autoOrderByPriority: Boolean = true,
    val archiveYesterdayAtMidnight: Boolean = true,
    val defaultReminderPreset: ReminderPreset = ReminderPreset.OFF,
    val activePriorityFilter: TaskPriority? = null,
    val activeTagFilter: String? = null,
    val showCompleted: Boolean = true,
    val isFilterMenuOpen: Boolean = false,
    val filter: TaskFilterState = TaskFilterState(),
    val expandedTaskId: String? = null,
    val archiveSummary: ArchiveSummaryPill = ArchiveSummaryPill(0, 0L, 0L, "Yesterday"),
    val showArchiveSheet: Boolean = false,
    val remoteArchiveItems: List<RemoteArchivedTaskItem> = emptyList(),
    val remoteArchiveHasMore: Boolean = false,
    val remoteArchiveLoading: Boolean = false,
    val remoteArchiveOffline: Boolean = false,
    val remoteArchiveError: String? = null,
    val composerState: TaskComposerState = TaskComposerState(),
    val composerDraft: TaskDraft = TaskDraft(),
    val statusBanner: String? = null,
) {
    val activeFilterCount: Int
        get() = (if (activePriorityFilter != null) 1 else 0) +
            (if (activeTagFilter != null) 1 else 0) +
            (if (!showCompleted) 1 else 0) +
            (if (filter.overdueOnly) 1 else 0)
}

class TasksViewModel(
    private val repository: TaskRepository,
    private val userSettingsRepository: UserSettingsRepository? = null,
    private val preferencesStore: AppPreferencesStore? = null,
    private val reminderBridge: TaskReminderBridge? = null,
    private val archivePagerProvider: ((String) -> ArchivePager?)? = null,
    private val scope: CoroutineScope,
    private val clockUtcMs: () -> Long,
    private val tzIanaProvider: () -> String = { Temporal.DEFAULT_TZ_IANA },
    initialCutoffHour: Int = Temporal.DEFAULT_CUTOFF_HOUR,
) {
    private var cutoffHour: Int = initialCutoffHour
    private var customOrderIds: List<String> = preferencesStore?.load()?.taskOrderIds.orEmpty()
    private var allRawTasks: List<TaskItem> = emptyList()
    private var activePager: ArchivePager? = null
    private var currentBaseTags: List<String> = UserSettingsDocument.DEFAULT_BASE_TAGS
    private var currentCustomTags: List<String> = emptyList()
    private var autoOrderByPriority: Boolean = true
    private var archiveYesterdayAtMidnight: Boolean = true
    private var defaultReminderPreset: ReminderPreset = ReminderPreset.OFF

    private val _uiState = MutableStateFlow(
        TasksUiState(
            todayLogicalDate = currentTodayLogicalDate(),
            headerDateLabel = formatMonthDay(currentTodayLogicalDate()),
        ),
    )
    val uiState: StateFlow<TasksUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            repository.runLogicalDayMaintenance(
                todayLogicalDate = currentTodayLogicalDate(),
                nowUtc = clockUtcMs(),
                archiveYesterdayAtMidnight = archiveYesterdayAtMidnight,
            )
        }
        scope.launch {
            repository.observeTasks().collect { tasks ->
                allRawTasks = tasks
                recomputeState()
            }
        }
        if (userSettingsRepository != null) {
            scope.launch {
                userSettingsRepository.observeSettings().collect { settings ->
                    currentBaseTags = settings.baseTags.ifEmpty { UserSettingsDocument.DEFAULT_BASE_TAGS }
                    currentCustomTags = settings.customTags
                    autoOrderByPriority = settings.preferences.autoOrderByPriority
                    archiveYesterdayAtMidnight = settings.preferences.archiveYesterdayAtMidnight
                    defaultReminderPreset = ReminderPreset.fromWire(settings.preferences.defaultReminderPreset)
                    recomputeState()
                }
            }
        }
        if (reminderBridge != null) {
            scope.launch {
                reminderBridge.actions.collect { action ->
                    when (action) {
                        is TaskReminderAction.MarkDone -> completeTaskFromExternal(action.taskId)
                        is TaskReminderAction.Snooze15m -> repository.snoozeReminder(action.taskId, 15, clockUtcMs())
                    }
                }
            }
        }
    }

    fun updateCutoffHour(newCutoffHour: Int) {
        if (newCutoffHour == cutoffHour) return
        cutoffHour = newCutoffHour.coerceIn(0, 12)
        scope.launch {
            repository.runLogicalDayMaintenance(
                todayLogicalDate = currentTodayLogicalDate(),
                nowUtc = clockUtcMs(),
                archiveYesterdayAtMidnight = archiveYesterdayAtMidnight,
            )
            recomputeState()
        }
    }

    fun refreshLogicalDay() {
        scope.launch {
            repository.runLogicalDayMaintenance(
                todayLogicalDate = currentTodayLogicalDate(),
                nowUtc = clockUtcMs(),
                archiveYesterdayAtMidnight = archiveYesterdayAtMidnight,
            )
            recomputeState()
        }
    }

    // --- Header Filter Pill ---

    fun toggleFilterMenu() {
        _uiState.update { it.copy(isFilterMenuOpen = !it.isFilterMenuOpen) }
    }

    fun closeFilterMenu() {
        _uiState.update { it.copy(isFilterMenuOpen = false) }
    }

    fun setPriorityFilter(priority: TaskPriority?) {
        _uiState.update { cur ->
            val next = if (cur.activePriorityFilter == priority) null else priority
            cur.copy(
                activePriorityFilter = next,
                filter = cur.filter.copy(priority = next),
            )
        }
        recomputeState()
    }

    fun setTagFilter(tag: String?) {
        _uiState.update { cur ->
            val next = if (cur.activeTagFilter == tag) null else tag
            cur.copy(
                activeTagFilter = next,
                filter = cur.filter.copy(tag = next),
            )
        }
        recomputeState()
    }

    fun toggleShowCompleted() {
        _uiState.update { cur ->
            val next = !cur.showCompleted
            cur.copy(
                showCompleted = next,
                filter = cur.filter.copy(showCompletedToday = next),
            )
        }
        recomputeState()
    }

    fun toggleOverdueFilter() {
        _uiState.update { cur ->
            cur.copy(filter = cur.filter.copy(overdueOnly = !cur.filter.overdueOnly))
        }
        recomputeState()
    }

    fun clearFilters() {
        _uiState.update {
            it.copy(
                activePriorityFilter = null,
                activeTagFilter = null,
                showCompleted = true,
                filter = TaskFilterState(),
            )
        }
        recomputeState()
    }

    // --- Two-Tap Subtask Expansion ---

    fun onTaskTapped(task: TaskItem): TaskTapOutcome {
        if (task.subtasks.isEmpty()) {
            openEditTaskComposer(task)
            return TaskTapOutcome.OPEN_EDIT
        }
        val currentlyExpanded = _uiState.value.expandedTaskId == task.id
        return if (!currentlyExpanded) {
            _uiState.update { it.copy(expandedTaskId = task.id) }
            TaskTapOutcome.EXPANDED_SUBTASKS
        } else {
            openEditTaskComposer(task)
            TaskTapOutcome.OPEN_EDIT
        }
    }

    fun collapseExpandedTask() {
        _uiState.update { it.copy(expandedTaskId = null) }
    }

    // --- Yesterday Archive Accordion ---

    fun toggleYesterdayArchiveExpanded() {
        _uiState.update { it.copy(isYesterdayArchiveExpanded = !it.isYesterdayArchiveExpanded) }
    }

    // --- D1 / D1+ / D2 Composer State ---

    fun openNewTaskComposer(defaultDueToday: Boolean = false) {
        val today = currentTodayLogicalDate()
        val initial = TaskComposerState(
            editingTaskId = null,
            isAdvancedMode = false,
            isDueDateReminderExpanded = false,
            dueDateLocal = if (defaultDueToday) today else null,
            dueTimeLocal = null,
            reminderPreset = ReminderPreset.OFF,
            recurrenceStartDate = null,
        )
        _uiState.update {
            it.copy(
                composerState = initial,
                composerDraft = initial.toTaskDraft(tzIanaProvider()),
            )
        }
    }

    fun openEditTaskComposer(task: TaskItem) {
        val editState = TaskComposerState.fromTaskItem(task)
        _uiState.update {
            it.copy(
                composerState = editState,
                composerDraft = editState.toTaskDraft(tzIanaProvider()),
            )
        }
    }

    fun toggleComposerAdvancedMode() {
        _uiState.update { state ->
            val nextAdvanced = !state.composerState.isAdvancedMode
            val nextComposer = state.composerState.copy(
                isAdvancedMode = nextAdvanced,
                isDueDateReminderExpanded = if (nextAdvanced) false else state.composerState.isDueDateReminderExpanded,
            )
            state.copy(
                composerState = nextComposer,
                composerDraft = nextComposer.toTaskDraft(tzIanaProvider()),
            )
        }
    }

    fun toggleDueDateReminderExpanded() {
        _uiState.update { state ->
            val expanding = !state.composerState.isDueDateReminderExpanded
            val nextComposer = if (expanding) {
                state.composerState.copy(
                    isDueDateReminderExpanded = true,
                )
            } else {
                state.composerState.copy(
                    isDueDateReminderExpanded = false,
                    dueDateLocal = null,
                    dueTimeLocal = null,
                    reminderPreset = ReminderPreset.OFF,
                    reminderCustomValue = 30,
                    reminderCustomUnit = ReminderOffsetUnit.MINUTES,
                    explicitReminderAtUtc = null,
                )
            }
            state.copy(
                composerState = nextComposer,
                composerDraft = nextComposer.toTaskDraft(tzIanaProvider()),
            )
        }
    }

    fun updateComposerState(transform: (TaskComposerState) -> TaskComposerState) {
        _uiState.update { state ->
            val prev = state.composerState
            var next = transform(prev)
            if (
                !prev.isEditing &&
                prev.dueDateLocal == null &&
                next.dueDateLocal != null &&
                prev.reminderPreset == ReminderPreset.OFF &&
                next.reminderPreset == ReminderPreset.OFF &&
                defaultReminderPreset != ReminderPreset.OFF
            ) {
                next = next.copy(reminderPreset = defaultReminderPreset)
            }
            state.copy(
                composerState = next,
                composerDraft = next.toTaskDraft(tzIanaProvider()),
            )
        }
    }

    fun updateComposerDraft(transform: (TaskDraft) -> TaskDraft) {
        _uiState.update { state ->
            val prev = state.composerState
            var nextDraft = transform(state.composerDraft)
            if (
                !prev.isEditing &&
                prev.dueDateLocal == null &&
                nextDraft.dueLocalDate != null &&
                prev.reminderPreset == ReminderPreset.OFF &&
                nextDraft.reminderPreset == ReminderPreset.OFF &&
                nextDraft.reminderAtUtc == null &&
                defaultReminderPreset != ReminderPreset.OFF
            ) {
                nextDraft = nextDraft.copy(reminderPreset = defaultReminderPreset)
            }
            val nextComposer = TaskComposerState.fromDraft(nextDraft, prev)
            state.copy(
                composerDraft = nextDraft,
                composerState = nextComposer,
            )
        }
    }

    fun selectFocusDurationPreset(minutes: Int?) {
        updateComposerState { cur ->
            val (valText, unit) = when {
                minutes == null -> "" to FocusDurationUnit.MIN
                minutes == 60 -> "1" to FocusDurationUnit.HR
                else -> minutes.toString() to FocusDurationUnit.MIN
            }
            cur.copy(
                estimatedMinutes = minutes,
                focusDurationValueInput = valText,
                focusDurationUnit = unit,
            )
        }
    }

    fun updateFocusDurationCustom(valueText: String, unit: FocusDurationUnit) {
        val digitsOnly = valueText.filter { it.isDigit() }.take(3)
        val parsed = digitsOnly.toIntOrNull()?.takeIf { it > 0 }
        val minutes = parsed?.let { v ->
            if (unit == FocusDurationUnit.HR) (v * 60).coerceAtMost(24 * 60) else v.coerceAtMost(24 * 60)
        }
        updateComposerState { cur ->
            cur.copy(
                focusDurationValueInput = digitsOnly,
                focusDurationUnit = unit,
                estimatedMinutes = minutes,
            )
        }
    }

    fun addSubtaskToComposer(title: String = "") {
        val newSub = TaskSubtask(
            id = UuidV7.generate(clockUtcMs()),
            title = title,
            completed = false,
        )
        updateComposerState { cur -> cur.copy(subtasks = cur.subtasks + newSub) }
    }

    fun updateSubtaskInComposer(subtaskId: String, title: String) {
        updateComposerState { cur ->
            cur.copy(
                subtasks = cur.subtasks.map { sub ->
                    if (sub.id == subtaskId) sub.copy(title = title) else sub
                },
            )
        }
    }

    fun removeSubtaskFromComposer(subtaskId: String) {
        updateComposerState { cur ->
            cur.copy(subtasks = cur.subtasks.filterNot { it.id == subtaskId })
        }
    }

    fun toggleTagOnComposer(tag: String) {
        updateComposerState { cur ->
            val next = if (tag in cur.selectedTags) cur.selectedTags - tag else cur.selectedTags + tag
            cur.copy(selectedTags = next)
        }
    }

    fun setAddingTag(adding: Boolean) {
        updateComposerState { cur ->
            cur.copy(
                isAddingTag = adding,
                newTagDraft = if (adding) cur.newTagDraft else "",
            )
        }
    }

    fun updateNewTagDraft(draft: String) {
        updateComposerState { cur -> cur.copy(newTagDraft = draft) }
    }

    fun addCustomTag(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return

        val existsInBase = currentBaseTags.any { it.equals(clean, ignoreCase = true) }
        val existingMatch = (currentBaseTags + currentCustomTags).firstOrNull { it.equals(clean, ignoreCase = true) }
        val canonicalName = existingMatch ?: clean

        if (!existsInBase && existingMatch == null) {
            val updatedCustom = (currentCustomTags + clean).distinct()
            currentCustomTags = updatedCustom
            scope.launch {
                userSettingsRepository?.updateTags(
                    nowUtc = clockUtcMs(),
                    customTags = updatedCustom,
                )
            }
        }

        _uiState.update { state ->
            val nextComposer = state.composerState.copy(
                selectedTags = state.composerState.selectedTags + canonicalName,
                isAddingTag = false,
                newTagDraft = "",
            )
            state.copy(
                customTags = currentCustomTags,
                availableTags = (currentBaseTags + currentCustomTags + state.availableTags).distinct(),
                composerState = nextComposer,
                composerDraft = nextComposer.toTaskDraft(tzIanaProvider()),
            )
        }
        recomputeState()
    }

    fun saveComposerDraft(onSaved: ((TaskItem, Boolean) -> Unit)? = null) {
        val composer = _uiState.value.composerState
        val draft = composer.toTaskDraft(tzIanaProvider())
        if (draft.title.trim().isEmpty()) return
        scope.launch {
            val saved = repository.saveTask(
                draft = draft,
                nowUtc = clockUtcMs(),
                tzIana = tzIanaProvider(),
                cutoffHour = cutoffHour,
            )
            val resetState = TaskComposerState(
                dueDateLocal = null,
                dueTimeLocal = null,
                reminderPreset = ReminderPreset.OFF,
                recurrenceStartDate = null,
            )
            _uiState.update {
                it.copy(
                    composerState = resetState,
                    composerDraft = resetState.toTaskDraft(tzIanaProvider()),
                    statusBanner = if (draft.id == null) "Added \"${saved.title}\"" else "Updated \"${saved.title}\"",
                )
            }
            onSaved?.invoke(saved, draft.scheduleIntoFocus)
        }
    }

    fun deleteEditingTask() {
        val id = _uiState.value.composerState.editingTaskId ?: return
        deleteTask(id)
        val resetState = TaskComposerState(
            dueDateLocal = null,
            dueTimeLocal = null,
            reminderPreset = ReminderPreset.OFF,
            recurrenceStartDate = null,
        )
        _uiState.update {
            it.copy(
                composerState = resetState,
                composerDraft = resetState.toTaskDraft(tzIanaProvider()),
                expandedTaskId = if (it.expandedTaskId == id) null else it.expandedTaskId,
            )
        }
    }

    // --- Task Row Mutations ---

    fun toggleTaskCompleted(taskId: String) {
        scope.launch {
            repository.toggleCompleted(
                taskId = taskId,
                nowUtc = clockUtcMs(),
                tzIana = tzIanaProvider(),
                cutoffHour = cutoffHour,
            )
        }
    }

    fun completeTaskFromExternal(taskId: String) {
        scope.launch {
            repository.toggleCompleted(
                taskId = taskId,
                nowUtc = clockUtcMs(),
                tzIana = tzIanaProvider(),
                cutoffHour = cutoffHour,
                forceComplete = true,
            )
        }
    }

    fun toggleSubtask(taskId: String, subtaskId: String) {
        scope.launch {
            repository.toggleSubtask(taskId, subtaskId, clockUtcMs())
        }
    }

    fun togglePin(taskId: String) {
        scope.launch {
            repository.togglePinPriority(taskId, clockUtcMs())
        }
    }

    fun rescheduleTask(taskId: String, newDueLocalDate: String?) {
        scope.launch {
            repository.rescheduleDueDate(taskId, newDueLocalDate, clockUtcMs())
        }
    }

    fun deleteTask(taskId: String) {
        scope.launch {
            repository.softDeleteTask(taskId, clockUtcMs())
        }
    }

    fun moveTaskWithinSection(sectionIds: List<String>, taskId: String, delta: Int) {
        val idx = sectionIds.indexOf(taskId)
        val targetIdx = idx + delta
        if (idx < 0 || targetIdx !in sectionIds.indices) return
        val reorderedSection = sectionIds.toMutableList().apply {
            val moved = removeAt(idx)
            add(targetIdx, moved)
        }
        val otherIds = customOrderIds.filter { it !in reorderedSection }
        customOrderIds = reorderedSection + otherIds
        preferencesStore?.let { store ->
            val current = store.load()
            store.save(current.copy(taskOrderIds = customOrderIds))
        }
        recomputeState()
    }

    // --- Full Archive Sheet & Remote Pager ---

    fun openArchiveSheet() {
        activePager?.close()
        val floorDate = Temporal.addDays(currentTodayLogicalDate(), -90)
        val pager = archivePagerProvider?.invoke(floorDate)
        activePager = pager
        _uiState.update {
            it.copy(
                showArchiveSheet = true,
                remoteArchiveItems = emptyList(),
                remoteArchiveHasMore = pager != null,
                remoteArchiveOffline = false,
                remoteArchiveError = null,
            )
        }
    }

    fun closeArchiveSheet() {
        activePager?.close()
        activePager = null
        _uiState.update { it.copy(showArchiveSheet = false) }
    }

    fun loadNextRemoteArchivePage() {
        val floorDate = Temporal.addDays(currentTodayLogicalDate(), -90)
        val pager = activePager ?: archivePagerProvider?.invoke(floorDate)?.also { activePager = it }
        if (pager == null) {
            _uiState.update {
                it.copy(
                    remoteArchiveHasMore = false,
                    remoteArchiveOffline = true,
                    remoteArchiveError = "Configure Server URL & Token in Settings to browse history beyond 90 days.",
                )
            }
            return
        }
        if (_uiState.value.remoteArchiveLoading) return
        _uiState.update { it.copy(remoteArchiveLoading = true, remoteArchiveError = null) }
        scope.launch {
            val page: ArchivePageState = pager.loadNextPage()
            val localIds = _uiState.value.archivedTasksLocal.mapTo(HashSet()) { it.id }
            val mapped = page.items
                .mapNotNull { obj -> parseRemoteArchivedTask(obj) }
                .filter { it.id !in localIds }
                .distinctBy { it.id }
            _uiState.update {
                it.copy(
                    remoteArchiveItems = mapped,
                    remoteArchiveHasMore = page.hasMore,
                    remoteArchiveLoading = false,
                    remoteArchiveOffline = page.isOffline,
                    remoteArchiveError = page.errorMessage,
                )
            }
        }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun currentTodayLogicalDate(): String =
        Temporal.computeLogicalDate(clockUtcMs(), tzIanaProvider(), cutoffHour)

    private fun recomputeState() {
        val today = currentTodayLogicalDate()
        val yesterday = Temporal.addDays(today, -1)
        val state = _uiState.value
        val activePriority = state.activePriorityFilter
        val activeTag = state.activeTagFilter
        val showCompleted = state.showCompleted
        val overdueOnly = state.filter.overdueOnly

        val orderRank = customOrderIds.withIndex().associate { (i, id) -> id to i }
        val comparator = if (autoOrderByPriority) {
            compareBy<TaskItem>(
                { it.priority.value },
                { orderRank[it.id] ?: Int.MAX_VALUE },
                { it.dueLocalDate ?: "9999-12-31" },
                { -it.createdAtUtc },
            )
        } else {
            compareBy<TaskItem>(
                { orderRank[it.id] ?: Int.MAX_VALUE },
                { it.priority.value },
                { it.dueLocalDate ?: "9999-12-31" },
                { -it.createdAtUtc },
            )
        }

        val taskTags = allRawTasks
            .filter { it.isOpen || TaskLifecycleEngine.isCompletedToday(it.status, it.completedLogicalDate, today) }
            .flatMap { it.tags }
        val allTags = (currentBaseTags + currentCustomTags + taskTags)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val allOpen = allRawTasks.filter { it.isOpen }.sortedWith(comparator)
        val completedToday = allRawTasks
            .filter { TaskLifecycleEngine.isCompletedToday(it.status, it.completedLogicalDate, today) }
            .sortedByDescending { it.completedAtUtc ?: 0L }

        val archivedLocal = allRawTasks
            .filter {
                it.isArchived ||
                    (archiveYesterdayAtMidnight && TaskLifecycleEngine.shouldAutoArchive(it.status, it.completedLogicalDate, today))
            }
            .sortedWith(
                compareByDescending<TaskItem> { it.completedLogicalDate ?: it.createdLogicalDate }
                    .thenByDescending { it.completedAtUtc ?: it.createdAtUtc },
            )

        val todayScopeOpen = allOpen.filter { it.dueLocalDate != null && it.dueLocalDate <= today }
        val noDueDateOpen = allOpen.filter { it.dueLocalDate == null }
        val totalTodayCount = todayScopeOpen.size + completedToday.size
        val completedTodayCount = completedToday.size

        fun matchesFilter(item: TaskItem): Boolean {
            if (activePriority != null && item.priority != activePriority) return false
            if (activeTag != null && activeTag !in item.tags) return false
            if (overdueOnly && !TaskLifecycleEngine.isOverdue(item.status, item.dueLocalDate, today)) return false
            return true
        }

        val pinned = allOpen
            .filter { it.isPinned && matchesFilter(it) }
            .sortedWith(comparator)

        val todayOpenNonPinned = allOpen
            .filter { !it.isPinned && it.dueLocalDate != null && it.dueLocalDate <= today && matchesFilter(it) }
            .sortedWith(
                if (autoOrderByPriority) {
                    comparator
                } else {
                    compareByDescending<TaskItem> { TaskLifecycleEngine.isOverdue(it.status, it.dueLocalDate, today) }
                        .then(comparator)
                },
            )

        val todayCompletedFiltered = if (showCompleted) {
            completedToday.filter { matchesFilter(it) }
        } else {
            emptyList()
        }

        val displayTodayOpen = todayScopeOpen
            .filter { matchesFilter(it) }
            .sortedWith(comparator)
        val displayToday = displayTodayOpen + todayCompletedFiltered

        val upcoming = allOpen
            .filter { it.dueLocalDate != null && it.dueLocalDate > today && matchesFilter(it) }
            .sortedWith(compareBy<TaskItem> { it.dueLocalDate }.then(comparator))

        val noDueDate = noDueDateOpen
            .filter { matchesFilter(it) }
            .sortedWith(comparator)

        val yesterdayTasks = allRawTasks
            .filter { (it.isArchived || it.isCompleted) && it.completedLogicalDate == yesterday }
            .sortedByDescending { it.completedAtUtc ?: it.createdAtUtc }
            .map { task ->
                YesterdayArchiveItem(
                    task = task,
                    estimatedSec = (task.estimatedSec ?: 0).toLong(),
                    actualFocusSec = task.actualFocusSec,
                    hasFocusRun = task.hasFocusSessions,
                )
            }

        val summarySource = if (yesterdayTasks.isNotEmpty()) yesterdayTasks.map { it.task } else archivedLocal
        val summaryPrefix = if (yesterdayTasks.isNotEmpty()) "Yesterday" else "Archive"
        val calibrated = summarySource.filter { it.hasFocusSessions }
        val archiveSummary = ArchiveSummaryPill(
            count = summarySource.size,
            totalEstimatedSec = calibrated.sumOf { (it.estimatedSec ?: 0).toLong() },
            totalActualSec = calibrated.sumOf { it.actualFocusSec },
            labelPrefix = summaryPrefix,
        )

        val currentExpandedId = state.expandedTaskId
        val validExpandedId = if (currentExpandedId != null && allRawTasks.any { it.id == currentExpandedId && it.subtasks.isNotEmpty() }) {
            currentExpandedId
        } else {
            null
        }

        _uiState.update {
            it.copy(
                todayLogicalDate = today,
                headerDateLabel = formatMonthDay(today),
                completedTodayCount = completedTodayCount,
                totalTodayCount = totalTodayCount,
                pinnedTasks = pinned,
                todayTasks = todayOpenNonPinned + todayCompletedFiltered,
                displayTodayTasks = displayToday,
                upcomingTasks = upcoming,
                noDueDateTasks = noDueDate,
                archivedTasksLocal = archivedLocal,
                yesterdayArchivedTasks = yesterdayTasks,
                allOpenTasks = allOpen,
                baseTags = currentBaseTags,
                customTags = currentCustomTags,
                availableTags = allTags,
                autoOrderByPriority = autoOrderByPriority,
                archiveYesterdayAtMidnight = archiveYesterdayAtMidnight,
                defaultReminderPreset = defaultReminderPreset,
                archiveSummary = archiveSummary,
                expandedTaskId = validExpandedId,
            )
        }
    }

    private fun parseRemoteArchivedTask(obj: JsonObject): RemoteArchivedTaskItem? {
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return null
        val status = (obj["status"] as? JsonPrimitive)?.contentOrNull
        if (status == TaskLifecycleEngine.STATUS_OPEN) return null
        val title = (obj["title"] as? JsonPrimitive)?.contentOrNull ?: "Untitled"
        val completedDate = (obj["completed_logical_date"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["created_logical_date"] as? JsonPrimitive)?.contentOrNull
        val estimatedSec = (obj["estimated_sec"] as? JsonPrimitive)?.intOrNull
        return RemoteArchivedTaskItem(
            id = id,
            title = title,
            completedLogicalDate = completedDate,
            estimatedSec = estimatedSec,
        )
    }

    companion object {
        fun formatHeaderDate(isoDate: String): String = Temporal.formatShortDate(isoDate)

        fun formatMonthDay(isoDate: String): String {
            val short = Temporal.formatShortDate(isoDate)
            val commaIdx = short.indexOf(", ")
            return if (commaIdx >= 0) short.substring(commaIdx + 2) else short
        }

        fun formatTime12h(hhmm: String?): String? {
            val clean = hhmm?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val parts = clean.split(":")
            if (parts.size < 2) return clean
            val hour24 = parts[0].toIntOrNull() ?: return clean
            val minute = parts[1].toIntOrNull() ?: return clean
            val suffix = if (hour24 >= 12) "PM" else "AM"
            val hour12 = when {
                hour24 == 0 -> 12
                hour24 > 12 -> hour24 - 12
                else -> hour24
            }
            return "$hour12:${minute.toString().padStart(2, '0')} $suffix"
        }

        fun formatDueSummary(dueDate: String?, dueTime: String?): String? {
            val datePart = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.let { formatMonthDay(it) }
            val timePart = formatTime12h(dueTime)
            return when {
                datePart != null && timePart != null -> "$datePart · $timePart"
                datePart != null -> datePart
                timePart != null -> timePart
                else -> null
            }
        }
    }
}
