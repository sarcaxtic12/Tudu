package com.hyder.tudu.data

import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TaskEntity
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.shared.RecurrenceRule
import com.hyder.tudu.shared.ReminderOffsetUnit
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.TaskSubtask
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.computeReminderAtUtcMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Rich UI/domain projection of a Room [TaskEntity], enriched with parsed subtasks,
 * tags, recurrence rule, and aggregated actual Tab 2 focus seconds.
 */
data class TaskItem(
    val id: String,
    val title: String,
    val priority: TaskPriority,
    val status: String,
    val estimatedSec: Int?,
    val actualFocusSec: Long = 0L,
    val hasFocusSessions: Boolean = false,
    val initialDueLocalDate: String?,
    val dueLocalDate: String?,
    val dueTimeLocal: String? = null,
    val rescheduleCount: Int,
    val reminderAtUtc: Long?,
    val reminderPreset: ReminderPreset = ReminderPreset.OFF,
    val reminderCustomValue: Int? = null,
    val reminderCustomUnit: ReminderOffsetUnit? = null,
    val notes: String?,
    val subtasks: List<TaskSubtask>,
    val tags: List<String>,
    val recurrence: RecurrenceRule?,
    val createdAtUtc: Long,
    val createdTzIana: String,
    val createdLogicalDate: String,
    val firstStartedAtUtc: Long?,
    val completedAtUtc: Long?,
    val completedLogicalDate: String?,
    val version: Int,
) {
    val isOpen: Boolean get() = status == TaskLifecycleEngine.STATUS_OPEN
    val isCompleted: Boolean get() = status == TaskLifecycleEngine.STATUS_COMPLETED
    val isArchived: Boolean get() = status == TaskLifecycleEngine.STATUS_ARCHIVED
    val isPinned: Boolean get() = priority == TaskPriority.HIGH && isOpen
}

data class TaskDraft(
    val id: String? = null,
    val title: String = "",
    val priority: TaskPriority = TaskPriority.NONE,
    val dueLocalDate: String? = null,
    val dueTimeLocal: String? = null,
    val estimatedMinutes: Int? = null,
    val notes: String = "",
    val subtasks: List<TaskSubtask> = emptyList(),
    val tags: List<String> = emptyList(),
    val recurrence: RecurrenceRule? = null,
    val reminderAtUtc: Long? = null,
    val reminderPreset: ReminderPreset = ReminderPreset.OFF,
    val reminderCustomValue: Int? = null,
    val reminderCustomUnit: ReminderOffsetUnit? = null,
    val scheduleIntoFocus: Boolean = false,
)

