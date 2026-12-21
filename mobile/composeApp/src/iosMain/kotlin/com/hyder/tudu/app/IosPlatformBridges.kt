package com.hyder.tudu.app

import androidx.compose.ui.window.ComposeUIViewController
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.data.local.IosDatabaseFactory
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.AvatarPickerBridge
import com.hyder.tudu.shared.CsvFilePickerBridge
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SpendAlertsBridge
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.TaskReminderBridge
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.haptics.IosTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIViewController

/**
 * Compilable iOS foundation stubs so future iOS builds require zero refactoring in commonMain.
 * Database and [TuduAppController] are hoisted outside ComposeUIViewController so root
 * recompositions never leak SQLite connections or reset ViewModel state.
 */
fun MainViewController(): UIViewController {
    val db = IosDatabaseFactory.create()
    val localStore = RoomSyncLocalStore(db, defaultClientId = "ios-stub")
    val tokenStore = IosSecureTokenStoreStub()
    val reminderBridge = IosTaskReminderBridgeStub()
    val syncTrigger = IosSyncTriggerStub()
    val haptics = IosPlatformHapticsStub()
    val clockUtcMs = { (NSDate().timeIntervalSince1970 * 1000.0).toLong() }
    val preferencesStore = InMemoryPreferencesStore()
    val dependencies = TuduAppDependencies(
        taskRepository = TaskRepository(db, localStore, reminderBridge, syncTrigger),
        focusRepository = FocusRepository(db, localStore, syncTrigger),
        spendRepository = SpendRepository(
            db = db,
            localStore = localStore,
            syncTrigger = syncTrigger,
            clockUtcMs = clockUtcMs,
        ),
        userSettingsRepository = UserSettingsRepository(
            db = db,
            localStore = localStore,
            preferencesStore = preferencesStore,
            syncTrigger = syncTrigger,
        ),
        haptics = haptics,
        liveTimerBridge = IosLiveTimerBridgeStub(),
        reminderBridge = reminderBridge,
        tokenStore = tokenStore,
        endpointProvider = tokenStore,
        preferencesStore = preferencesStore,
        permissionsBridge = IosPlatformPermissionsBridgeStub(),
        syncTrigger = syncTrigger,
        ingestSource = IosTransactionIngestSourceStub(),
        csvFilePicker = IosCsvFilePickerBridgeStub(),
        workspaceSnapshotBridge = IosWorkspaceSnapshotBridgeStub(),
        avatarPickerBridge = IosAvatarPickerBridgeStub(),
        spendAlertsBridge = IosSpendAlertsBridgeStub(),
        clockUtcMs = clockUtcMs,
    )
    val controller = TuduAppController(dependencies = dependencies)
    return ComposeUIViewController {
        TuduApp(
            controller = controller,
            haptics = haptics,
            tactileHaptics = haptics.tactileEngine,
        )
    }
}

class IosPlatformHapticsStub(
    val tactileEngine: TactileHapticsEngine = IosTactileHapticsEngine(),
) : AppHaptics {
    override fun perform(cue: HapticCue) {
        val token = when (cue) {
            HapticCue.CONFIRM -> HapticToken.CONFIRM_CALM
            HapticCue.REJECT -> HapticToken.REJECT_ERROR
            HapticCue.SEGMENT_TICK -> HapticToken.DETENT_TICK
            HapticCue.GESTURE_THRESHOLD -> HapticToken.THRESHOLD_ARM
            HapticCue.TOGGLE_ON,
            HapticCue.TOGGLE_OFF,
            -> HapticToken.PRESS_GLASS
            HapticCue.LONG_PRESS -> HapticToken.THRESHOLD_ARM
        }
        tactileEngine.perform(token)
    }
}

class IosLiveTimerBridgeStub : LiveTimerBridge {
    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) = Unit
    override fun stop() = Unit
}

class IosTaskReminderBridgeStub : TaskReminderBridge {
    override fun scheduleReminder(taskId: String, title: String, triggerAtUtcMs: Long, isHighPriority: Boolean) = Unit
    override fun cancelReminder(taskId: String) = Unit
}

class IosPlatformPermissionsBridgeStub : PlatformPermissionsBridge {
    override fun getStatus(): OsPermissionsStatus = OsPermissionsStatus()
    override fun requestOrOpenNotifications() = Unit
    override fun openExactAlarmSettings() = Unit
    override fun openBatteryOptimizationSettings() = Unit
    override fun openNotificationAccessSettings() = Unit
    override fun openAppInfoSettings() = Unit
}

class IosSyncTriggerStub : SyncTrigger {
    override fun requestImmediateSync() = Unit
    override suspend fun runSyncNow(): Result<String> = Result.success("iOS sync stub")
}

class IosTransactionIngestSourceStub : TransactionIngestSource {
    override fun isCaptureEnabled(): Boolean = false
    override fun getRedactedCount(): Int = 0
    override fun resetRedactedCount() = Unit
    override fun triggerFlush() = Unit
    override fun requestListenerRebind() = Unit
}

class IosCsvFilePickerBridgeStub : CsvFilePickerBridge {
    override suspend fun pickCsvText(): Result<String>? = null
}

class IosWorkspaceSnapshotBridgeStub : WorkspaceSnapshotBridge {
    override suspend fun saveSnapshotJson(suggestedFileName: String, snapshotJson: String): Result<String>? = null
    override suspend fun pickSnapshotJson(): Result<String>? = null
    override suspend fun exportFile(suggestedFileName: String, mimeType: String, content: String): Result<String>? = null
}

class IosAvatarPickerBridgeStub : AvatarPickerBridge {
    override suspend fun pickAvatarDataUri(): Result<String>? = null
}

class IosSpendAlertsBridgeStub : SpendAlertsBridge {
    override fun notifyAllowanceThresholdIfNeeded(
        logicalDate: String,
        thresholdPct: Int,
        percentUsed: Int,
        spentFormatted: String,
        allowanceFormatted: String,
    ): Boolean = false

    override fun scheduleWeeklySpendDigest(enabled: Boolean) = Unit
}

class IosSecureTokenStoreStub : SecureTokenStore, MutableServerEndpointProvider {
    private var token: String? = null
    private var baseUrl: String? = null
    override fun getApiToken(): String? = token
    override fun setApiToken(token: String) { this.token = token }
    override fun clearApiToken() { this.token = null }
    override fun getBaseUrl(): String? = baseUrl
    override fun setBaseUrl(url: String) { this.baseUrl = url }
}
