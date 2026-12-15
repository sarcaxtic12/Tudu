package com.hyder.tudu.feature

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.hyder.tudu.app.InMemoryPreferencesStore
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.local.IncrementalVacuumDriver
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.feature.focus.FocusViewModel
import com.hyder.tudu.feature.settings.SettingsViewModel
import com.hyder.tudu.feature.tasks.TasksViewModel
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.BlockStatus
import com.hyder.tudu.shared.BreakOverride
import com.hyder.tudu.shared.EarlyCompletionResolution
import com.hyder.tudu.shared.ExtendScheduleMode
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.LateStartResolution
import com.hyder.tudu.shared.LiveTimerAction
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.LiveTimerSnapshot
import com.hyder.tudu.shared.LongPauseResolution
import com.hyder.tudu.shared.OverflowResolution
import com.hyder.tudu.shared.RecurrenceFrequency
import com.hyder.tudu.shared.RecurrenceRule
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SegmentKind
import com.hyder.tudu.shared.SegmenterPrompt
import com.hyder.tudu.shared.TaskLifecycleEngine
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.TaskReminderAction
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.TaskSubtask
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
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

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun taskMutationsPreserveImmutableFieldsAutoPinAndRollOverMidnightArchive() = runTest {
        val (db, dir) = openTempDatabase()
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
                scope = backgroundScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
                initialCutoffHour = 4,
            )
            advanceUntilIdle()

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
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.pinnedTasks.size)
            val created = vm.uiState.value.pinnedTasks.first()
            assertEquals("2026-12-14", created.initialDueLocalDate)
            assertEquals(0, created.rescheduleCount)
            assertTrue(reminders.scheduled.containsKey(created.id))
            assertTrue(db.syncOutboxDao().countPending() >= 1)

            // 2. Reschedule due date -> initial_due_local_date stays immutable, reschedule_count increments
            vm.rescheduleTask(created.id, "2026-12-15")
            advanceUntilIdle()
            val rescheduled = taskRepo.getById(created.id)!!
            assertEquals("2026-12-14", rescheduled.initialDueLocalDate)
            assertEquals("2026-12-15", rescheduled.dueLocalDate)
            assertEquals(1, rescheduled.rescheduleCount)

            // 3. Toggle subtask
            vm.toggleSubtask(created.id, "sub-1")
            advanceUntilIdle()
            assertTrue(taskRepo.getById(created.id)!!.subtasks.first { it.id == "sub-1" }.completed)

            // 4. Complete task today -> stays visible crossed-out in Today until 04:00 cutoff
            vm.toggleTaskCompleted(created.id)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.pinnedTasks.isEmpty())
            assertEquals(1, vm.uiState.value.todayTasks.count { it.id == created.id && it.isCompleted })
            assertEquals(0, vm.uiState.value.archivedTasksLocal.size)
            assertTrue(reminders.cancelled.contains(created.id))

            // 5. Advance clock to 2026-12-15 03:30 EST (still logical date 2026-12-14 before 04:00 cutoff)
            nowUtc += (12L * 3600L + 1800L) * 1000L
            vm.refreshLogicalDay()
            advanceUntilIdle()
            assertEquals("2026-12-14", vm.uiState.value.todayLogicalDate)
            assertEquals(0, vm.uiState.value.archivedTasksLocal.size)

            // 6. Advance clock past 04:00 cutoff (2026-12-15 04:15 EST) -> auto-archives!
            nowUtc += 45L * 60L * 1000L
            vm.refreshLogicalDay()
            advanceUntilIdle()
            assertEquals("2026-12-15", vm.uiState.value.todayLogicalDate)
            assertEquals(1, vm.uiState.value.archivedTasksLocal.size)
            assertEquals(TaskLifecycleEngine.STATUS_ARCHIVED, taskRepo.getById(created.id)!!.status)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun recurringTaskRollsOverOverdueWhenMissedAndSpawnsNextOnCompletion() = runTest {
        val (db, dir) = openTempDatabase()
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val reminders = FakeTaskReminderBridge()
            val taskRepo = TaskRepository(db, localStore, reminderBridge = reminders)

            // Logical date 2026-12-14
            var nowUtc = 1797278400000L
            val vm = TasksViewModel(
                repository = taskRepo,
                reminderBridge = reminders,
                scope = backgroundScope,
                clockUtcMs = { nowUtc },
                tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
            )
            advanceUntilIdle()

            // Create daily recurring task due 2026-12-13 (missed yesterday!)
            vm.updateComposerDraft {
                TaskDraft(
                    title = "Daily Mobility",
                    priority = TaskPriority.NORMAL,
                    dueLocalDate = "2026-12-13",
                    estimatedMinutes = 15,
                    recurrence = RecurrenceRule(RecurrenceFrequency.DAILY),
                )
            }
            vm.saveComposerDraft()
            advanceUntilIdle()

            // Missed recurring task stays open in Today marked Overdue and preserves recurrence rule
            val overdueItem = vm.uiState.value.todayTasks.first()
            assertTrue(TaskLifecycleEngine.isOverdue(overdueItem.status, overdueItem.dueLocalDate, "2026-12-14"))
            assertEquals(RecurrenceFrequency.DAILY, overdueItem.recurrence?.frequency)

            // Completing via OS reminder action marks it done AND spawns next day's instance (2026-12-15)
            reminders.actionFlow.tryEmit(TaskReminderAction.MarkDone(overdueItem.id))
            advanceUntilIdle()

            val nextRecurring = vm.uiState.value.upcomingTasks.firstOrNull { it.title == "Daily Mobility" }
            assertNotNull(nextRecurring)
            assertEquals("2026-12-15", nextRecurring.dueLocalDate)
            assertEquals(RecurrenceFrequency.DAILY, nextRecurring.recurrence?.frequency)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun focusViewModelLinksTab1FirstStartedOvertimeLiveUpdatesPersistenceAndUndo() = runTest {
        val (db, dir) = openTempDatabase()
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
                scope = backgroundScope,
                clockUtcMs = { nowUtc },
            )
            val focusVm = FocusViewModel(
                focusRepository = focusRepo,
                taskRepository = taskRepo,
                liveTimerBridge = timerBridge,
                preferencesStore = prefs,
                scope = backgroundScope,
                clockUtcMs = { nowUtc },
                enableRealtimeTicker = false,
            )
            advanceUntilIdle()

            // Create two tasks in Tab 1
            val taskA = taskRepo.saveTask(
                TaskDraft(title = "Write Essay", priority = TaskPriority.HIGH, estimatedMinutes = 30, dueLocalDate = "2026-12-14"),
                nowUtc = nowUtc,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val taskB = taskRepo.saveTask(
                TaskDraft(title = "Review Notes", priority = TaskPriority.NORMAL, estimatedMinutes = 30, dueLocalDate = "2026-12-14"),
                nowUtc = nowUtc + 1000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            advanceUntilIdle()

            // Queue taskB then one-tap Start Focus on taskA
            focusVm.queueTask(taskB)
            focusVm.startFocusOnTask(taskA)
            advanceUntilIdle()

            // Verify first_started_at_utc recorded on taskA
            assertNotNull(taskRepo.getById(taskA.id)!!.firstStartedAtUtc)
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
            timerBridge.actionFlow.tryEmit(LiveTimerAction.EXTEND_5M)
            advanceUntilIdle()
            assertEquals(BlockStatus.ACTIVE, focusVm.uiState.value.activeBlock!!.status)
            assertFalse(focusVm.uiState.value.showBlockEndSheet)
            assertNotNull(focusVm.uiState.value.undoDecision)

            // Undo reverts extension back to overtime sheet
            focusVm.undoLastDecision()
            assertEquals(BlockStatus.OVERTIME, focusVm.uiState.value.activeBlock!!.status)
            assertTrue(focusVm.uiState.value.showBlockEndSheet)

            // Complete & advance to break -> persists FocusSegment + FocusPause + offers marking taskA done in Tab 1
            focusVm.applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
            advanceUntilIdle()

            assertEquals(1, db.focusDao().countSegments())
            assertEquals(1, db.focusDao().countPauses())
            assertEquals(1865L, taskRepo.getById(taskA.id)!!.actualFocusSec)
            assertTrue(taskRepo.getById(taskA.id)!!.hasFocusSessions)
            assertEquals(taskA.id, focusVm.uiState.value.linkedTaskCompletionOffer?.taskId)

            // Confirming completion marks taskA completed in Tab 1!
            focusVm.confirmCompleteLinkedTask { id -> tasksVm.completeTaskFromExternal(id) }
            advanceUntilIdle()
            assertEquals(TaskLifecycleEngine.STATUS_COMPLETED, taskRepo.getById(taskA.id)!!.status)
            assertTrue(focusVm.uiState.value.dailySummary.hasData)
            assertEquals(1865L, focusVm.uiState.value.dailySummary.totalActiveFocusSec)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun focusDynamicScheduleIntelligenceHandlesOverflowLateStartEarlyReclaimAndSettingsSync() = runTest {
        val (db, dir) = openTempDatabase()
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
                scope = backgroundScope,
                clockUtcMs = { nowUtc },
                enableRealtimeTicker = false,
            )
            val settingsVm = SettingsViewModel(
                preferencesStore = prefs,
                tokenStore = creds,
                endpointProvider = creds,
                permissionsBridge = null,
                syncTrigger = null,
                healthClientFactory = { null },
                scope = backgroundScope,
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
            advanceUntilIdle()
            assertTrue(focusVm.uiState.value.session.activePrompt is SegmenterPrompt.EarlyCompletion)
            focusVm.resolveEarlyCompletion(EarlyCompletionResolution.BANK_BUFFER)
            assertTrue(focusVm.uiState.value.session.bankedBufferSec > 0L)

            // Verify Settings persistence & credentials save
            settingsVm.setLogicalDayCutoffHour(3)
            settingsVm.setLateStartThreshold(10)
            settingsVm.setLateStartDefaultAction(LateStartDefaultAction.TRIM_BREAKS)
            settingsVm.onServerBaseUrlInput("https://tudu.example.ts.net:10000")
            settingsVm.onApiTokenInput("secret-token-value")
            settingsVm.saveServerCredentials()
            assertEquals(3, prefs.load().logicalDayCutoffHour)
            assertEquals(10, focusVm.uiState.value.session.config.lateStartSilentThresholdMinutes)
            assertEquals("https://tudu.example.ts.net:10000", creds.getBaseUrl())
            assertTrue(settingsVm.uiState.value.hasStoredToken)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
