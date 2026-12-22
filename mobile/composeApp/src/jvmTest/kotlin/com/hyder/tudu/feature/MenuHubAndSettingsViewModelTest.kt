package com.hyder.tudu.feature

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.hyder.tudu.app.AppBuildInfo
import com.hyder.tudu.app.InMemoryPreferencesStore
import com.hyder.tudu.app.NoOpServerControlBridge
import com.hyder.tudu.app.ServerControlBridge
import com.hyder.tudu.core.designsystem.MenuDensityStyle
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.data.TaskDraft
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.data.local.IncrementalVacuumDriver
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TaskEntity
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.feature.menu.MenuRoute
import com.hyder.tudu.feature.menu.MenuSyncStatus
import com.hyder.tudu.feature.menu.MenuViewModel
import com.hyder.tudu.feature.menu.computeProfileInitials
import com.hyder.tudu.feature.menu.formatBytesReadable
import com.hyder.tudu.shared.AvatarPickerBridge
import com.hyder.tudu.shared.HostAverages24h
import com.hyder.tudu.shared.HostCapabilities
import com.hyder.tudu.shared.HostHardwareSnapshot
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.ScheduleMode
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.ServerAppInfo
import com.hyder.tudu.shared.ServerControlActionResponse
import com.hyder.tudu.shared.ServerHealthReport
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MenuHubAndSettingsViewModelTest {

    private class FakeTokenAndEndpointStore(
        private var url: String? = "https://labserver.example.ts.net:10000",
        private var token: String? = "test-secret-token",
    ) : SecureTokenStore, MutableServerEndpointProvider {
        override fun getApiToken(): String? = token
        override fun setApiToken(token: String) { this.token = token }
        override fun clearApiToken() { this.token = null }
        override fun getBaseUrl(): String? = url
        override fun setBaseUrl(url: String) { this.url = url }
    }

    private class FakeSyncTrigger(
        var nextSuccessMessage: String = "Synced · pushed 1, pulled 0",
    ) : SyncTrigger {
        var immediateCount = 0
        var runCount = 0
        override fun requestImmediateSync() { immediateCount++ }
        override suspend fun runSyncNow(): Result<String> {
            runCount++
            return Result.success(nextSuccessMessage)
        }
    }

    private class FakeServerControlBridge : ServerControlBridge {
        var lastFanLevel: String? = null
        var lastServiceCall: Pair<String, String>? = null
        var lastRestartConfirm: String? = null

        val sampleReport = ServerHealthReport(
            app = ServerAppInfo(version = "0.5.0", uptimeSec = 3600, nodeVersion = "v22.14.0"),
            host = HostHardwareSnapshot(
                hostname = "labserver",
                platform = "linux",
                arch = "x64",
                uptimeSec = 86_400,
                cpuCores = 4,
                cpuLoad1m = 0.5,
                cpuLoad5m = 0.4,
                cpuLoad15m = 0.3,
                cpuUsagePercent = 12.5,
                memoryTotalBytes = 16_000_000_000L,
                memoryUsedBytes = 4_000_000_000L,
                memoryFreeBytes = 12_000_000_000L,
                memoryUsedPercent = 25.0,
                cpuTempC = 47.0,
                fanRpm = 2000,
            ),
            averages24h = HostAverages24h(sampleCount = 10, avgCpuUsagePercent = 15.0),
            capabilities = HostCapabilities(hostControlAvailable = true, fanControlSupported = true),
            currentFanMode = "auto",
        )

        override suspend fun fetchServerHealth(): Result<ServerHealthReport> = Result.success(sampleReport)
        override suspend fun setFanSpeed(level: String): Result<ServerControlActionResponse> {
            lastFanLevel = level
            return Result.success(ServerControlActionResponse(ok = true, level = level, fanMode = level))
        }
        override suspend fun controlService(unit: String, action: String): Result<ServerControlActionResponse> {
            lastServiceCall = unit to action
            return Result.success(ServerControlActionResponse(ok = true, unit = unit, action = action))
        }
        override suspend fun restartTudu(confirmation: String): Result<ServerControlActionResponse> {
            lastRestartConfirm = confirmation
            return Result.success(ServerControlActionResponse(ok = true, scheduled = true))
        }
        override suspend fun rebootServer(confirmation: String): Result<ServerControlActionResponse> =
            Result.success(ServerControlActionResponse(ok = true, scheduled = true))
        override suspend fun shutdownServer(confirmation: String): Result<ServerControlActionResponse> =
            Result.success(ServerControlActionResponse(ok = true, scheduled = true))
    }

    private class FakeWorkspaceSnapshotBridge : WorkspaceSnapshotBridge {
        var lastExportedFileName: String? = null
        var lastExportedContent: String? = null
        var nextImportContent: String? = null

        override suspend fun exportFile(
            suggestedFileName: String,
            mimeType: String,
            content: String,
        ): Result<String>? {
            lastExportedFileName = suggestedFileName
            lastExportedContent = content
            return Result.success("Exported $suggestedFileName")
        }

        override suspend fun pickSnapshotJson(): Result<String>? {
            val content = nextImportContent ?: return null
            return Result.success(content)
        }
    }

    private class FakeAvatarPickerBridge(
        private val dataUri: String = "data:image/webp;base64,UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAAAfQ//73v/+BiOh/AAA=",
    ) : AvatarPickerBridge {
        override suspend fun pickAvatarDataUri(): Result<String>? = Result.success(dataUri)
    }

    private class FakePermissionsBridge : PlatformPermissionsBridge {
        override fun getStatus(): OsPermissionsStatus = OsPermissionsStatus(
            notificationsGranted = true,
            exactAlarmsGranted = true,
            batteryOptimizationIgnored = false,
            promotedLiveUpdatesAllowed = true,
            notificationListenerEnabled = true,
        )
        override fun requestOrOpenNotifications() = Unit
        override fun openExactAlarmSettings() = Unit
        override fun openBatteryOptimizationSettings() = Unit
        override fun openNotificationAccessSettings() = Unit
    }

    private data class Harness(
        val db: TuduDatabase,
        val dir: File,
        val localStore: RoomSyncLocalStore,
        val taskRepo: TaskRepository,
        val settingsRepo: UserSettingsRepository,
        val prefsStore: InMemoryPreferencesStore,
        val tokenStore: FakeTokenAndEndpointStore,
        val syncTrigger: FakeSyncTrigger,
        val snapshotBridge: FakeWorkspaceSnapshotBridge,
        val avatarBridge: FakeAvatarPickerBridge,
        val scope: CoroutineScope,
        val vm: MenuViewModel,
    ) {
        fun close() {
            runBlocking {
                scope.coroutineContext[Job]?.cancelAndJoin()
            }
            db.close()
            dir.deleteRecursively()
        }
    }

    private fun createHarness(
        nowUtc: Long = 1_797_300_000_000L,
        dbSizeBytes: Long = 1_258_291L,
        healthClientFactory: () -> TuduSyncApiClient? = { null },
        serverControlBridge: ServerControlBridge = NoOpServerControlBridge,
    ): Harness {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-menu-hub-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_menu.db")
        val db = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        val localStore = RoomSyncLocalStore(db, defaultClientId = "test-client")
        val prefsStore = InMemoryPreferencesStore()
        val tokenStore = FakeTokenAndEndpointStore()
        val syncTrigger = FakeSyncTrigger()
        val snapshotBridge = FakeWorkspaceSnapshotBridge()
        val avatarBridge = FakeAvatarPickerBridge()
        val taskRepo = TaskRepository(db = db, localStore = localStore, syncTrigger = syncTrigger)
        val settingsRepo = UserSettingsRepository(
            db = db,
            localStore = localStore,
            preferencesStore = prefsStore,
            syncTrigger = syncTrigger,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = MenuViewModel(
            userSettingsRepository = settingsRepo,
            preferencesStore = prefsStore,
            tokenStore = tokenStore,
            endpointProvider = tokenStore,
            permissionsBridge = FakePermissionsBridge(),
            syncTrigger = syncTrigger,
            healthClientFactory = healthClientFactory,
            serverControlBridge = serverControlBridge,
            workspaceSnapshotBridge = snapshotBridge,
            avatarPickerBridge = avatarBridge,
            localDbSizeBytesProvider = { dbSizeBytes },
            appVersion = AppBuildInfo.DISPLAY_VERSION,
            scope = scope,
            clockUtcMs = { nowUtc },
            tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
        )
        return Harness(
            db = db,
            dir = dir,
            localStore = localStore,
            taskRepo = taskRepo,
            settingsRepo = settingsRepo,
            prefsStore = prefsStore,
            tokenStore = tokenStore,
            syncTrigger = syncTrigger,
            snapshotBridge = snapshotBridge,
            avatarBridge = avatarBridge,
            scope = scope,
            vm = vm,
        )
    }

    @Test
    fun menuNavigationRoutesAndBackHandlingWorkCleanly() = runBlocking {
        val h = createHarness()
        try {
            assertEquals(MenuRoute.ROOT, h.vm.uiState.value.currentRoute)
            assertFalse(h.vm.navigateBack())

            h.vm.openRoute(MenuRoute.PROFILE)
            assertEquals(MenuRoute.PROFILE, h.vm.uiState.value.currentRoute)
            assertTrue(h.vm.navigateBack())
            assertEquals(MenuRoute.ROOT, h.vm.uiState.value.currentRoute)

            h.vm.openRoute(MenuRoute.ACCOUNT)
            assertEquals(MenuRoute.ACCOUNT, h.vm.uiState.value.currentRoute)
            assertEquals("1.2 MB", h.vm.uiState.value.formattedDbSize)
            assertTrue(h.vm.navigateBack())

            h.vm.openRoute(MenuRoute.SELF_HOSTED_SETUP)
            assertEquals(MenuRoute.SELF_HOSTED_SETUP, h.vm.uiState.value.currentRoute)
            assertTrue(h.vm.navigateBack())

            h.vm.openRoute(MenuRoute.SERVER_CONTROLS)
            assertEquals(MenuRoute.SERVER_CONTROLS, h.vm.uiState.value.currentRoute)
            assertTrue(h.vm.navigateBack())

            h.vm.openRoute(MenuRoute.PREFERENCES)
            assertEquals(MenuRoute.PREFERENCES, h.vm.uiState.value.currentRoute)
            assertTrue(h.vm.navigateBack())

            h.vm.openRoute(MenuRoute.SETTINGS)
            assertEquals(MenuRoute.SETTINGS, h.vm.uiState.value.currentRoute)
            assertTrue(h.vm.navigateBack())
            assertEquals(MenuRoute.ROOT, h.vm.uiState.value.currentRoute)
        } finally {
            h.close()
        }
    }

    private suspend fun waitUntil(timeoutMs: Long = 2000L, predicate: suspend () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!predicate()) {
            if (System.currentTimeMillis() - start >= timeoutMs) break
            delay(15)
        }
    }

    @Test
    fun profileSaveAndAvatarPickerPersistAndQueueSyncOutbox() = runBlocking {
        val h = createHarness()
        try {
            h.vm.saveProfile(
                displayName = "Alex Chen",
                workspaceHandle = "alexchen",
                focusRole = "CS Undergrad · Fall Term",
            )
            waitUntil {
                h.settingsRepo.getSettings().profile.displayName == "Alex Chen" &&
                    h.vm.uiState.value.displayName == "Alex Chen"
            }

            assertEquals("Alex Chen", h.vm.uiState.value.displayName)
            assertEquals("@alexchen", h.vm.uiState.value.workspaceHandle)
            assertEquals("CS Undergrad · Fall Term", h.vm.uiState.value.focusRole)
            assertEquals("AC", computeProfileInitials(h.vm.uiState.value.displayName))

            h.vm.pickAvatar()
            waitUntil { h.settingsRepo.getSettings().avatarDataUri?.startsWith("data:image/webp;base64,") == true }

            val stored = h.settingsRepo.getSettings()
            assertEquals("Alex Chen", stored.profile.displayName)
            assertEquals("@alexchen", stored.profile.workspaceHandle)
            assertEquals("CS Undergrad · Fall Term", stored.profile.focusRole)
            assertTrue(stored.avatarDataUri?.startsWith("data:image/webp;base64,") == true)
            assertTrue(h.db.syncOutboxDao().countPending() >= 1)
            waitUntil { h.vm.uiState.value.pendingSyncCount >= 1 }
            assertEquals(MenuSyncStatus.WAITING_TO_SYNC, h.vm.uiState.value.syncStatus)
        } finally {
            h.close()
        }
    }

    @Test
    fun serverBackupTriggerCallsAdminEndpointAndRecordsTimestamp() = runBlocking {
        val now = 1_797_350_000_000L
        var backupEndpointCalled = false
        val mockEngine = MockEngine { request ->
            if (request.url.encodedPath == "/api/v1/admin/backup") {
                backupEndpointCalled = true
                respond(
                    content = """{"ok":true,"backup_path":"/var/backups/tudu-2026.db","retained":7,"pruned_count":1}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            } else {
                respond(
                    content = """{"error":"not_found"}""",
                    status = HttpStatusCode.NotFound,
                )
            }
        }
        val tokenStore = FakeTokenAndEndpointStore()
        val h = createHarness(
            nowUtc = now,
            healthClientFactory = {
                TuduSyncApiClient(
                    endpointProvider = tokenStore,
                    tokenStore = tokenStore,
                    engine = mockEngine,
                )
            },
        )
        try {
            h.vm.triggerServerBackup()
            waitUntil { !h.vm.uiState.value.backupInProgress && h.vm.uiState.value.lastBackupAtUtc == now }

            assertTrue(backupEndpointCalled)
            assertEquals(now, h.vm.uiState.value.lastBackupAtUtc)
            assertTrue(h.vm.uiState.value.backupStatusMessage?.contains("7 retained") == true)
        } finally {
            h.close()
        }
    }

    @Test
    fun jsonSnapshotExportAndImportRoundTripsWorkspaceOffline() = runBlocking {
        val h = createHarness()
        try {
            // Seed a task
            h.taskRepo.saveTask(
                draft = TaskDraft(title = "Finish ECE 452 Lab", priority = TaskPriority.HIGH),
                nowUtc = 1_797_300_000_000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            assertEquals(1, h.db.taskDao().countAll())

            // Export local JSON snapshot offline (healthClientFactory returns null)
            h.vm.exportWorkspaceSnapshotJson()
            waitUntil { h.snapshotBridge.lastExportedContent != null }
            val exported = h.snapshotBridge.lastExportedContent
            assertNotNull(exported)
            assertTrue(exported.contains("Finish ECE 452 Lab"))

            // Wipe local DB cache, then import the snapshot back
            h.localStore.clearLocalWorkspaceCache()
            assertEquals(0, h.db.taskDao().countAll())

            h.snapshotBridge.nextImportContent = exported
            h.vm.importWorkspaceSnapshotJson()
            waitUntil { h.db.taskDao().countAll() == 1 }

            assertEquals(1, h.db.taskDao().countAll())
            val restored = h.db.taskDao().listAllNonDeleted()
            assertEquals("Finish ECE 452 Lab", restored.first().title)
        } finally {
            h.close()
        }
    }

    @Test
    fun menuDensityStyleSettingsAndPreferencesPersistCleanly() = runBlocking {
        val h = createHarness()
        try {
            // App Settings (18)
            h.vm.setMenuStyle(MenuDensityStyle.COMPACT_LIST)
            delay(30)
            assertEquals(MenuDensityStyle.COMPACT_LIST, h.vm.uiState.value.menuStyle)

            h.vm.setMenuStyle(MenuDensityStyle.MINIMAL)
            delay(30)
            assertEquals(MenuDensityStyle.MINIMAL, h.vm.uiState.value.menuStyle)

            h.vm.setPolarity(ThemePolarity.LIGHT)
            h.vm.setHapticsAndChimes(false)
            h.vm.setDockBadgeCounts(false)
            waitUntil {
                val s = h.settingsRepo.getSettings().appSettings
                s.menuStyle == "MINIMAL" && s.themePolarityWire == "LIGHT" && !s.hapticsEnabled && !s.dockBadgeCounts
            }

            assertEquals(ThemePolarity.LIGHT, h.vm.uiState.value.polarity)
            assertFalse(h.vm.uiState.value.hapticsAndChimes)
            assertFalse(h.vm.uiState.value.dockBadgeCounts)

            val savedSettings = h.settingsRepo.getSettings()
            assertEquals("MINIMAL", savedSettings.appSettings.menuStyle)
            assertEquals("LIGHT", savedSettings.appSettings.themePolarityWire)
            assertFalse(savedSettings.appSettings.hapticsEnabled)
            assertFalse(savedSettings.appSettings.dockBadgeCounts)

            // Preferences (17)
            h.vm.setDefaultReminderPreset(ReminderPreset.MINUTES_30_BEFORE)
            h.vm.setAutoOrderByPriority(false)
            h.vm.setArchiveYesterdayAtMidnight(false)
            h.vm.setLogicalDayCutoffHour(2)
            h.vm.addBaseTag("Prayer")
            h.vm.setDefaultSegmentationMode(ScheduleMode.FOCUS)
            h.vm.setDefaultWorkBlockMinutes(45)
            h.vm.setDefaultBreakIntervalMinutes(15)
            h.vm.setLateStartThreshold(10)
            h.vm.setLateStartDefaultAction(LateStartDefaultAction.TRIM_BREAKS)
            waitUntil {
                h.settingsRepo.getSettings().preferences.lateStartDefaultAction == LateStartDefaultAction.TRIM_BREAKS.wireValue
            }

            val savedPrefs = h.settingsRepo.getSettings()
            assertEquals(ReminderPreset.MINUTES_30_BEFORE.wireValue, savedPrefs.preferences.defaultReminderPreset)
            assertFalse(savedPrefs.preferences.autoOrderByPriority)
            assertFalse(savedPrefs.preferences.archiveYesterdayAtMidnight)
            assertEquals(2, savedPrefs.preferences.logicalDayCutoffHour)
            assertTrue("Prayer" in savedPrefs.baseTags)
            assertEquals(ScheduleMode.FOCUS.name, savedPrefs.preferences.defaultScheduleMode)
            assertEquals(45, savedPrefs.preferences.defaultWorkBlockMinutes)
            assertEquals(15, savedPrefs.preferences.defaultBreakMinutes)
            assertEquals(10, savedPrefs.preferences.lateStartSilentThresholdMinutes)
            assertEquals(LateStartDefaultAction.TRIM_BREAKS.wireValue, savedPrefs.preferences.lateStartDefaultAction)

            h.vm.removeBaseTag("Prayer")
            waitUntil { "Prayer" !in h.settingsRepo.getSettings().baseTags }
            assertFalse("Prayer" in h.settingsRepo.getSettings().baseTags)
        } finally {
            h.close()
        }
    }

    @Test
    fun clearCompletedAndArchiveHonorsLocalOnlyVsSyncedTombstones() = runBlocking {
        val h = createHarness()
        try {
            val t1 = h.taskRepo.saveTask(
                draft = TaskDraft(title = "Open Task"),
                nowUtc = 1_797_300_000_000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            val t2 = h.taskRepo.saveTask(
                draft = TaskDraft(title = "Done Task Local"),
                nowUtc = 1_797_300_000_100L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            h.taskRepo.toggleCompleted(t2.id, 1_797_300_000_200L, Temporal.DEFAULT_TZ_IANA, 4)

            val outboxBeforeLocalClear = h.db.syncOutboxDao().countPending()
            h.vm.clearCompletedAndArchive(syncTombstonesToServer = false)
            waitUntil { h.db.taskDao().listAllNonDeleted().size == 1 }

            // Local clear removes done task without adding outbox delete mutations
            assertEquals(outboxBeforeLocalClear, h.db.syncOutboxDao().countPending())
            val remainingAfterLocal = h.db.taskDao().listAllNonDeleted()
            assertEquals(1, remainingAfterLocal.size)
            assertEquals(t1.title, remainingAfterLocal.first().title)

            // Now create & complete another task and clear with synced tombstones
            val t3 = h.taskRepo.saveTask(
                draft = TaskDraft(title = "Done Task Synced"),
                nowUtc = 1_797_300_000_300L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            h.taskRepo.toggleCompleted(t3.id, 1_797_300_000_400L, Temporal.DEFAULT_TZ_IANA, 4)
            val outboxBeforeSyncedClear = h.db.syncOutboxDao().countPending()

            h.vm.clearCompletedAndArchive(syncTombstonesToServer = true)
            waitUntil { h.db.taskDao().listAllNonDeleted().size == 1 && h.db.syncOutboxDao().countPending() > outboxBeforeSyncedClear }

            assertTrue(h.db.syncOutboxDao().countPending() > outboxBeforeSyncedClear)
            assertEquals(1, h.db.taskDao().listAllNonDeleted().size)
        } finally {
            h.close()
        }
    }

    @Test
    fun resetLocalWorkspaceClearsLocalCacheAndTokenWithoutServerDeletes() = runBlocking {
        val h = createHarness()
        try {
            h.vm.saveProfile("Alex Chen", "@alexchen", "Builder")
            h.taskRepo.saveTask(
                draft = TaskDraft(title = "Local Task"),
                nowUtc = 1_797_300_000_000L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                cutoffHour = 4,
            )
            waitUntil { h.settingsRepo.getSettings().profile.displayName == "Alex Chen" && h.db.taskDao().countAll() == 1 }
            assertTrue(h.vm.uiState.value.hasStoredToken)
            assertEquals(1, h.db.taskDao().countAll())

            h.vm.resetLocalWorkspaceAndProfile()
            waitUntil { h.tokenStore.getApiToken() == null && h.db.taskDao().countAll() == 0 && h.db.userSettingsDao().countAll() == 0 }

            assertNull(h.tokenStore.getApiToken())
            assertFalse(h.vm.uiState.value.hasStoredToken)
            assertEquals("", h.vm.uiState.value.displayName)
            assertEquals(0, h.db.taskDao().countAll())
            assertEquals(0, h.db.userSettingsDao().countAll())
            // Critical invariant: ZERO delete tombstones queued for labserver!
            assertEquals(0, h.db.syncOutboxDao().countAll())
        } finally {
            h.close()
        }
    }

    @Test
    fun formatBytesReadableHandlesZeroKbAndMbCleanly() {
        assertEquals("0 KB", formatBytesReadable(0L))
        assertEquals("1 KB", formatBytesReadable(512L))
        assertEquals("420 KB", formatBytesReadable(420L * 1024L))
        assertEquals("1.2 MB", formatBytesReadable(1_258_291L))
    }

    @Test
    fun appVersionUsesDynamicAppBuildInfoDisplayVersion() = runBlocking {
        val h = createHarness()
        try {
            assertEquals(AppBuildInfo.DISPLAY_VERSION, h.vm.uiState.value.appVersion)
            assertTrue(h.vm.uiState.value.appVersion.startsWith("v"))
        } finally {
            h.close()
        }
    }

    @Test
    fun syncNowSavesPendingEditsFormatsZeroDeltaUpToDateAndUnlocksServerControls() = runBlocking {
        val fakeServerBridge = FakeServerControlBridge()
        val h = createHarness(serverControlBridge = fakeServerBridge)
        try {
            assertFalse(h.vm.uiState.value.isServerConnected)

            // Enter unsaved edits before tapping Sync Now
            h.vm.onServerBaseUrlInput("https://my-host.ts.net:10000")
            h.vm.onApiTokenInput("fresh-token-123")
            h.syncTrigger.nextSuccessMessage = "Synced · pushed 0, pulled 0"

            h.vm.syncNow()
            waitUntil { !h.vm.uiState.value.syncInProgress && h.vm.uiState.value.syncStatusMessage != null }

            assertEquals("https://my-host.ts.net:10000", h.tokenStore.getBaseUrl())
            assertEquals("fresh-token-123", h.tokenStore.getApiToken())
            assertEquals("Up to date", h.vm.uiState.value.syncStatusMessage)
            assertTrue(h.vm.uiState.value.isServerConnected)

            // Server Controls actions via bridge
            h.vm.refreshServerHealth()
            waitUntil { h.vm.uiState.value.serverHealthReport != null }
            assertEquals("labserver", h.vm.uiState.value.serverHealthReport?.host?.hostname)

            h.vm.setServerFanSpeed("high")
            waitUntil { fakeServerBridge.lastFanLevel == "high" }
            assertEquals("high", h.vm.uiState.value.serverHealthReport?.currentFanMode)

            h.vm.controlServerService("tudu.service", "restart")
            waitUntil { fakeServerBridge.lastServiceCall == ("tudu.service" to "restart") }

            h.vm.restartTuduServer("RESTART")
            waitUntil { fakeServerBridge.lastRestartConfirm == "RESTART" }

            // Clearing token hides Server Controls again
            h.vm.clearStoredToken()
            assertFalse(h.vm.uiState.value.isServerConnected)
        } finally {
            h.close()
        }
    }

    @Test
    fun clearCacheDeletesOnlySyncedHistoryAndNeverEnqueuesOutboxDeletes() = runBlocking {
        val h = createHarness()
        try {
            // Insert 1 synced archived task (should be cleared) and 1 pending archived task (must be preserved)
            val syncedArchivedId = UuidV7.generateBytes(1_797_100_000_000L)
            val pendingArchivedId = UuidV7.generateBytes(1_797_100_000_100L)
            h.db.taskDao().upsert(
                TaskEntity(
                    id = syncedArchivedId,
                    title = "Synced Archived Task",
                    status = "archived",
                    createdAtUtc = 1_797_100_000_000L,
                    createdTzIana = Temporal.DEFAULT_TZ_IANA,
                    createdLogicalDate = "2026-12-10",
                    completedLogicalDate = "2026-12-10",
                    serverSeq = 5L,
                    syncState = "synced",
                ),
            )
            h.db.taskDao().upsert(
                TaskEntity(
                    id = pendingArchivedId,
                    title = "Pending Archived Task",
                    status = "archived",
                    createdAtUtc = 1_797_100_000_100L,
                    createdTzIana = Temporal.DEFAULT_TZ_IANA,
                    createdLogicalDate = "2026-12-11",
                    completedLogicalDate = "2026-12-11",
                    serverSeq = 0L,
                    syncState = "pending",
                ),
            )

            val outboxBefore = h.db.syncOutboxDao().countAll()
            h.vm.clearCache()
            waitUntil { !h.vm.uiState.value.clearCacheInProgress && h.db.taskDao().getById(syncedArchivedId) == null }

            assertNull(h.db.taskDao().getById(syncedArchivedId))
            assertNotNull(h.db.taskDao().getById(pendingArchivedId))
            // Critical offline-first invariant: ZERO deletes written to sync_outbox!
            assertEquals(outboxBefore, h.db.syncOutboxDao().countAll())
        } finally {
            h.close()
        }
    }

    @Test
    fun removingFinalIgnoreKeywordPersistsEmptyListCleanly() = runBlocking {
        val h = createHarness()
        try {
            h.vm.addIgnoreKeyword("e-Transfer")
            waitUntil {
                h.vm.uiState.value.ignoreKeywords == listOf("e-Transfer") &&
                    h.settingsRepo.getSettings().preferences.ignoreKeywords == listOf("e-Transfer")
            }

            h.vm.removeIgnoreKeyword("e-Transfer")
            waitUntil {
                h.vm.uiState.value.ignoreKeywords.isEmpty() &&
                    h.settingsRepo.getSettings().preferences.ignoreKeywords.isEmpty()
            }

            assertTrue(h.vm.uiState.value.ignoreKeywords.isEmpty())
            assertTrue(h.settingsRepo.getSettings().preferences.ignoreKeywords.isEmpty())
        } finally {
            h.close()
        }
    }
}
