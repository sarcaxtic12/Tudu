package com.hyder.tudu.feature

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.hyder.tudu.app.InMemoryPreferencesStore
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.data.local.IncrementalVacuumDriver
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.feature.focus.FocusViewModel
import com.hyder.tudu.feature.menu.MenuViewModel
import com.hyder.tudu.feature.tasks.FocusDurationUnit
import com.hyder.tudu.feature.tasks.TaskTapOutcome
import com.hyder.tudu.feature.tasks.TasksViewModel
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.BlockStatus
import com.hyder.tudu.shared.BreakOverride
import com.hyder.tudu.shared.EarlyCompletionResolution
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.LateStartResolution
import com.hyder.tudu.shared.LiveTimerAction
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.LiveTimerSnapshot
import com.hyder.tudu.shared.LongPauseResolution
import com.hyder.tudu.shared.OverflowResolution
import com.hyder.tudu.shared.RecurrenceFrequency
import com.hyder.tudu.shared.RecurrenceRule
import com.hyder.tudu.shared.ReminderOffsetUnit
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.ScheduleMode
import com.hyder.tudu.shared.ScheduledBlock
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SegmentKind
import com.hyder.tudu.shared.SegmenterPrompt
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskReminderAction
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.TaskSubtask
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.computeReminderAtUtcMillis
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeLiveTimerBridge : LiveTimerBridge {
    val snapshots = mutableListOf<LiveTimerSnapshot>()
    var stopCount = 0
    val actionFlow = MutableSharedFlow<LiveTimerAction>(extraBufferCapacity = 8)
    override val actions: Flow<LiveTimerAction> = actionFlow

    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) {
        snapshots.add(
            LiveTimerSnapshot(
                blockTitle = blockTitle,
                totalSeconds = remainingSeconds,
                elapsedSeconds = 0L,
                remainingSeconds = remainingSeconds,
                isOvertime = isOvertime,
            ),
        )
    }

    override fun startOrUpdate(snapshot: LiveTimerSnapshot) {
        snapshots.add(snapshot)
    }

    override fun stop() {
        stopCount += 1
    }
}

private class FakeTaskReminderBridge : TaskReminderBridge {
    val scheduled = mutableMapOf<String, Long>()
    val cancelled = mutableListOf<String>()
    val actionFlow = MutableSharedFlow<TaskReminderAction>(extraBufferCapacity = 8)
    override val actions: Flow<TaskReminderAction> = actionFlow

    override fun scheduleReminder(taskId: String, title: String, triggerAtUtcMs: Long, isHighPriority: Boolean) {
        scheduled[taskId] = triggerAtUtcMs
    }

    override fun cancelReminder(taskId: String) {
        scheduled.remove(taskId)
        cancelled.add(taskId)
    }
}

private class FakeCredentialStore : SecureTokenStore, MutableServerEndpointProvider {
    private var token: String? = null
    private var url: String? = null
    override fun getApiToken(): String? = token
    override fun setApiToken(token: String) { this.token = token }
    override fun clearApiToken() { this.token = null }
    override fun getBaseUrl(): String? = url
    override fun setBaseUrl(url: String) { this.url = url }
}

class Phase3TasksAndFocusViewModelTest {

    private fun openTempDatabase(): Pair<TuduDatabase, File> {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-phase3-vm-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_phase3_test.db")
        val db = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        return db to dir
    }

