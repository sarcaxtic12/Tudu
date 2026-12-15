package com.hyder.tudu.feature.tasks

import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.data.TaskItem
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskReminderAction
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.Temporal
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
    val todayLogicalDate: String = "2026-12-14",
    val headerDateLabel: String = "Mon, Dec 14",
    val completedTodayCount: Int = 0,
    val totalTodayCount: Int = 0,
    val pinnedTasks: List<TaskItem> = emptyList(),
    val todayTasks: List<TaskItem> = emptyList(),
    val upcomingTasks: List<TaskItem> = emptyList(),
    val archivedTasksLocal: List<TaskItem> = emptyList(),
    val allOpenTasks: List<TaskItem> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val filter: TaskFilterState = TaskFilterState(),
    val showFilterDrawer: Boolean = false,
    val showAllPinned: Boolean = false,
    val expandedTaskIds: Set<String> = emptySet(),
    val archiveSummary: ArchiveSummaryPill = ArchiveSummaryPill(0, 0L, 0L, "Yesterday"),
    val showArchiveSheet: Boolean = false,
    val remoteArchiveItems: List<RemoteArchivedTaskItem> = emptyList(),
    val remoteArchiveHasMore: Boolean = false,
    val remoteArchiveLoading: Boolean = false,
    val remoteArchiveOffline: Boolean = false,
    val remoteArchiveError: String? = null,
    val composerDraft: TaskDraft = TaskDraft(),
    val statusBanner: String? = null,
)

