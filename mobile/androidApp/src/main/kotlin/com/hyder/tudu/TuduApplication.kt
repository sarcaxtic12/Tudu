package com.hyder.tudu

import android.app.Application
import android.os.Build
import android.provider.Settings
import com.hyder.tudu.app.AndroidAppUpdateBridge
import com.hyder.tudu.app.AndroidAvatarPickerBridge
import com.hyder.tudu.app.AndroidCsvFilePickerBridge
import com.hyder.tudu.app.AndroidKeystoreTokenStore
import com.hyder.tudu.app.AndroidLiveTimerBridge
import com.hyder.tudu.app.AndroidPermissionsBridge
import com.hyder.tudu.app.AndroidPreferencesStore
import com.hyder.tudu.app.AndroidServerControlBridge
import com.hyder.tudu.app.AndroidSpendAlertsBridge
import com.hyder.tudu.app.AndroidSyncTrigger
import com.hyder.tudu.app.AndroidTransactionIngestSource
import com.hyder.tudu.app.AndroidWorkspaceSnapshotBridge
import com.hyder.tudu.app.TuduAppController
import com.hyder.tudu.app.TuduAppDependencies
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.data.local.AndroidDatabaseFactory
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.service.AndroidTaskReminderBridge
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.sync.ArchiveDomain
import com.hyder.tudu.shared.sync.ArchivePager
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import com.hyder.tudu.sync.TuduWorkScheduler
import java.util.TimeZone

class TuduApplication : Application() {

    lateinit var database: TuduDatabase
        private set

    lateinit var csvFilePickerBridge: AndroidCsvFilePickerBridge
        private set

    lateinit var workspaceSnapshotBridge: AndroidWorkspaceSnapshotBridge
        private set

    lateinit var avatarPickerBridge: AndroidAvatarPickerBridge
        private set

    lateinit var spendAlertsBridge: AndroidSpendAlertsBridge
        private set

    lateinit var appDependencies: TuduAppDependencies
        private set

    lateinit var appController: TuduAppController
        private set

    override fun onCreate() {
        super.onCreate()
        TuduWorkScheduler.scheduleBackgroundWork(this)

        database = AndroidDatabaseFactory.getInstance(this)
        val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
        val localStore = RoomSyncLocalStore(database, defaultClientId = clientId)
        val tokenStore = AndroidKeystoreTokenStore(this)
        val preferencesStore = AndroidPreferencesStore(this)
        val liveTimerBridge = AndroidLiveTimerBridge(this)
        val reminderBridge = AndroidTaskReminderBridge(this)
        val permissionsBridge = AndroidPermissionsBridge(this)
        val syncTrigger = AndroidSyncTrigger(this, localStore, tokenStore, preferencesStore)
        val ingestSource = AndroidTransactionIngestSource(this, preferencesStore)
        csvFilePickerBridge = AndroidCsvFilePickerBridge()
        workspaceSnapshotBridge = AndroidWorkspaceSnapshotBridge(this)
        avatarPickerBridge = AndroidAvatarPickerBridge(this)
        spendAlertsBridge = AndroidSpendAlertsBridge(this)

        val sharedSpendApiClient by lazy {
            TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
        }

        val taskRepository = TaskRepository(
            db = database,
            localStore = localStore,
            reminderBridge = reminderBridge,
            syncTrigger = syncTrigger,
        )
        val focusRepository = FocusRepository(
            db = database,
            localStore = localStore,
            syncTrigger = syncTrigger,
        )
        val spendRepository = SpendRepository(
            db = database,
            localStore = localStore,
            apiClientProvider = {
                if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
                    null
                } else {
                    sharedSpendApiClient
                }
            },
            syncTrigger = syncTrigger,
            clockUtcMs = { System.currentTimeMillis() },
        )

        val userSettingsRepository = UserSettingsRepository(
            db = database,
            localStore = localStore,
            preferencesStore = preferencesStore,
            syncTrigger = syncTrigger,
        )

        appDependencies = TuduAppDependencies(
            taskRepository = taskRepository,
            focusRepository = focusRepository,
            spendRepository = spendRepository,
            userSettingsRepository = userSettingsRepository,
            liveTimerBridge = liveTimerBridge,
            reminderBridge = reminderBridge,
            tokenStore = tokenStore,
            endpointProvider = tokenStore,
            preferencesStore = preferencesStore,
            permissionsBridge = permissionsBridge,
            syncTrigger = syncTrigger,
            taskArchivePagerFactory = { floorDate ->
                if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
                    null
                } else {
                    ArchivePager(
                        api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore),
                        domain = ArchiveDomain.TASKS,
                        initialCursorDate = floorDate,
                    )
                }
            },
            transactionArchivePagerFactory = {
                if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
                    null
                } else {
                    val today = Temporal.computeLogicalDate(
                        epochMs = System.currentTimeMillis(),
                        tzIana = TimeZone.getDefault().id,
                        cutoffHour = preferencesStore.load().logicalDayCutoffHour,
                    )
                    val floorDate = Temporal.addDays(today, -90)
                    ArchivePager(
                        api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore),
                        domain = ArchiveDomain.TRANSACTIONS,
                        initialCursorDate = floorDate,
                    )
                }
            },
            ingestSource = ingestSource,
            csvFilePicker = csvFilePickerBridge,
            workspaceSnapshotBridge = workspaceSnapshotBridge,
            avatarPickerBridge = avatarPickerBridge,
            spendAlertsBridge = spendAlertsBridge,
            appUpdateBridge = AndroidAppUpdateBridge(this),
            serverControlBridge = AndroidServerControlBridge {
                if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
                    null
                } else {
                    TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
                }
            },
            healthClientFactory = {
                if (tokenStore.getBaseUrl().isNullOrBlank()) {
                    null
                } else {
                    TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
                }
            },
            localDbSizeBytesProvider = { AndroidDatabaseFactory.getDatabaseSizeBytes(this) },
            clockUtcMs = { System.currentTimeMillis() },
            tzIanaProvider = { TimeZone.getDefault().id },
        )

        val systemReducedMotion = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)

        // Retained across Activity configuration changes so active Focus sessions never reset
        appController = TuduAppController(
            dependencies = appDependencies,
            systemReducedMotion = systemReducedMotion,
        )
    }
}