    private suspend fun awaitCondition(
        timeoutMs: Long = 3_000L,
        description: String = "condition",
        predicate: suspend () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(20L)
        }
        assertTrue(predicate(), "Timed out waiting for: $description")
    }

    @Test
    fun taskMutationsPreserveImmutableFieldsAutoPinAndRollOverMidnightArchive() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val reminders = FakeTaskReminderBridge()
            val taskRepo = TaskRepository(db, localStore, reminderBridge = reminders)
            val prefs = InMemoryPreferencesStore()

            // 2026-12-14 15:00 EST = 2026-12-14T20:00:00Z
            var nowUtc = 1797278400000L
            val vm = TasksViewModel(
                repository = taskRepo,
                preferencesStore = prefs,
                reminderBridge = reminders,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
                initialCutoffHour = 4,
            )

            // 1. Create a High-priority task with subtasks, tags, and OS reminder -> auto-pins
            vm.openNewTaskComposer()
            vm.updateComposerDraft {
                TaskDraft(
                    title = "COMP 2804 Assignment",
                    priority = TaskPriority.HIGH,
                    dueLocalDate = "2026-12-14",
                    estimatedMinutes = 45,
                    notes = "Proofs 1-4",
                    subtasks = listOf(
                        TaskSubtask("sub-1", "Read notes", false),
                        TaskSubtask("sub-2", "Write proof", false),
                    ),
                    tags = listOf("School", "Math", "Urgent"),
                    reminderAtUtc = nowUtc + 3_600_000L,
                )
            }
            vm.saveComposerDraft()
            awaitCondition(description = "pinned task appears") { vm.uiState.value.pinnedTasks.size == 1 }

            val created = vm.uiState.value.pinnedTasks.first()
            assertEquals("2026-12-14", created.initialDueLocalDate)
            assertEquals(0, created.rescheduleCount)
            assertTrue(reminders.scheduled.containsKey(created.id))
            assertTrue(db.syncOutboxDao().countPending() >= 1)

            // 2. Reschedule due date -> initial_due_local_date stays immutable, reschedule_count increments
            vm.rescheduleTask(created.id, "2026-12-15")
            awaitCondition(description = "reschedule persisted") {
                taskRepo.getById(created.id)?.rescheduleCount == 1
            }
            val rescheduled = taskRepo.getById(created.id)!!
            assertEquals("2026-12-14", rescheduled.initialDueLocalDate)
            assertEquals("2026-12-15", rescheduled.dueLocalDate)
            assertEquals(1, rescheduled.rescheduleCount)

            // 3. Toggle subtask
            vm.toggleSubtask(created.id, "sub-1")
            awaitCondition(description = "subtask toggled") {
                taskRepo.getById(created.id)?.subtasks?.first { it.id == "sub-1" }?.completed == true
            }

            // 4. Complete task today -> stays visible crossed-out in Today until 04:00 cutoff
            vm.toggleTaskCompleted(created.id)
            awaitCondition(description = "completed task moves to today completed") {
                vm.uiState.value.pinnedTasks.isEmpty() &&
                    vm.uiState.value.todayTasks.any { it.id == created.id && it.isCompleted }
            }
            assertEquals(0, vm.uiState.value.archivedTasksLocal.size)
            assertTrue(reminders.cancelled.contains(created.id))

            // 5. Advance clock to 2026-12-15 03:30 EST (still logical date 2026-12-14 before 04:00 cutoff)
            nowUtc += (12L * 3600L + 1800L) * 1000L
            vm.refreshLogicalDay()
            delay(100L)
            assertEquals("2026-12-14", vm.uiState.value.todayLogicalDate)
            assertEquals(0, vm.uiState.value.archivedTasksLocal.size)

            // 6. Advance clock past 04:00 cutoff (2026-12-15 04:15 EST) -> auto-archives!
            nowUtc += 45L * 60L * 1000L
            vm.refreshLogicalDay()
            awaitCondition(description = "midnight archive transition") {
                vm.uiState.value.todayLogicalDate == "2026-12-15" &&
                    vm.uiState.value.archivedTasksLocal.size == 1
            }
            assertEquals(TaskLifecycleEngine.STATUS_ARCHIVED, taskRepo.getById(created.id)!!.status)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun recurringTaskRollsOverOverdueWhenMissedAndSpawnsNextOnCompletion() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val reminders = FakeTaskReminderBridge()
            val taskRepo = TaskRepository(db, localStore, reminderBridge = reminders)

            // Logical date 2026-12-14
            val nowUtc = 1797278400000L
            val vm = TasksViewModel(
                repository = taskRepo,
                reminderBridge = reminders,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
            )

            // Create daily recurring task due 2026-12-13 (missed yesterday!)
            vm.updateComposerDraft {
                TaskDraft(
                    title = "Daily Mobility",
                    priority = TaskPriority.NONE,
                    dueLocalDate = "2026-12-13",
                    estimatedMinutes = 15,
                    recurrence = RecurrenceRule(RecurrenceFrequency.DAILY),
                )
            }
            vm.saveComposerDraft()
            awaitCondition(description = "overdue recurring task visible in Today") {
                vm.uiState.value.todayTasks.isNotEmpty()
            }

            // Missed recurring task stays open in Today marked Overdue and preserves recurrence rule
            val overdueItem = vm.uiState.value.todayTasks.first()
            assertTrue(TaskLifecycleEngine.isOverdue(overdueItem.status, overdueItem.dueLocalDate, "2026-12-14"))
            assertEquals(RecurrenceFrequency.DAILY, overdueItem.recurrence?.frequency)

            // Completing via OS reminder action marks it done AND spawns next day's instance (2026-12-15)
            reminders.actionFlow.emit(TaskReminderAction.MarkDone(overdueItem.id))
            awaitCondition(description = "next recurring task spawned in upcoming") {
                vm.uiState.value.upcomingTasks.any { it.title == "Daily Mobility" }
            }

            val nextRecurring = vm.uiState.value.upcomingTasks.first { it.title == "Daily Mobility" }
            assertEquals("2026-12-15", nextRecurring.dueLocalDate)
            assertEquals(RecurrenceFrequency.DAILY, nextRecurring.recurrence?.frequency)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun focusViewModelLinksTab1FirstStartedOvertimeLiveUpdatesPersistenceAndUndo() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val taskRepo = TaskRepository(db, localStore)
            val focusRepo = FocusRepository(db, localStore)
            val timerBridge = FakeLiveTimerBridge()
            val prefs = InMemoryPreferencesStore()

            var nowUtc = 1797278400000L
            val tasksVm = TasksViewModel(
                repository = taskRepo,
                preferencesStore = prefs,
                scope = vmScope,
                clockUtcMs = { nowUtc },
            )
            val focusVm = FocusViewModel(
                focusRepository = focusRepo,
                taskRepository = taskRepo,
                liveTimerBridge = timerBridge,
                preferencesStore = prefs,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                enableRealtimeTicker = false,
            )

            // Create two tasks in Tab 1
            val taskA = taskRepo.saveTask(
                TaskDraft(title = "Write Essay", priority = TaskPriority.HIGH, estimatedMinutes = 30, dueLocalDate = "2026-12-14"),
                nowUtc = nowUtc,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val taskB = taskRepo.saveTask(
                TaskDraft(title = "Review Notes", priority = TaskPriority.NONE, estimatedMinutes = 30, dueLocalDate = "2026-12-14"),
                nowUtc = nowUtc + 1000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )

            // Queue taskB then one-tap Start Focus on taskA
            focusVm.queueTask(taskB)
            focusVm.startFocusOnTask(taskA)

            // Verify first_started_at_utc recorded on taskA
            awaitCondition(description = "first_started_at_utc recorded") {
                taskRepo.getById(taskA.id)?.firstStartedAtUtc != null
            }
            assertNotNull(focusVm.uiState.value.activeTimerMiniBar)
            assertEquals("Write Essay", focusVm.uiState.value.activeTimerMiniBar!!.blockTitle)

            // Pause for 6 minutes (> 5m threshold) and resume -> triggers LongPause prompt
            focusVm.togglePauseResume(reasonTag = "coffee")
            nowUtc += 360_000L
            focusVm.togglePauseResume()
            assertTrue(focusVm.uiState.value.session.activePrompt is SegmenterPrompt.LongPause)
            focusVm.resolveLongPause(LongPauseResolution.TRIM_BREAKS)
            assertNull(focusVm.uiState.value.session.activePrompt)

            // Inline break override on upcoming break
            val upcomingBreak = focusVm.uiState.value.session.blocks.first { it.kind == SegmentKind.BREAK }
            focusVm.overrideBreak(upcomingBreak.id, BreakOverride.Minutes(15))
            assertEquals(
                15,
                focusVm.uiState.value.session.blocks.first { it.id == upcomingBreak.id }.plannedMinutes,
            )

            // Tick past 30m (1800s + 65s overtime) -> flips to OVERTIME + opens Block-End Sheet + Live Update overtime
            focusVm.advanceTimerBy(1865L)
            assertEquals(BlockStatus.OVERTIME, focusVm.uiState.value.activeBlock!!.status)
            assertTrue(focusVm.uiState.value.showBlockEndSheet)
            assertTrue(timerBridge.snapshots.last().isOvertime)
            assertEquals("+01:05", focusVm.uiState.value.activeTimerMiniBar!!.formattedTime)

            // Lock-screen action +5m extends active block cleanly
            timerBridge.actionFlow.emit(LiveTimerAction.EXTEND_5M)
            awaitCondition(description = "lock-screen +5m action processed") {
                focusVm.uiState.value.activeBlock?.status == BlockStatus.ACTIVE
            }
            assertFalse(focusVm.uiState.value.showBlockEndSheet)
            assertNotNull(focusVm.uiState.value.undoDecision)

            // Undo reverts extension back to overtime sheet
            focusVm.undoLastDecision()
            assertEquals(BlockStatus.OVERTIME, focusVm.uiState.value.activeBlock!!.status)
            assertTrue(focusVm.uiState.value.showBlockEndSheet)

            // Complete & advance -> Undo within window MUST NOT persist duplicate segment!
            focusVm.applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
            focusVm.undoLastDecision()
            delay(80L)
            assertEquals(0, db.focusDao().countSegments())
            assertEquals(BlockStatus.OVERTIME, focusVm.uiState.value.activeBlock!!.status)

            // Re-complete & flush pending commit -> persists FocusSegment + FocusPause ONCE + offers marking taskA done in Tab 1
            focusVm.applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
            focusVm.flushPendingCommit()
            awaitCondition(description = "segment and pause persisted to Room once") {
                db.focusDao().countSegments() == 1 && db.focusDao().countPauses() == 1
            }

            // Pulling multiple tasks mid-session assigns strictly unique LazyColumn keys
            val taskC = taskRepo.saveTask(
                TaskDraft(title = "Task C", priority = TaskPriority.NONE, estimatedMinutes = 15, dueLocalDate = "2026-12-14"),
                nowUtc = nowUtc + 2000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val taskD = taskRepo.saveTask(
                TaskDraft(title = "Task D", priority = TaskPriority.NONE, estimatedMinutes = 15, dueLocalDate = "2026-12-14"),
                nowUtc = nowUtc + 3000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            focusVm.pullTasksIntoSchedule(listOf(taskC, taskD))
            val allBlockIds = focusVm.uiState.value.session.blocks.map { it.id }
            assertEquals(allBlockIds.size, allBlockIds.distinct().size)

            assertEquals(1865L, taskRepo.getById(taskA.id)!!.actualFocusSec)
            assertTrue(taskRepo.getById(taskA.id)!!.hasFocusSessions)
            assertEquals(taskA.id, focusVm.uiState.value.linkedTaskCompletionOffer?.taskId)

            // Confirming completion marks taskA completed in Tab 1!
            focusVm.confirmCompleteLinkedTask { id -> tasksVm.completeTaskFromExternal(id) }
            awaitCondition(description = "linked task marked completed in Tab 1") {
                taskRepo.getById(taskA.id)?.status == TaskLifecycleEngine.STATUS_COMPLETED &&
                    focusVm.uiState.value.dailySummary.hasData
            }
            assertEquals(1865L, focusVm.uiState.value.dailySummary.totalActiveFocusSec)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun focusDynamicScheduleIntelligenceHandlesOverflowLateStartEarlyReclaimAndSettingsSync() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val taskRepo = TaskRepository(db, localStore)
            val focusRepo = FocusRepository(db, localStore)
            val prefs = InMemoryPreferencesStore()
            val creds = FakeCredentialStore()

            val nowUtc = 1797278400000L
            val focusVm = FocusViewModel(
                focusRepository = focusRepo,
                taskRepository = taskRepo,
                preferencesStore = prefs,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                enableRealtimeTicker = false,
            )
            val menuVm = MenuViewModel(
                userSettingsRepository = null,
                preferencesStore = prefs,
                tokenStore = creds,
                endpointProvider = creds,
                permissionsBridge = null,
                syncTrigger = null,
                healthClientFactory = { null },
                scope = vmScope,
                onPreferencesApplied = { snap ->
                    focusVm.applySettingsUpdate(
                        snap.logicalDayCutoffHour,
                        snap.lateStartSilentThresholdMinutes,
                        snap.lateStartDefaultAction,
                        snap.defaultBreakMinutes,
                    )
                },
            )

            // Configure tight 60-minute window 09:00..10:00 and queue two 45m tasks -> triggers Overflow
            focusVm.updateWorkWindow(startMinuteOfDay = 9 * 60, endMinuteOfDay = 10 * 60, defaultBreakMinutes = 10)
            val t1 = taskRepo.saveTask(TaskDraft(title = "Task 1", estimatedMinutes = 45), nowUtc, Temporal.DEFAULT_TZ_IANA, 4)
            val t2 = taskRepo.saveTask(TaskDraft(title = "Task 2", estimatedMinutes = 45), nowUtc + 1, Temporal.DEFAULT_TZ_IANA, 4)
            focusVm.pullTasksIntoSchedule(listOf(t1, t2))
            assertTrue(focusVm.uiState.value.session.activePrompt is SegmenterPrompt.Overflow)
            focusVm.resolveOverflow(OverflowResolution.EXTEND_END)
            assertNull(focusVm.uiState.value.session.activePrompt)

            // Late start 12m past 09:00 (threshold 5m) -> prompts LateStart
            focusVm.startSessionOrNextBlock(evaluateLateStart = true, actualStartMinuteOverride = 9 * 60 + 12)
            assertTrue(focusVm.uiState.value.session.activePrompt is SegmenterPrompt.LateStart)
            focusVm.resolveLateStart(LateStartResolution.SHIFT_WINDOW, actualStartMinuteOverride = 9 * 60 + 12)
            assertNotNull(focusVm.uiState.value.activeBlock)

            // Complete active block early -> opens EarlyCompletion prompt -> Bank Buffer
            focusVm.advanceTimerBy(300L)
            focusVm.completeActiveBlockEarly()
            assertTrue(focusVm.uiState.value.session.activePrompt is SegmenterPrompt.EarlyCompletion)
            focusVm.resolveEarlyCompletion(EarlyCompletionResolution.BANK_BUFFER)
            assertTrue(focusVm.uiState.value.session.bankedBufferSec > 0L)

            // Verify Menu preferences persistence & credentials save
            menuVm.setLogicalDayCutoffHour(3)
            menuVm.setLateStartThreshold(10)
            menuVm.setLateStartDefaultAction(LateStartDefaultAction.TRIM_BREAKS)
            menuVm.onServerBaseUrlInput("https://tudu.example.ts.net:10000")
            menuVm.onApiTokenInput("secret-token-value")
            menuVm.saveServerCredentials()
            assertEquals(3, prefs.load().logicalDayCutoffHour)
            assertEquals(10, focusVm.uiState.value.session.config.lateStartSilentThresholdMinutes)
            assertEquals("https://tudu.example.ts.net:10000", creds.getBaseUrl())
            assertTrue(menuVm.uiState.value.hasStoredToken)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun phase3TwoTapSubtasksComposerTransitionsCustomTagRemindersYesterdayArchiveAndPrioritySort() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val reminders = FakeTaskReminderBridge()
            val prefs = InMemoryPreferencesStore()
            val taskRepo = TaskRepository(db, localStore, reminderBridge = reminders)
            val focusRepo = FocusRepository(db, localStore)
            val settingsRepo = UserSettingsRepository(db, localStore, preferencesStore = prefs)

            // 2026-12-20 15:00 EST = 2026-12-20T20:00:00Z
            var nowUtc = 1797796800000L
            val vm = TasksViewModel(
                repository = taskRepo,
                userSettingsRepository = settingsRepo,
                preferencesStore = prefs,
                reminderBridge = reminders,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
                initialCutoffHour = 4,
            )

            // 1. D1 -> D1+ -> D2 composer state transitions + inline + Tag persisting to UserSettingsRepository
            vm.openNewTaskComposer()
            assertFalse(vm.uiState.value.composerState.isAdvancedMode)
            assertFalse(vm.uiState.value.composerState.isDueDateReminderExpanded)
            assertFalse(vm.uiState.value.composerState.isFullHeight)

            vm.toggleDueDateReminderExpanded()
            assertTrue(vm.uiState.value.composerState.isDueDateReminderExpanded)
            assertNull(vm.uiState.value.composerState.dueDateLocal)
            assertNull(vm.uiState.value.composerState.dueTimeLocal)

            vm.toggleComposerAdvancedMode()
            assertTrue(vm.uiState.value.composerState.isAdvancedMode)
            assertTrue(vm.uiState.value.composerState.isFullHeight)
            assertFalse(vm.uiState.value.composerState.isDueDateReminderExpanded)

            vm.setAddingTag(true)
            vm.updateNewTagDraft("COMP 2804")
            vm.addCustomTag("COMP 2804")
            assertTrue("COMP 2804" in vm.uiState.value.composerState.selectedTags)
            assertFalse(vm.uiState.value.composerState.isAddingTag)
            awaitCondition(description = "custom tag persisted to UserSettingsRepository") {
                "COMP 2804" in settingsRepo.getSettings().customTags
            }

            // 2. Test all 9 ReminderPreset values schedule/cancel via TaskReminderBridge
            val dueDate = "2026-12-20"
            val dueTime = "17:30"
            for (preset in ReminderPreset.entries) {
                vm.openNewTaskComposer()
                vm.updateComposerState {
                    it.copy(
                        title = "Preset ${preset.wireValue}",
                        dueDateLocal = dueDate,
                        dueTimeLocal = dueTime,
                        reminderPreset = preset,
                        reminderCustomValue = 45,
                        reminderCustomUnit = ReminderOffsetUnit.MIN,
                    )
                }
                vm.saveComposerDraft()
                awaitCondition(description = "task saved for preset ${preset.wireValue}") {
                    vm.uiState.value.allOpenTasks.any { t -> t.title == "Preset ${preset.wireValue}" }
                }
                val saved = vm.uiState.value.allOpenTasks.first { it.title == "Preset ${preset.wireValue}" }
                val expectedTrigger = computeReminderAtUtcMillis(
                    dueDate = dueDate,
                    dueTime = dueTime,
                    timeZoneId = Temporal.DEFAULT_TZ_IANA,
                    preset = preset,
                    customValue = if (preset == ReminderPreset.CUSTOM) 45 else null,
                    customUnit = if (preset == ReminderPreset.CUSTOM) ReminderOffsetUnit.MIN else null,
                )
                if (preset == ReminderPreset.OFF) {
                    assertNull(saved.reminderAtUtc)
                    assertTrue(reminders.cancelled.contains(saved.id))
                } else {
                    assertNotNull(expectedTrigger)
                    assertEquals(expectedTrigger, saved.reminderAtUtc)
                    assertEquals(expectedTrigger, reminders.scheduled[saved.id])
                }
            }

            // 3. Two-tap subtask expansion: 0 subtasks -> OPEN_EDIT; >0 subtasks -> 1st tap expands, 2nd tap opens edit
            val noSubTask = taskRepo.saveTask(
                TaskDraft(title = "No Subtasks", priority = TaskPriority.NONE, dueLocalDate = "2026-12-20"),
                nowUtc = nowUtc + 10L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val withSubTask = taskRepo.saveTask(
                TaskDraft(
                    title = "With Subtasks",
                    priority = TaskPriority.HIGH,
                    dueLocalDate = "2026-12-20",
                    subtasks = listOf(TaskSubtask("s1", "Step 1", false)),
                ),
                nowUtc = nowUtc + 20L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            awaitCondition(description = "subtask test items visible") {
                vm.uiState.value.displayTodayTasks.any { it.id == withSubTask.id }
            }

            assertEquals(TaskTapOutcome.OPEN_EDIT, vm.onTaskTapped(noSubTask))
            assertEquals(noSubTask.id, vm.uiState.value.composerState.editingTaskId)
            assertNull(vm.uiState.value.expandedTaskId)

            assertEquals(TaskTapOutcome.EXPANDED_SUBTASKS, vm.onTaskTapped(withSubTask))
            assertEquals(withSubTask.id, vm.uiState.value.expandedTaskId)

            assertEquals(TaskTapOutcome.OPEN_EDIT, vm.onTaskTapped(withSubTask))
            assertEquals(withSubTask.id, vm.uiState.value.composerState.editingTaskId)
            assertTrue(vm.uiState.value.composerState.isFullHeight)

            // 4. Focus duration custom conversion (2 hr -> 120 min)
            vm.updateFocusDurationCustom("2", FocusDurationUnit.HR)
            assertEquals(120, vm.uiState.value.composerState.estimatedMinutes)

            // 5. autoOrderByPriority sorting: ON (High -> Med -> None) vs OFF (manual order preserved)
            val medTask = taskRepo.saveTask(
                TaskDraft(title = "Med Task", priority = TaskPriority.MEDIUM, dueLocalDate = "2026-12-20"),
                nowUtc = nowUtc + 30L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            awaitCondition(description = "med task loaded") {
                vm.uiState.value.displayTodayTasks.any { it.id == medTask.id }
            }
            val autoOrdered = vm.uiState.value.displayTodayTasks
            val highIdx = autoOrdered.indexOfFirst { it.id == withSubTask.id }
            val medIdx = autoOrdered.indexOfFirst { it.id == medTask.id }
            val noneIdx = autoOrdered.indexOfFirst { it.id == noSubTask.id }
            assertTrue(highIdx < medIdx && medIdx < noneIdx, "Expected High < Med < None when autoOrderByPriority=true")

            // Turn OFF autoOrderByPriority and move medTask ahead of withSubTask
            settingsRepo.updatePreferences(nowUtc = nowUtc + 40L) { it.copy(autoOrderByPriority = false) }
            awaitCondition(description = "autoOrderByPriority=false observed") {
                !vm.uiState.value.autoOrderByPriority
            }
            val currentIds = vm.uiState.value.displayTodayTasks.map { it.id }
            val medPos = currentIds.indexOf(medTask.id)
            vm.moveTaskWithinSection(currentIds, medTask.id, -medPos)
            assertEquals(medTask.id, vm.uiState.value.displayTodayTasks.first().id)

            // 6. Yesterday Archive Est-vs-Act computation (with Focus run vs No Focus run)
            val yesterdayUtc = nowUtc - 24L * 3600L * 1000L
            val yestFocused = taskRepo.saveTask(
                TaskDraft(title = "SYSC 3303 Lab", estimatedMinutes = 120, dueLocalDate = "2026-12-19"),
                nowUtc = yesterdayUtc,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val yestUnfocused = taskRepo.saveTask(
                TaskDraft(title = "Pick up groceries", dueLocalDate = "2026-12-19"),
                nowUtc = yesterdayUtc + 1000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            // Persist a 95m (5700s) work segment for yestFocused
            focusRepo.persistBlock(
                block = ScheduledBlock(
                    id = "blk-yest-1",
                    kind = SegmentKind.WORK,
                    title = yestFocused.title,
                    taskId = yestFocused.id,
                    plannedSec = 7200L,
                    startMinuteOfDay = 9 * 60,
                    endMinuteOfDay = 11 * 60,
                    actualActiveSec = 5700L,
                ),
                pausesForBlock = emptyList(),
                startedAtUtc = yesterdayUtc + 2000L,
                endedAtUtc = yesterdayUtc + 5702_000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            taskRepo.toggleCompleted(yestFocused.id, nowUtc = yesterdayUtc + 6000_000L, tzIana = Temporal.DEFAULT_TZ_IANA, cutoffHour = 4)
            taskRepo.toggleCompleted(yestUnfocused.id, nowUtc = yesterdayUtc + 6001_000L, tzIana = Temporal.DEFAULT_TZ_IANA, cutoffHour = 4)
            vm.refreshLogicalDay()

            awaitCondition(description = "yesterday archive items computed with Est-vs-Act") {
                vm.uiState.value.yesterdayArchivedTasks.size == 2
            }
            val focusedArchive = vm.uiState.value.yesterdayArchivedTasks.first { it.task.id == yestFocused.id }
            val unfocusedArchive = vm.uiState.value.yesterdayArchivedTasks.first { it.task.id == yestUnfocused.id }
            assertTrue(focusedArchive.hasFocusRun)
            assertEquals(7200L, focusedArchive.estimatedSec)
            assertEquals(5700L, focusedArchive.actualFocusSec)
            assertFalse(unfocusedArchive.hasFocusRun)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun phase4BreakStepperOverridesBreakBankDoneEarlyLogicalDayResetAndMiniBarAccuracy() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            val taskRepo = TaskRepository(db, localStore)
            val focusRepo = FocusRepository(db, localStore)
            val settingsRepo = UserSettingsRepository(db, localStore, preferencesStore = prefs)

            // 2026-12-20 15:00 EST = 2026-12-20T20:00:00Z
            var nowUtc = 1797796800000L
            val focusVm = FocusViewModel(
                focusRepository = focusRepo,
                taskRepository = taskRepo,
                userSettingsRepository = settingsRepo,
                preferencesStore = prefs,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
                enableRealtimeTicker = false,
            )

            // 1. Observe UserSettingsRepository updates (mode, default work block duration, default break)
            settingsRepo.updatePreferences(nowUtc = nowUtc) {
                it.copy(
                    defaultScheduleMode = "CONSECUTIVE",
                    defaultWorkBlockMinutes = 45,
                    defaultBreakMinutes = 15,
                )
            }
            awaitCondition(description = "UserSettingsRepository focus defaults observed") {
                val cfg = focusVm.uiState.value.session.config
                cfg.mode == ScheduleMode.FOCUS &&
                    cfg.roundRobinQuantumMinutes == 45 &&
                    cfg.defaultBreakMinutes == 15
            }

            // Switch back to Round-Robin 30m work / 10m break for deterministic timeline checks
            settingsRepo.updatePreferences(nowUtc = nowUtc + 100L) {
                it.copy(
                    defaultScheduleMode = ScheduleMode.ROUND_ROBIN.name,
                    defaultWorkBlockMinutes = 30,
                    defaultBreakMinutes = 10,
                )
            }
            awaitCondition(description = "Round-Robin 30m/10m defaults observed") {
                val cfg = focusVm.uiState.value.session.config
                cfg.mode == ScheduleMode.ROUND_ROBIN &&
                    cfg.roundRobinQuantumMinutes == 30 &&
                    cfg.defaultBreakMinutes == 10
            }

            val task1 = taskRepo.saveTask(
                TaskDraft(title = "COMP 2804 Problem Set", priority = TaskPriority.HIGH, estimatedMinutes = 60, dueLocalDate = "2026-12-20"),
                nowUtc = nowUtc + 200L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val task2 = taskRepo.saveTask(
                TaskDraft(title = "Co-op API PR Review", priority = TaskPriority.MEDIUM, estimatedMinutes = 30, dueLocalDate = "2026-12-20"),
                nowUtc = nowUtc + 300L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            focusVm.pullTasksIntoSchedule(listOf(task1, task2))

            // Expect 3 work blocks (30m each) + 2 breaks (10m each) -> breakBankMinutes == 20
            val initialBlocks = focusVm.uiState.value.session.blocks
            val firstBreak = initialBlocks.first { it.kind == SegmentKind.BREAK }
            val slot0 = firstBreak.breakSlotIndex!!
            val blockAfterBreakBefore = initialBlocks[initialBlocks.indexOf(firstBreak) + 1]
            assertEquals(10, firstBreak.plannedMinutes)
            assertFalse(firstBreak.isCustomOverride)
            assertEquals(20, focusVm.uiState.value.breakBankMinutes)

            // 2. Open break stepper & apply 20m override on slot 0 -> isCustomOverride=true, downstream shifts +10m, breakBank=30m
            focusVm.openBreakStepper(slot0)
            assertEquals(slot0, focusVm.uiState.value.editingBreakSlotIndex)

            focusVm.setBreakOverride(slot0, 20)
            assertNull(focusVm.uiState.value.editingBreakSlotIndex)
            assertEquals(20, focusVm.uiState.value.breakDurationOverrides[slot0])
            assertEquals(30, focusVm.uiState.value.breakBankMinutes)

            val afterOverrideBlocks = focusVm.uiState.value.session.blocks
            val overriddenBreak = afterOverrideBlocks.first { it.breakSlotIndex == slot0 }
            val blockAfterBreakOverridden = afterOverrideBlocks[afterOverrideBlocks.indexOf(overriddenBreak) + 1]
            assertTrue(overriddenBreak.isCustomOverride)
            assertEquals(20, overriddenBreak.plannedMinutes)
            assertEquals(blockAfterBreakBefore.startMinuteOfDay + 10, blockAfterBreakOverridden.startMinuteOfDay)
            assertEquals(blockAfterBreakBefore.endMinuteOfDay + 10, blockAfterBreakOverridden.endMinuteOfDay)

            // 3. Clear break override -> restores 10m default, isCustomOverride=false, downstream shifts back, breakBank=20m
            focusVm.clearBreakOverride(slot0)
            assertFalse(focusVm.uiState.value.breakDurationOverrides.containsKey(slot0))
            assertEquals(20, focusVm.uiState.value.breakBankMinutes)
            val resetBlocks = focusVm.uiState.value.session.blocks
            val resetBreak = resetBlocks.first { it.breakSlotIndex == slot0 }
            val blockAfterReset = resetBlocks[resetBlocks.indexOf(resetBreak) + 1]
            assertFalse(resetBreak.isCustomOverride)
            assertEquals(10, resetBreak.plannedMinutes)
            assertEquals(blockAfterBreakBefore.startMinuteOfDay, blockAfterReset.startMinuteOfDay)

            // Re-apply a custom override on slot 1 so we can also verify logical-day rollover clears it
            focusVm.setBreakOverride(1, 15)
            assertEquals(15, focusVm.uiState.value.breakDurationOverrides[1])
            assertEquals(25, focusVm.uiState.value.breakBankMinutes)

            // 4. Start session & verify ActiveTimerMiniBarState across active, paused, and overtime states
            focusVm.startSessionOrNextBlock(evaluateLateStart = false)
            focusVm.advanceTimerBy(600L) // 10m elapsed of 30m -> 20:00 remaining, progress 1/3
            val activeBar = focusVm.uiState.value.activeTimerMiniBar
            assertNotNull(activeBar)
            assertEquals("COMP 2804 Problem Set", activeBar.blockTitle)
            assertEquals("20:00", activeBar.formattedTime)
            assertTrue(activeBar.progressFraction in 0.32f..0.34f)
            assertFalse(activeBar.isOvertime)
            assertFalse(activeBar.isPaused)

            focusVm.togglePauseResume()
            val pausedBar = focusVm.uiState.value.activeTimerMiniBar!!
            assertTrue(pausedBar.isPaused)
            assertFalse(pausedBar.isOvertime)

            focusVm.togglePauseResume()
            assertFalse(focusVm.uiState.value.activeTimerMiniBar!!.isPaused)

            // 5. Tap Done Early with 20m remaining -> banks 20m immediately into earlyFinishBankedMinutes & breakBankMinutes
            focusVm.completeActiveBlockEarly()
            assertEquals(20, focusVm.uiState.value.earlyFinishBankedMinutes)
            assertEquals(45, focusVm.uiState.value.breakBankMinutes) // 10m (slot 0) + 15m (slot 1) + 20m banked

            // Resolve early completion by banking buffer -> no double-counting
            focusVm.resolveEarlyCompletion(EarlyCompletionResolution.BANK_BUFFER)
            assertEquals(20, focusVm.uiState.value.earlyFinishBankedMinutes)
            assertEquals(45, focusVm.uiState.value.breakBankMinutes)

            // Start next upcoming block (10m break) and tick past it into overtime -> verify overtime mini-bar
            focusVm.startSessionOrNextBlock(evaluateLateStart = false)
            focusVm.advanceTimerBy(675L) // 10m + 1m 15s overtime
            val overtimeBar = focusVm.uiState.value.activeTimerMiniBar!!
            assertTrue(overtimeBar.isOvertime)
            assertEquals("+01:15", overtimeBar.formattedTime)
            assertEquals(1f, overtimeBar.progressFraction)

            // 6. Advance clock past 04:00 logical-day cutoff -> refreshLogicalDay clears overrides & early banked minutes
            nowUtc += 14L * 3600L * 1000L // 2026-12-21 05:00 EST
            focusVm.refreshLogicalDay()
            assertTrue(focusVm.uiState.value.breakDurationOverrides.isEmpty())
            assertEquals(0, focusVm.uiState.value.earlyFinishBankedMinutes)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun newTaskDefaultsToNoDateNoTimeReminderOffAndToggleOffClearsCleanly() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val taskRepo = TaskRepository(db, localStore)
            val nowUtc = 1797278400000L
            val vm = TasksViewModel(
                repository = taskRepo,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
            )

            // 1. Default openNewTaskComposer() has no date, no time, reminder OFF
            vm.openNewTaskComposer()
            val initial = vm.uiState.value.composerState
            assertNull(initial.dueDateLocal)
            assertNull(initial.dueTimeLocal)
            assertEquals(ReminderPreset.OFF, initial.reminderPreset)
            assertFalse(initial.isDueDateReminderExpanded)

            // 2. Expanding schedule/reminder button does NOT auto-fill phantom date or time
            vm.toggleDueDateReminderExpanded()
            val expanded = vm.uiState.value.composerState
            assertTrue(expanded.isDueDateReminderExpanded)
            assertNull(expanded.dueDateLocal)
            assertNull(expanded.dueTimeLocal)
            assertEquals(ReminderPreset.OFF, expanded.reminderPreset)

            // 3. User sets date, time, and reminder, then collapses toggle -> clears cleanly
            vm.updateComposerState {
                it.copy(
                    dueDateLocal = "2026-12-22",
                    dueTimeLocal = "17:30",
                    reminderPreset = ReminderPreset.MINUTES_15_BEFORE,
                )
            }
            assertEquals("2026-12-22", vm.uiState.value.composerState.dueDateLocal)
            assertEquals("17:30", vm.uiState.value.composerState.dueTimeLocal)
            assertEquals(ReminderPreset.MINUTES_15_BEFORE, vm.uiState.value.composerState.reminderPreset)

            vm.toggleDueDateReminderExpanded()
            val collapsed = vm.uiState.value.composerState
            assertFalse(collapsed.isDueDateReminderExpanded)
            assertNull(collapsed.dueDateLocal)
            assertNull(collapsed.dueTimeLocal)
            assertEquals(ReminderPreset.OFF, collapsed.reminderPreset)
            assertNull(vm.uiState.value.composerDraft.reminderCustomValue)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun syncedDefaultReminderAppliesOnNewDatedTaskAndFocusWindowSyncsToUserSettings() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefsStore = InMemoryPreferencesStore()
            val userSettingsRepo = UserSettingsRepository(db, localStore, prefsStore)
            val taskRepo = TaskRepository(db, localStore)
            val focusRepo = FocusRepository(db, localStore)
            val nowUtc = 1797278400000L

            userSettingsRepo.updatePreferences(nowUtc) {
                it.copy(defaultReminderPreset = ReminderPreset.MINUTES_30_BEFORE.wireValue)
            }

            val tasksVm = TasksViewModel(
                repository = taskRepo,
                userSettingsRepository = userSettingsRepo,
                preferencesStore = prefsStore,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
            )
            awaitCondition(description = "TasksViewModel observes defaultReminderPreset") {
                tasksVm.uiState.value.defaultReminderPreset == ReminderPreset.MINUTES_30_BEFORE
            }

            // New task stays unscheduled with reminder OFF until a due date is picked
            tasksVm.openNewTaskComposer()
            assertEquals(ReminderPreset.OFF, tasksVm.uiState.value.composerState.reminderPreset)

            tasksVm.updateComposerState { it.copy(dueDateLocal = "2026-12-25") }
            assertEquals(ReminderPreset.MINUTES_30_BEFORE, tasksVm.uiState.value.composerState.reminderPreset)

            // FocusViewModel.updateWorkWindow persists to user_settings + sync_outbox
            val focusVm = FocusViewModel(
                focusRepository = focusRepo,
                taskRepository = taskRepo,
                preferencesStore = prefsStore,
                userSettingsRepository = userSettingsRepo,
                scope = vmScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
            )
            focusVm.updateWorkWindow(startMinuteOfDay = 8 * 60 + 30, endMinuteOfDay = 16 * 60 + 45, defaultBreakMinutes = 15)
            awaitCondition(description = "work window synced to user_settings") {
                val syncedPrefs = userSettingsRepo.getSettings().preferences
                syncedPrefs.workWindowStartMinute == 8 * 60 + 30 &&
                    syncedPrefs.workWindowEndMinute == 16 * 60 + 45 &&
                    syncedPrefs.defaultBreakMinutes == 15
            }
            assertTrue(db.syncOutboxDao().countPending() > 0)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }
}