class TaskRepository(
    private val db: TuduDatabase,
    private val localStore: RoomSyncLocalStore,
    private val reminderBridge: TaskReminderBridge? = null,
    private val syncTrigger: SyncTrigger? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun observeTasks(): Flow<List<TaskItem>> = combine(
        db.taskDao().observeActiveTasks(),
        db.focusDao().observeAllWorkSegmentsWithTask(),
    ) { entities, workSegments ->
        val focusSecondsByTask = mutableMapOf<String, Long>()
        for (seg in workSegments) {
            val taskIdBytes = seg.taskId ?: continue
            val taskId = UuidV7.formatBytes(taskIdBytes)
            focusSecondsByTask[taskId] = (focusSecondsByTask[taskId] ?: 0L) + seg.actualActiveSec.toLong()
        }
        entities.map { entity ->
            val idStr = UuidV7.formatBytes(entity.id)
            val actualSec = focusSecondsByTask[idStr]
            entity.toDomain(
                actualFocusSec = actualSec ?: 0L,
                hasFocusSessions = actualSec != null && actualSec > 0L,
            )
        }
    }

    suspend fun getById(taskId: String): TaskItem? {
        if (!UuidV7.isValid(taskId)) return null
        val bytes = UuidV7.parseToBytes(taskId)
        val entity = db.taskDao().getById(bytes) ?: return null
        val segments = db.focusDao().getSegmentsForTask(bytes)
        val totalFocus = segments.filter { it.segmentKind == "work" }.sumOf { it.actualActiveSec.toLong() }
        return entity.toDomain(actualFocusSec = totalFocus, hasFocusSessions = totalFocus > 0L)
    }

    suspend fun saveTask(
        draft: TaskDraft,
        nowUtc: Long,
        tzIana: String,
        cutoffHour: Int,
    ): TaskItem {
        val cleanTitle = draft.title.trim()
        require(cleanTitle.isNotEmpty()) { "Task title must not be blank" }

        val todayLogicalDate = Temporal.computeLogicalDate(nowUtc, tzIana, cutoffHour)
        val existing = draft.id?.takeIf { UuidV7.isValid(it) }?.let { db.taskDao().getById(UuidV7.parseToBytes(it)) }

        val entity = if (existing == null) {
            val sharedDraft = com.hyder.tudu.shared.TaskDraft(
                id = draft.id,
                title = draft.title,
                priority = draft.priority,
                dueLocalDate = draft.dueLocalDate,
                dueTimeLocal = draft.dueTimeLocal,
                estimatedMinutes = draft.estimatedMinutes,
                notes = draft.notes,
                subtasks = draft.subtasks,
                tags = draft.tags,
                recurrence = draft.recurrence,
                reminderAtUtc = draft.reminderAtUtc,
                reminderPreset = draft.reminderPreset,
                reminderCustomValue = draft.reminderCustomValue,
                reminderCustomUnit = draft.reminderCustomUnit ?: ReminderOffsetUnit.MINUTES,
                scheduleIntoFocus = draft.scheduleIntoFocus,
            )
            val created = sharedDraft.toTask(
                nowUtc = nowUtc,
                tzIana = tzIana,
                cutoffHour = cutoffHour,
            )
            // Preserve explicit reminderAtUtc if caller passed one with ReminderPreset.OFF (e.g. legacy tests)
            val resolvedReminderAtUtc = created.reminderAtUtc ?: draft.reminderAtUtc
            TaskEntity(
                id = UuidV7.parseToBytes(created.id),
                recurrenceRuleId = created.recurrenceRuleWire,
                title = created.title,
                priority = created.priority.value,
                status = created.status,
                estimatedSec = created.estimatedSec,
                initialDueLocalDate = created.initialDueLocalDate,
                dueLocalDate = created.dueLocalDate,
                dueTimeLocal = created.dueTimeLocal,
                rescheduleCount = created.rescheduleCount,
                reminderAtUtc = resolvedReminderAtUtc,
                reminderPreset = created.reminderPreset.wireValue,
                reminderCustomValue = created.reminderCustomValue,
                reminderCustomUnit = created.reminderCustomUnit?.wireValue,
                notes = created.notes,
                subtasksJson = if (created.subtasks.isEmpty()) null else json.encodeToString(ListSerializer(TaskSubtask.serializer()), created.subtasks),
                tagsJson = if (created.tags.isEmpty()) null else json.encodeToString(ListSerializer(String.serializer()), created.tags),
                createdAtUtc = created.createdAtUtc,
                createdTzIana = created.createdTzIana,
                createdLogicalDate = created.createdLogicalDate,
                firstStartedAtUtc = null,
                completedAtUtc = null,
                completedLogicalDate = null,
                version = 1,
                serverSeq = 0L,
                syncState = "pending",
                deletedAtUtc = null,
            )
        } else {
            val cleanTags = draft.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val cleanSubtasks = draft.subtasks.filter { it.title.trim().isNotEmpty() }
            val resolvedReminderAtUtc = if (draft.reminderPreset != ReminderPreset.OFF) {
                computeReminderAtUtcMillis(
                    dueDate = draft.dueLocalDate,
                    dueTime = draft.dueTimeLocal,
                    timeZoneId = tzIana,
                    preset = draft.reminderPreset,
                    customValue = draft.reminderCustomValue,
                    customUnit = draft.reminderCustomUnit,
                ) ?: draft.reminderAtUtc
            } else {
                draft.reminderAtUtc
            }
            TaskEntity(
                id = existing.id,
                recurrenceRuleId = draft.recurrence?.toWireString(),
                title = cleanTitle,
                priority = draft.priority.value,
                status = existing.status,
                estimatedSec = draft.estimatedMinutes?.takeIf { it > 0 }?.times(60),
                initialDueLocalDate = existing.initialDueLocalDate ?: draft.dueLocalDate,
                dueLocalDate = draft.dueLocalDate,
                dueTimeLocal = draft.dueTimeLocal?.trim()?.takeIf { it.isNotEmpty() },
                rescheduleCount = existing.rescheduleCount,
                reminderAtUtc = resolvedReminderAtUtc,
                reminderPreset = draft.reminderPreset.wireValue,
                reminderCustomValue = draft.reminderCustomValue,
                reminderCustomUnit = draft.reminderCustomUnit?.wireValue,
                notes = draft.notes.trim().takeIf { it.isNotEmpty() },
                subtasksJson = if (cleanSubtasks.isEmpty()) null else json.encodeToString(ListSerializer(TaskSubtask.serializer()), cleanSubtasks),
                tagsJson = if (cleanTags.isEmpty()) null else json.encodeToString(ListSerializer(String.serializer()), cleanTags),
                createdAtUtc = existing.createdAtUtc,
                createdTzIana = existing.createdTzIana,
                createdLogicalDate = existing.createdLogicalDate,
                firstStartedAtUtc = existing.firstStartedAtUtc,
                completedAtUtc = existing.completedAtUtc,
                completedLogicalDate = existing.completedLogicalDate,
                version = existing.version,
                serverSeq = existing.serverSeq,
                syncState = "pending",
                deletedAtUtc = null,
            )
        }

        val committed = localStore.commitTaskWithOutbox(entity, nowUtc = nowUtc)
        val taskIdStr = UuidV7.formatBytes(committed.id)

        if (committed.reminderAtUtc != null && committed.status == TaskLifecycleEngine.STATUS_OPEN) {
            reminderBridge?.scheduleReminder(
                taskId = taskIdStr,
                title = committed.title,
                triggerAtUtcMs = committed.reminderAtUtc,
                isHighPriority = committed.priority == TaskPriority.HIGH.value,
            )
        } else {
            reminderBridge?.cancelReminder(taskIdStr)
        }

        syncTrigger?.requestImmediateSync()
        return committed.toDomain()
    }

    /**
     * Toggles a task between open and completed.
     * - Completed tasks remain visible and crossed out until logical day cutoff.
     * - Completing a recurring task spawns the next recurrence instance cleanly.
     */
    suspend fun toggleCompleted(
        taskId: String,
        nowUtc: Long,
        tzIana: String,
        cutoffHour: Int,
        forceComplete: Boolean = false,
    ): TaskItem? {
        if (!UuidV7.isValid(taskId)) return null
        val bytes = UuidV7.parseToBytes(taskId)
        val existing = db.taskDao().getById(bytes) ?: return null
        val todayLogicalDate = Temporal.computeLogicalDate(nowUtc, tzIana, cutoffHour)

        val markDone = forceComplete || existing.status == TaskLifecycleEngine.STATUS_OPEN
        if (forceComplete && existing.status != TaskLifecycleEngine.STATUS_OPEN) {
            return existing.toDomain()
        }

        val updated = if (markDone) {
            existing.copy(
                status = TaskLifecycleEngine.STATUS_COMPLETED,
                completedAtUtc = nowUtc,
                completedLogicalDate = todayLogicalDate,
            )
        } else {
            existing.copy(
                status = TaskLifecycleEngine.STATUS_OPEN,
                completedAtUtc = null,
                completedLogicalDate = null,
            )
        }

        val committed = localStore.commitTaskWithOutbox(updated, nowUtc = nowUtc)
        if (markDone) {
            reminderBridge?.cancelReminder(taskId)
            val rule = RecurrenceRule.parse(existing.recurrenceRuleId)
            val nextDue = rule?.let {
                TaskLifecycleEngine.computeNextRecurrenceDate(
                    rule = it,
                    currentDueLocalDate = existing.dueLocalDate,
                    todayLogicalDate = todayLogicalDate,
                )
            }
            if (rule != null && nextDue != null) {
                val resetSubtasks = parseSubtasks(existing.subtasksJson)
                    .map { it.copy(completed = false) }
                val existingPreset = ReminderPreset.fromWire(existing.reminderPreset)
                val existingCustomUnit = ReminderOffsetUnit.fromWire(existing.reminderCustomUnit)
                val nextReminder = if (existingPreset != ReminderPreset.OFF) {
                    computeReminderAtUtcMillis(
                        dueDate = nextDue,
                        dueTime = existing.dueTimeLocal,
                        timeZoneId = tzIana,
                        preset = existingPreset,
                        customValue = existing.reminderCustomValue,
                        customUnit = existingCustomUnit,
                    )
                } else {
                    existing.reminderAtUtc?.let { prevReminder ->
                        val deltaDays = daysBetween(existing.dueLocalDate ?: todayLogicalDate, nextDue).coerceAtLeast(1)
                        prevReminder + deltaDays * 86_400_000L
                    }
                }
                val nextId = UuidV7.generateBytes(nowUtc + 1L)
                val nextEntity = TaskEntity(
                    id = nextId,
                    recurrenceRuleId = existing.recurrenceRuleId,
                    title = existing.title,
                    priority = existing.priority,
                    status = TaskLifecycleEngine.STATUS_OPEN,
                    estimatedSec = existing.estimatedSec,
                    initialDueLocalDate = nextDue,
                    dueLocalDate = nextDue,
                    dueTimeLocal = existing.dueTimeLocal,
                    rescheduleCount = 0,
                    reminderAtUtc = nextReminder,
                    reminderPreset = existing.reminderPreset,
                    reminderCustomValue = existing.reminderCustomValue,
                    reminderCustomUnit = existing.reminderCustomUnit,
                    notes = existing.notes,
                    subtasksJson = if (resetSubtasks.isEmpty()) null else json.encodeToString(ListSerializer(TaskSubtask.serializer()), resetSubtasks),
                    tagsJson = existing.tagsJson,
                    createdAtUtc = nowUtc + 1L,
                    createdTzIana = tzIana,
                    createdLogicalDate = todayLogicalDate,
                    firstStartedAtUtc = null,
                    completedAtUtc = null,
                    completedLogicalDate = null,
                    version = 1,
                    serverSeq = 0L,
                    syncState = "pending",
                    deletedAtUtc = null,
                )
                val savedNext = localStore.commitTaskWithOutbox(nextEntity, nowUtc = nowUtc + 1L)
                if (savedNext.reminderAtUtc != null) {
                    reminderBridge?.scheduleReminder(
                        taskId = UuidV7.formatBytes(savedNext.id),
                        title = savedNext.title,
                        triggerAtUtcMs = savedNext.reminderAtUtc,
                        isHighPriority = savedNext.priority == TaskPriority.HIGH.value,
                    )
                }
            }
        } else if (committed.reminderAtUtc != null && committed.reminderAtUtc > nowUtc) {
            reminderBridge?.scheduleReminder(
                taskId = taskId,
                title = committed.title,
                triggerAtUtcMs = committed.reminderAtUtc,
                isHighPriority = committed.priority == TaskPriority.HIGH.value,
            )
        }

        syncTrigger?.requestImmediateSync()
        return committed.toDomain()
    }

    suspend fun toggleSubtask(taskId: String, subtaskId: String, nowUtc: Long): TaskItem? {
        if (!UuidV7.isValid(taskId)) return null
        val existing = db.taskDao().getById(UuidV7.parseToBytes(taskId)) ?: return null
        val current = parseSubtasks(existing.subtasksJson)
        val updated = current.map { st ->
            if (st.id == subtaskId) st.copy(completed = !st.completed) else st
        }
        val committed = localStore.commitTaskWithOutbox(
            existing.copy(
                subtasksJson = json.encodeToString(ListSerializer(TaskSubtask.serializer()), updated),
            ),
            nowUtc = nowUtc,
        )
        syncTrigger?.requestImmediateSync()
        return committed.toDomain()
    }

    suspend fun togglePinPriority(taskId: String, nowUtc: Long): TaskItem? {
        if (!UuidV7.isValid(taskId)) return null
        val existing = db.taskDao().getById(UuidV7.parseToBytes(taskId)) ?: return null
        val nextPriority = if (existing.priority == TaskPriority.HIGH.value) {
            TaskPriority.NONE.value
        } else {
            TaskPriority.HIGH.value
        }
        val committed = localStore.commitTaskWithOutbox(
            existing.copy(priority = nextPriority),
            nowUtc = nowUtc,
        )
        syncTrigger?.requestImmediateSync()
        return committed.toDomain()
    }

    suspend fun rescheduleDueDate(taskId: String, newDueLocalDate: String?, nowUtc: Long): TaskItem? {
        if (!UuidV7.isValid(taskId)) return null
        val existing = db.taskDao().getById(UuidV7.parseToBytes(taskId)) ?: return null
        val committed = localStore.commitTaskWithOutbox(
            existing.copy(dueLocalDate = newDueLocalDate),
            nowUtc = nowUtc,
        )
        syncTrigger?.requestImmediateSync()
        return committed.toDomain()
    }

    suspend fun snoozeReminder(taskId: String, snoozeMinutes: Int, nowUtc: Long): TaskItem? {
        if (!UuidV7.isValid(taskId)) return null
        val existing = db.taskDao().getById(UuidV7.parseToBytes(taskId)) ?: return null
        val nextTrigger = nowUtc + snoozeMinutes * 60_000L
        val committed = localStore.commitTaskWithOutbox(
            existing.copy(reminderAtUtc = nextTrigger),
            nowUtc = nowUtc,
        )
        reminderBridge?.scheduleReminder(
            taskId = taskId,
            title = committed.title,
            triggerAtUtcMs = nextTrigger,
            isHighPriority = committed.priority == TaskPriority.HIGH.value,
        )
        syncTrigger?.requestImmediateSync()
        return committed.toDomain()
    }

    suspend fun softDeleteTask(taskId: String, nowUtc: Long) {
        if (!UuidV7.isValid(taskId)) return
        val existing = db.taskDao().getById(UuidV7.parseToBytes(taskId)) ?: return
        reminderBridge?.cancelReminder(taskId)
        localStore.commitTaskWithOutbox(
            task = existing.copy(deletedAtUtc = nowUtc),
            nowUtc = nowUtc,
            op = "delete",
        )
        syncTrigger?.requestImmediateSync()
    }

    suspend fun markFirstStartedIfNull(taskId: String, startedAtUtc: Long, nowUtc: Long) {
        if (!UuidV7.isValid(taskId)) return
        val existing = db.taskDao().getById(UuidV7.parseToBytes(taskId)) ?: return
        if (existing.firstStartedAtUtc != null) return
        localStore.commitTaskWithOutbox(
            task = existing.copy(firstStartedAtUtc = startedAtUtc),
            nowUtc = nowUtc,
        )
        syncTrigger?.requestImmediateSync()
    }

    /**
     * Enforces the logical-day midnight auto-archive transition (default 04:00 local):
     * any task completed on a previous logical day moves from `completed` -> `archived`
     * atomically with outbox tracking. Missed recurring tasks stay open & flagged Overdue
     * without losing their `recurrence_rule_id` linkage.
     */
    suspend fun runLogicalDayMaintenance(
        todayLogicalDate: String,
        nowUtc: Long,
        archiveYesterdayAtMidnight: Boolean = true,
    ): Int {
        if (!archiveYesterdayAtMidnight) return 0
        val all = db.taskDao().listAllNonDeleted()
        var archivedCount = 0
        for ((index, task) in all.withIndex()) {
            if (TaskLifecycleEngine.shouldAutoArchive(task.status, task.completedLogicalDate, todayLogicalDate)) {
                localStore.commitTaskWithOutbox(
                    task = task.copy(status = TaskLifecycleEngine.STATUS_ARCHIVED),
                    nowUtc = nowUtc + index,
                )
                archivedCount += 1
            }
        }
        if (archivedCount > 0) {
            syncTrigger?.requestImmediateSync()
        }
        return archivedCount
    }

    private fun TaskEntity.toDomain(
        actualFocusSec: Long = 0L,
        hasFocusSessions: Boolean = false,
    ): TaskItem = TaskItem(
        id = UuidV7.formatBytes(id),
        title = title,
        priority = TaskPriority.fromValue(priority),
        status = status,
        estimatedSec = estimatedSec,
        actualFocusSec = actualFocusSec,
        hasFocusSessions = hasFocusSessions,
        initialDueLocalDate = initialDueLocalDate,
        dueLocalDate = dueLocalDate,
        dueTimeLocal = dueTimeLocal,
        rescheduleCount = rescheduleCount,
        reminderAtUtc = reminderAtUtc,
        reminderPreset = ReminderPreset.fromWire(reminderPreset),
        reminderCustomValue = reminderCustomValue,
        reminderCustomUnit = ReminderOffsetUnit.fromWire(reminderCustomUnit),
        notes = notes,
        subtasks = parseSubtasks(subtasksJson),
        tags = parseTags(tagsJson),
        recurrence = RecurrenceRule.parse(recurrenceRuleId),
        createdAtUtc = createdAtUtc,
        createdTzIana = createdTzIana,
        createdLogicalDate = createdLogicalDate,
        firstStartedAtUtc = firstStartedAtUtc,
        completedAtUtc = completedAtUtc,
        completedLogicalDate = completedLogicalDate,
        version = version,
    )

    private fun parseSubtasks(raw: String?): List<TaskSubtask> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(TaskSubtask.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun parseTags(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun daysBetween(fromIso: String, toIso: String): Int {
        var cursor = fromIso
        var days = 0
        while (cursor < toIso && days < 400) {
            cursor = Temporal.addDays(cursor, 1)
            days += 1
        }
        return days
    }
}