class TasksViewModel(
    private val repository: TaskRepository,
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
    private var didApplyInitialDefaultExpand: Boolean = false

    private val _uiState = MutableStateFlow(
        TasksUiState(
            todayLogicalDate = currentTodayLogicalDate(),
            headerDateLabel = formatHeaderDate(currentTodayLogicalDate()),
        ),
    )
    val uiState: StateFlow<TasksUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            repository.runLogicalDayMaintenance(
                todayLogicalDate = currentTodayLogicalDate(),
                nowUtc = clockUtcMs(),
            )
        }
        scope.launch {
            repository.observeTasks().collect { tasks ->
                allRawTasks = tasks
                recomputeState()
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
            repository.runLogicalDayMaintenance(currentTodayLogicalDate(), clockUtcMs())
            recomputeState()
        }
    }

    fun refreshLogicalDay() {
        scope.launch {
            repository.runLogicalDayMaintenance(currentTodayLogicalDate(), clockUtcMs())
            recomputeState()
        }
    }

    fun toggleFilterDrawer() {
        _uiState.update { it.copy(showFilterDrawer = !it.showFilterDrawer) }
    }

    fun setPriorityFilter(priority: TaskPriority?) {
        _uiState.update { it.copy(filter = it.filter.copy(priority = if (it.filter.priority == priority) null else priority)) }
        recomputeState()
    }

    fun setTagFilter(tag: String?) {
        _uiState.update { it.copy(filter = it.filter.copy(tag = if (it.filter.tag == tag) null else tag)) }
        recomputeState()
    }

    fun toggleOverdueFilter() {
        _uiState.update { it.copy(filter = it.filter.copy(overdueOnly = !it.filter.overdueOnly)) }
        recomputeState()
    }

    fun toggleShowCompletedToday() {
        _uiState.update { it.copy(filter = it.filter.copy(showCompletedToday = !it.filter.showCompletedToday)) }
        recomputeState()
    }

    fun clearFilters() {
        _uiState.update { it.copy(filter = TaskFilterState()) }
        recomputeState()
    }

    fun toggleShowAllPinned() {
        _uiState.update { it.copy(showAllPinned = !it.showAllPinned) }
    }

    fun toggleTaskExpanded(taskId: String) {
        _uiState.update { state ->
            val next = if (taskId in state.expandedTaskIds) {
                state.expandedTaskIds - taskId
            } else {
                state.expandedTaskIds + taskId
            }
            state.copy(expandedTaskIds = next)
        }
    }

    fun openNewTaskComposer(defaultDueToday: Boolean = true) {
        val today = currentTodayLogicalDate()
        _uiState.update {
            it.copy(
                composerDraft = TaskDraft(
                    dueLocalDate = if (defaultDueToday) today else null,
                ),
            )
        }
    }

    fun openEditTaskComposer(task: TaskItem) {
        _uiState.update {
            it.copy(
                composerDraft = TaskDraft(
                    id = task.id,
                    title = task.title,
                    priority = task.priority,
                    dueLocalDate = task.dueLocalDate,
                    estimatedMinutes = task.estimatedSec?.let { sec -> (sec / 60).coerceAtLeast(1) },
                    notes = task.notes.orEmpty(),
                    subtasks = task.subtasks,
                    tags = task.tags,
                    recurrence = task.recurrence,
                    reminderAtUtc = task.reminderAtUtc,
                    scheduleIntoFocus = false,
                ),
            )
        }
    }

    fun updateComposerDraft(transform: (TaskDraft) -> TaskDraft) {
        _uiState.update { it.copy(composerDraft = transform(it.composerDraft)) }
    }

    fun saveComposerDraft(onSaved: ((TaskItem, Boolean) -> Unit)? = null) {
        val draft = _uiState.value.composerDraft
        if (draft.title.trim().isEmpty()) return
        scope.launch {
            val saved = repository.saveTask(
                draft = draft,
                nowUtc = clockUtcMs(),
                tzIana = tzIanaProvider(),
                cutoffHour = cutoffHour,
            )
            _uiState.update {
                it.copy(
                    composerDraft = TaskDraft(dueLocalDate = currentTodayLogicalDate()),
                    statusBanner = if (draft.id == null) "Added \"${saved.title}\"" else "Updated \"${saved.title}\"",
                )
            }
            onSaved?.invoke(saved, draft.scheduleIntoFocus)
        }
    }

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
        val filter = _uiState.value.filter

        val orderRank = customOrderIds.withIndex().associate { (i, id) -> id to i }
        val comparator = compareBy<TaskItem>(
            { orderRank[it.id] ?: Int.MAX_VALUE },
            { it.priority.value },
            { it.dueLocalDate ?: "9999-12-31" },
            { -it.createdAtUtc },
        )

        val allTags = allRawTasks
            .filter { it.isOpen || TaskLifecycleEngine.isCompletedToday(it.status, it.completedLogicalDate, today) }
            .flatMap { it.tags }
            .distinct()
            .sorted()

        val allOpen = allRawTasks.filter { it.isOpen }.sortedWith(comparator)
        val completedToday = allRawTasks
            .filter { TaskLifecycleEngine.isCompletedToday(it.status, it.completedLogicalDate, today) }
            .sortedByDescending { it.completedAtUtc ?: 0L }

        val archivedLocal = allRawTasks
            .filter {
                it.isArchived || TaskLifecycleEngine.shouldAutoArchive(it.status, it.completedLogicalDate, today)
            }
            .sortedWith(
                compareByDescending<TaskItem> { it.completedLogicalDate ?: it.createdLogicalDate }
                    .thenByDescending { it.completedAtUtc ?: it.createdAtUtc },
            )

        val todayScopeOpen = allOpen.filter { it.dueLocalDate == null || it.dueLocalDate <= today }
        val totalTodayCount = todayScopeOpen.size + completedToday.size
        val completedTodayCount = completedToday.size

        fun matchesFilter(item: TaskItem): Boolean {
            if (filter.priority != null && item.priority != filter.priority) return false
            if (filter.tag != null && filter.tag !in item.tags) return false
            if (filter.overdueOnly && !TaskLifecycleEngine.isOverdue(item.status, item.dueLocalDate, today)) return false
            return true
        }

        val pinned = allOpen
            .filter { it.isPinned && matchesFilter(it) }
            .sortedWith(comparator)

        val todayOpenNonPinned = allOpen
            .filter { !it.isPinned && (it.dueLocalDate == null || it.dueLocalDate <= today) && matchesFilter(it) }
            .sortedWith(
                compareByDescending<TaskItem> { TaskLifecycleEngine.isOverdue(it.status, it.dueLocalDate, today) }
                    .then(comparator),
            )

        val todayCompletedFiltered = if (filter.showCompletedToday) {
            completedToday.filter { matchesFilter(it) }
        } else {
            emptyList()
        }

        val upcoming = allOpen
            .filter { !it.isPinned && it.dueLocalDate != null && it.dueLocalDate > today && matchesFilter(it) }
            .sortedWith(compareBy<TaskItem> { it.dueLocalDate }.then(comparator))

        val yesterdayArchived = archivedLocal.filter { it.completedLogicalDate == yesterday }
        val summarySource = if (yesterdayArchived.isNotEmpty()) yesterdayArchived else archivedLocal
        val summaryPrefix = if (yesterdayArchived.isNotEmpty()) "Yesterday" else "Archive"
        val calibrated = summarySource.filter { it.hasFocusSessions }
        val archiveSummary = ArchiveSummaryPill(
            count = summarySource.size,
            totalEstimatedSec = calibrated.sumOf { (it.estimatedSec ?: 0).toLong() },
            totalActualSec = calibrated.sumOf { it.actualFocusSec },
            labelPrefix = summaryPrefix,
        )

        // Default expand the first pinned task with subtasks ONCE on initial load so collapsing it stays collapsed
        val currentExpanded = _uiState.value.expandedTaskIds
        val effectiveExpanded = if (!didApplyInitialDefaultExpand && pinned.isNotEmpty() && pinned.first().subtasks.isNotEmpty()) {
            didApplyInitialDefaultExpand = true
            setOf(pinned.first().id)
        } else {
            currentExpanded
        }

        _uiState.update {
            it.copy(
                todayLogicalDate = today,
                headerDateLabel = formatHeaderDate(today),
                completedTodayCount = completedTodayCount,
                totalTodayCount = totalTodayCount,
                pinnedTasks = pinned,
                todayTasks = todayOpenNonPinned + todayCompletedFiltered,
                upcomingTasks = upcoming,
                archivedTasksLocal = archivedLocal,
                allOpenTasks = allOpen,
                availableTags = allTags,
                archiveSummary = archiveSummary,
                expandedTaskIds = effectiveExpanded,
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
    }
}
