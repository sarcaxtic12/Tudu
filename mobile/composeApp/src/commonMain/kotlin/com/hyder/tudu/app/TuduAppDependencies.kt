package com.hyder.tudu.app

import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.AppUpdateBridge
import com.hyder.tudu.shared.AvatarPickerBridge
import com.hyder.tudu.shared.CsvFilePickerBridge
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.NoOpAppUpdateBridge
import com.hyder.tudu.shared.NoOpAvatarPickerBridge
import com.hyder.tudu.shared.NoOpSpendAlertsBridge
import com.hyder.tudu.shared.NoOpWorkspaceSnapshotBridge
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SpendAlertsBridge
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.ArchivePager
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient

/**
 * Platform-injected dependencies for [TuduApp].
 * Implemented cleanly in androidMain (Room 3 + Keystore + ForegroundService + AlarmManager + NotificationListener)
 * and stubbed cleanly in iosMain.
 */
data class TuduAppDependencies(
    val taskRepository: TaskRepository,
    val focusRepository: FocusRepository,
    val spendRepository: SpendRepository,
    val userSettingsRepository: UserSettingsRepository? = null,
    val haptics: AppHaptics? = null,
    val liveTimerBridge: LiveTimerBridge? = null,
    val reminderBridge: TaskReminderBridge? = null,
    val tokenStore: SecureTokenStore? = null,
    val endpointProvider: MutableServerEndpointProvider? = null,
    val preferencesStore: AppPreferencesStore? = null,
    val permissionsBridge: PlatformPermissionsBridge? = null,
    val syncTrigger: SyncTrigger? = null,
    val taskArchivePagerFactory: ((String) -> ArchivePager?) = { null },
    val transactionArchivePagerFactory: (() -> ArchivePager?)? = null,
    val ingestSource: TransactionIngestSource? = null,
    val csvFilePicker: CsvFilePickerBridge? = null,
    val workspaceSnapshotBridge: WorkspaceSnapshotBridge = NoOpWorkspaceSnapshotBridge,
    val avatarPickerBridge: AvatarPickerBridge = NoOpAvatarPickerBridge,
    val spendAlertsBridge: SpendAlertsBridge = NoOpSpendAlertsBridge,
    val serverControlBridge: ServerControlBridge = NoOpServerControlBridge,
    val appUpdateBridge: AppUpdateBridge = NoOpAppUpdateBridge,
    val healthClientFactory: (() -> TuduSyncApiClient?) = { null },
    val localDbSizeBytesProvider: () -> Long = { 0L },
    val appVersion: String = AppBuildInfo.DISPLAY_VERSION,
    val clockUtcMs: () -> Long,
    val tzIanaProvider: () -> String = { Temporal.DEFAULT_TZ_IANA },
)

/**
 * Simple in-memory fallback preferences store for tests or stub platforms.
 */
class InMemoryPreferencesStore(
    initial: UserPreferencesSnapshot = UserPreferencesSnapshot(),
) : AppPreferencesStore {
    private var snapshot: UserPreferencesSnapshot = initial
    override fun load(): UserPreferencesSnapshot = snapshot
    override fun save(snapshot: UserPreferencesSnapshot) {
        this.snapshot = snapshot
    }
}
