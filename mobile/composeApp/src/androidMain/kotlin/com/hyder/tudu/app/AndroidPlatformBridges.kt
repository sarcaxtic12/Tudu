package com.hyder.tudu.app

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import android.view.View
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.service.FocusTimerActionBus
import com.hyder.tudu.service.FocusTimerForegroundService
import com.hyder.tudu.service.TuduNotificationListenerService
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.AvatarPickerBridge
import com.hyder.tudu.shared.CsvFilePickerBridge
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.LiveTimerAction
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.LiveTimerSnapshot
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.ServerControlActionResponse
import com.hyder.tudu.shared.ServerHealthReport
import com.hyder.tudu.shared.SpendAlertsBridge
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.SyncOrchestrator
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import com.hyder.tudu.sync.TuduWorkScheduler
import com.hyder.tudu.tactile.haptics.AndroidTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.HapticToken
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Android tactile haptics adapter delegating every legacy [HapticCue] to [AndroidTactileHapticsEngine].
 */
class AndroidPlatformHaptics(
    val tactileEngine: TactileHapticsEngine,
) : AppHaptics {
    constructor(
        context: Context,
        hostViewProvider: () -> View?,
        enabledProvider: () -> Boolean = { true },
    ) : this(
        tactileEngine = AndroidTactileHapticsEngine(
            context = context,
            viewProvider = hostViewProvider,
            enabledProvider = enabledProvider,
        ),
    )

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

class AndroidLiveTimerBridge(
    context: Context,
) : LiveTimerBridge {
    private val appContext = context.applicationContext

    override val actions: Flow<LiveTimerAction> = FocusTimerActionBus.actions

    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) {
        startOrUpdate(
            LiveTimerSnapshot(
                blockTitle = blockTitle,
                totalSeconds = remainingSeconds.coerceAtLeast(1L),
                elapsedSeconds = if (isOvertime) remainingSeconds else 0L,
                remainingSeconds = if (isOvertime) 0L else remainingSeconds,
                isOvertime = isOvertime,
                overtimeSeconds = if (isOvertime) remainingSeconds else 0L,
            ),
        )
    }

    override fun startOrUpdate(snapshot: LiveTimerSnapshot) {
        FocusTimerForegroundService.startOrUpdate(appContext, snapshot)
    }

    override fun stop() {
        FocusTimerForegroundService.stop(appContext)
    }
}

class AndroidTransactionIngestSource(
    private val context: Context,
    private val preferencesStore: AndroidPreferencesStore,
) : TransactionIngestSource {
    private val appContext = context.applicationContext

    override fun isCaptureEnabled(): Boolean {
        val enabledListeners = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        return enabledListeners.contains(appContext.packageName)
    }

    override fun getRedactedCount(): Int = preferencesStore.load().redactedNotificationCount

    override fun resetRedactedCount() {
        preferencesStore.resetRedactedNotificationCount()
    }

    override fun triggerFlush() {
        TuduWorkScheduler.enqueueNotificationFlush(appContext)
    }

    override fun requestListenerRebind() {
        TuduNotificationListenerService.requestRebind(appContext)
    }
}

class AndroidPreferencesStore(
    context: Context,
) : AppPreferencesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): UserPreferencesSnapshot {
        val reducedMotionOverride = if (prefs.contains(KEY_REDUCED_MOTION)) {
            prefs.getBoolean(KEY_REDUCED_MOTION, false)
        } else {
            null
        }
        val orderRaw = prefs.getString(KEY_TASK_ORDER, null).orEmpty()
        val orderIds = if (orderRaw.isBlank()) emptyList() else orderRaw.split(",").filter { it.isNotBlank() }

        val ignoreKeywordsRaw = prefs.getString(KEY_IGNORE_KEYWORDS, null)
        val ignoreKeywords = if (ignoreKeywordsRaw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                json.decodeFromString(stringListSerializer, ignoreKeywordsRaw)
            }.getOrElse {
                ignoreKeywordsRaw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            }
        }

        val lockedBudgetMonths = prefs.getStringSet(KEY_LOCKED_BUDGET_MONTHS, emptySet())
            ?.toSet()
            ?: emptySet()
        val settledMonths = prefs.getStringSet(KEY_SETTLED_MONTHS, emptySet())
            ?.toSet()
            ?: emptySet()

        return UserPreferencesSnapshot(
            themePolarityWire = prefs.getString(KEY_POLARITY, "DARK") ?: "DARK",
            highContrast = prefs.getBoolean(KEY_HIGH_CONTRAST, false),
            reducedMotionOverride = reducedMotionOverride,
            reducedTransparency = prefs.getBoolean(KEY_REDUCED_TRANSPARENCY, false),
            logicalDayCutoffHour = prefs.getInt(KEY_CUTOFF_HOUR, Temporal.DEFAULT_CUTOFF_HOUR),
            lateStartSilentThresholdMinutes = prefs.getInt(KEY_LATE_START_THRESHOLD, 5),
            lateStartDefaultAction = LateStartDefaultAction.fromWire(prefs.getString(KEY_LATE_START_ACTION, null)),
            defaultBreakMinutes = prefs.getInt(KEY_DEFAULT_BREAK, 10),
            workWindowStartMinute = prefs.getInt(KEY_WINDOW_START, 9 * 60),
            workWindowEndMinute = prefs.getInt(KEY_WINDOW_END, 17 * 60 + 30),
            taskOrderIds = orderIds,
            defaultActiveDaysMask = prefs.getInt(KEY_DEFAULT_ACTIVE_DAYS_MASK, Temporal.ACTIVE_DAYS_MON_FRI),
            defaultBudgetModeWire = prefs.getString(KEY_DEFAULT_BUDGET_MODE, "MONTHLY") ?: "MONTHLY",
            largePurchaseThresholdMinor = prefs.getLong(KEY_LARGE_PURCHASE_THRESHOLD_MINOR, 15_000L),
            ignoreKeywords = ignoreKeywords,
            paymentInstrumentsJson = prefs.getString(KEY_PAYMENT_INSTRUMENTS_JSON, "[]") ?: "[]",
            lockedBudgetMonths = lockedBudgetMonths,
            bankedSavingsYtdMinor = prefs.getLong(KEY_BANKED_SAVINGS_YTD_MINOR, 0L),
            settledMonths = settledMonths,
            redactedNotificationCount = prefs.getInt(KEY_REDACTED_NOTIFICATION_COUNT, 0),
            glassClarity = prefs.getString(KEY_GLASS_CLARITY, "REGULAR") ?: "REGULAR",
            serverRefreshIntervalSeconds = prefs.getInt(KEY_SERVER_REFRESH_INTERVAL_SECONDS, 1).coerceIn(1, 300),
        )
    }

    override fun save(snapshot: UserPreferencesSnapshot) {
        synchronized(prefsLock) {
            prefs.edit().apply {
                putString(KEY_POLARITY, snapshot.themePolarityWire)
                putBoolean(KEY_HIGH_CONTRAST, snapshot.highContrast)
                val reducedMotionOverride = snapshot.reducedMotionOverride
                if (reducedMotionOverride != null) {
                    putBoolean(KEY_REDUCED_MOTION, reducedMotionOverride)
                } else {
                    remove(KEY_REDUCED_MOTION)
                }
                putBoolean(KEY_REDUCED_TRANSPARENCY, snapshot.reducedTransparency)
                putInt(KEY_CUTOFF_HOUR, snapshot.logicalDayCutoffHour)
                putInt(KEY_LATE_START_THRESHOLD, snapshot.lateStartSilentThresholdMinutes)
                putString(KEY_LATE_START_ACTION, snapshot.lateStartDefaultAction.wireValue)
                putInt(KEY_DEFAULT_BREAK, snapshot.defaultBreakMinutes)
                putInt(KEY_WINDOW_START, snapshot.workWindowStartMinute)
                putInt(KEY_WINDOW_END, snapshot.workWindowEndMinute)
                putString(KEY_TASK_ORDER, snapshot.taskOrderIds.joinToString(","))
                putInt(KEY_DEFAULT_ACTIVE_DAYS_MASK, snapshot.defaultActiveDaysMask)
                putString(KEY_DEFAULT_BUDGET_MODE, snapshot.defaultBudgetModeWire)
                putLong(KEY_LARGE_PURCHASE_THRESHOLD_MINOR, snapshot.largePurchaseThresholdMinor)
                putString(
                    KEY_IGNORE_KEYWORDS,
                    json.encodeToString(stringListSerializer, snapshot.ignoreKeywords),
                )
                putString(KEY_PAYMENT_INSTRUMENTS_JSON, snapshot.paymentInstrumentsJson)
                putStringSet(KEY_LOCKED_BUDGET_MONTHS, snapshot.lockedBudgetMonths.toSet())
                putLong(KEY_BANKED_SAVINGS_YTD_MINOR, snapshot.bankedSavingsYtdMinor)
                putStringSet(KEY_SETTLED_MONTHS, snapshot.settledMonths.toSet())
                putInt(KEY_REDACTED_NOTIFICATION_COUNT, snapshot.redactedNotificationCount)
                putString(KEY_GLASS_CLARITY, snapshot.glassClarity)
                putInt(KEY_SERVER_REFRESH_INTERVAL_SECONDS, snapshot.serverRefreshIntervalSeconds.coerceIn(1, 300))
                apply()
            }
        }
    }

    fun incrementRedactedNotificationCount(): Int = synchronized(prefsLock) {
        val next = prefs.getInt(KEY_REDACTED_NOTIFICATION_COUNT, 0) + 1
        prefs.edit().putInt(KEY_REDACTED_NOTIFICATION_COUNT, next).apply()
        next
    }

    fun resetRedactedNotificationCount() {
        synchronized(prefsLock) {
            prefs.edit().putInt(KEY_REDACTED_NOTIFICATION_COUNT, 0).apply()
        }
    }

    private companion object {
        val prefsLock = Any()
        val json = Json { ignoreUnknownKeys = true }
        val stringListSerializer = ListSerializer(String.serializer())

        const val PREFS_NAME = "tudu_app_prefs"
        const val KEY_POLARITY = "theme_polarity"
        const val KEY_HIGH_CONTRAST = "high_contrast"
        const val KEY_REDUCED_MOTION = "reduced_motion"
        const val KEY_REDUCED_TRANSPARENCY = "reduced_transparency"
        const val KEY_CUTOFF_HOUR = "logical_day_cutoff_hour"
        const val KEY_LATE_START_THRESHOLD = "late_start_threshold_min"
        const val KEY_LATE_START_ACTION = "late_start_default_action"
        const val KEY_DEFAULT_BREAK = "default_break_min"
        const val KEY_WINDOW_START = "work_window_start_min"
        const val KEY_WINDOW_END = "work_window_end_min"
        const val KEY_TASK_ORDER = "task_order_ids"
        const val KEY_DEFAULT_ACTIVE_DAYS_MASK = "default_active_days_mask"
        const val KEY_DEFAULT_BUDGET_MODE = "default_budget_mode_wire"
        const val KEY_LARGE_PURCHASE_THRESHOLD_MINOR = "large_purchase_threshold_minor"
        const val KEY_IGNORE_KEYWORDS = "ignore_keywords_json"
        const val KEY_PAYMENT_INSTRUMENTS_JSON = "payment_instruments_json"
        const val KEY_LOCKED_BUDGET_MONTHS = "locked_budget_months"
        const val KEY_BANKED_SAVINGS_YTD_MINOR = "banked_savings_ytd_minor"
        const val KEY_SETTLED_MONTHS = "settled_months"
        const val KEY_REDACTED_NOTIFICATION_COUNT = "redacted_notification_count"
        const val KEY_GLASS_CLARITY = "glass_clarity"
        const val KEY_SERVER_REFRESH_INTERVAL_SECONDS = "server_refresh_interval_seconds"
    }
}

/**
 * Activity-backed CSV picker bridge wired from MainActivity via ActivityResultContracts.OpenDocument.
 * Holds a detachable callback (and optional weak owner reference) so Process/Application-scoped
 * dependencies never leak destroyed Activities across configuration changes.
 */
class AndroidCsvFilePickerBridge : CsvFilePickerBridge {
    private val lock = Any()
    private var ownerRef: WeakReference<Any>? = null
    private var launcher: ((onResult: (Result<String>?) -> Unit) -> Unit)? = null
    private var pendingContinuation: CancellableContinuation<Result<String>?>? = null

    fun attach(
        owner: Any? = null,
        launcher: (onResult: (Result<String>?) -> Unit) -> Unit,
    ) {
        synchronized(lock) {
            this.ownerRef = owner?.let { WeakReference(it) }
            this.launcher = launcher
        }
    }

    fun detach(owner: Any? = null) {
        val toCancel: CancellableContinuation<Result<String>?>?
        synchronized(lock) {
            val currentOwner = ownerRef?.get()
            if (owner != null && currentOwner != null && currentOwner !== owner) {
                return
            }
            ownerRef = null
            launcher = null
            toCancel = pendingContinuation
            pendingContinuation = null
        }
        if (toCancel != null && toCancel.isActive) {
            toCancel.resume(null)
        }
    }

    override suspend fun pickCsvText(): Result<String>? {
        val activeLauncher = synchronized(lock) {
            val ownerStillAlive = ownerRef == null || ownerRef?.get() != null
            if (!ownerStillAlive) {
                ownerRef = null
                launcher = null
                null
            } else {
                launcher
            }
        } ?: return Result.failure(IllegalStateException("CSV picker is unavailable: no active Activity attached"))

        return suspendCancellableCoroutine { cont ->
            val previous = synchronized(lock) {
                val prev = pendingContinuation
                pendingContinuation = cont
                prev
            }
            if (previous != null && previous.isActive) {
                previous.resume(null)
            }

            cont.invokeOnCancellation {
                synchronized(lock) {
                    if (pendingContinuation === cont) {
                        pendingContinuation = null
                    }
                }
            }

            val deliver: (Result<String>?) -> Unit = { result ->
                val target = synchronized(lock) {
                    if (pendingContinuation === cont) {
                        pendingContinuation = null
                        cont
                    } else {
                        null
                    }
                }
                if (target != null && target.isActive) {
                    target.resume(result)
                }
            }

            try {
                activeLauncher(deliver)
            } catch (e: Exception) {
                deliver(Result.failure(e))
            }
        }
    }

    companion object {
        fun readCsvTextFromUri(context: Context, uri: Uri): Result<String> = runCatching {
            val stream = context.applicationContext.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to open selected CSV document")
            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
}

class AndroidPermissionsBridge(
    context: Context,
) : PlatformPermissionsBridge {
    private val appContext = context.applicationContext

    override fun getStatus(): OsPermissionsStatus {
        val nm = appContext.getSystemService(NotificationManager::class.java)
        val notificationsGranted = nm?.areNotificationsEnabled() ?: false
        val promotedAllowed = if (Build.VERSION.SDK_INT >= 36) {
            runCatching { nm?.canPostPromotedNotifications() ?: false }.getOrDefault(false)
        } else {
            notificationsGranted
        }

        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        val exactAlarmsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (alarmManager?.canScheduleExactAlarms() ?: false)

        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val batteryIgnored = powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false

        val enabledListeners = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        val listenerEnabled = enabledListeners.contains(appContext.packageName)

        return OsPermissionsStatus(
            notificationsGranted = notificationsGranted,
            exactAlarmsGranted = exactAlarmsGranted,
            batteryOptimizationIgnored = batteryIgnored,
            promotedLiveUpdatesAllowed = promotedAllowed,
            notificationListenerEnabled = listenerEnabled,
        )
    }

    override fun requestOrOpenNotifications() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openExactAlarmSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openNotificationAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun openAppInfoSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", appContext.packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }
}

class AndroidSyncTrigger(
    context: Context,
    private val localStore: RoomSyncLocalStore,
    private val tokenStore: AndroidKeystoreTokenStore,
    private val preferencesStore: AndroidPreferencesStore,
) : SyncTrigger {
    private val appContext = context.applicationContext
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val jobLock = Any()
    private var pendingImmediateJob: Job? = null

    override fun requestImmediateSync() {
        // Run an immediate debounced in-process sync so task/rule/spend edits push to labserver
        // right away (<350ms), falling back to WorkManager if offline or if the push fails.
        synchronized(jobLock) {
            pendingImmediateJob?.cancel()
            pendingImmediateJob = syncScope.launch {
                delay(300L)
                val result = runSyncNow()
                if (result.isFailure) {
                    TuduWorkScheduler.requestImmediateSync(appContext)
                }
            }
        }
    }

    override suspend fun runSyncNow(): Result<String> = syncMutex.withLock {
        if (tokenStore.getBaseUrl().isNullOrBlank()) {
            return@withLock Result.failure(IllegalStateException("Configure Server URL first"))
        }
        if (tokenStore.getApiToken().isNullOrBlank()) {
            return@withLock Result.failure(IllegalStateException("Configure Bearer API Token first"))
        }
        val api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
        try {
            val orchestrator = SyncOrchestrator(api = api, store = localStore)
            val nowUtc = System.currentTimeMillis()
            val cutoff = preferencesStore.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(nowUtc, TimeZone.getDefault().id, cutoff)
            val summary = orchestrator.syncNow(todayLogicalDate = today, nowUtc = nowUtc)
            val statusMessage = if (summary.pushedCount == 0 && summary.pulledCount == 0 && !summary.didBootstrap) {
                "Up to date"
            } else {
                "Synced · pushed ${summary.pushedCount}, pulled ${summary.pulledCount}" +
                    if (summary.didBootstrap) " (bootstrapped)" else ""
            }
            Result.success(statusMessage)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            api.close()
        }
    }
}

/**
 * Activity-backed SAF bridge for exporting Spend CSV/JSON ledgers & Workspace JSON snapshots
 * (`CreateDocument`) and importing Workspace JSON snapshots (`OpenDocument`).
 */
class AndroidWorkspaceSnapshotBridge(
    context: Context,
) : WorkspaceSnapshotBridge {
    private val appContext = context.applicationContext
    private val lock = Any()
    private var ownerRef: WeakReference<Any>? = null
    private var createLauncher: ((suggestedFileName: String, onResult: (Uri?) -> Unit) -> Unit)? = null
    private var openLauncher: ((mimeTypes: Array<String>, onResult: (Uri?) -> Unit) -> Unit)? = null
    private var pendingUriContinuation: CancellableContinuation<Uri?>? = null

    fun attach(
        owner: Any? = null,
        onCreateDocument: (suggestedFileName: String, onResult: (Uri?) -> Unit) -> Unit,
        onOpenDocument: (mimeTypes: Array<String>, onResult: (Uri?) -> Unit) -> Unit,
    ) {
        synchronized(lock) {
            ownerRef = owner?.let { WeakReference(it) }
            createLauncher = onCreateDocument
            openLauncher = onOpenDocument
        }
    }

    fun detach(owner: Any? = null) {
        val toCancel: CancellableContinuation<Uri?>?
        synchronized(lock) {
            val currentOwner = ownerRef?.get()
            if (owner != null && currentOwner != null && currentOwner !== owner) {
                return
            }
            ownerRef = null
            createLauncher = null
            openLauncher = null
            toCancel = pendingUriContinuation
            pendingUriContinuation = null
        }
        if (toCancel != null && toCancel.isActive) {
            toCancel.resume(null)
        }
    }

    override suspend fun saveSnapshotJson(
        suggestedFileName: String,
        snapshotJson: String,
    ): Result<String>? = exportFile(
        suggestedFileName = suggestedFileName,
        mimeType = "application/json",
        content = snapshotJson,
    )

    override suspend fun exportFile(
        suggestedFileName: String,
        mimeType: String,
        content: String,
    ): Result<String>? {
        val launcher = synchronized(lock) {
            val ownerStillAlive = ownerRef == null || ownerRef?.get() != null
            if (!ownerStillAlive) {
                ownerRef = null
                createLauncher = null
                openLauncher = null
                null
            } else {
                createLauncher
            }
        } ?: return Result.failure(IllegalStateException("File export unavailable: no active Activity attached"))

        val uri = awaitUri { deliver -> launcher(suggestedFileName, deliver) } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val out = appContext.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Unable to open destination file for writing")
                out.bufferedWriter(Charsets.UTF_8).use { it.write(content) }
                "Exported $suggestedFileName"
            }
        }
    }

    override suspend fun pickSnapshotJson(): Result<String>? {
        val launcher = synchronized(lock) {
            val ownerStillAlive = ownerRef == null || ownerRef?.get() != null
            if (!ownerStillAlive) {
                ownerRef = null
                createLauncher = null
                openLauncher = null
                null
            } else {
                openLauncher
            }
        } ?: return Result.failure(IllegalStateException("File picker unavailable: no active Activity attached"))

        val uri = awaitUri { deliver ->
            launcher(arrayOf("application/json", "text/plain", "*/*"), deliver)
        } ?: return null

        return withContext(Dispatchers.IO) {
            runCatching {
                val stream = appContext.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Unable to open selected JSON document")
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        }
    }

    private suspend fun awaitUri(launch: ((Uri?) -> Unit) -> Unit): Uri? =
        suspendCancellableCoroutine { cont ->
            val previous = synchronized(lock) {
                val prev = pendingUriContinuation
                pendingUriContinuation = cont
                prev
            }
            if (previous != null && previous.isActive) {
                previous.resume(null)
            }
            cont.invokeOnCancellation {
                synchronized(lock) {
                    if (pendingUriContinuation === cont) {
                        pendingUriContinuation = null
                    }
                }
            }
            val deliver: (Uri?) -> Unit = { uri ->
                val target = synchronized(lock) {
                    if (pendingUriContinuation === cont) {
                        pendingUriContinuation = null
                        cont
                    } else {
                        null
                    }
                }
                if (target != null && target.isActive) {
                    target.resume(uri)
                }
            }
            try {
                launch(deliver)
            } catch (_: Exception) {
                deliver(null)
            }
        }
}

/**
 * Android notification & WorkManager bridge for Spend daily allowance threshold alerts
 * (deduped once per logical day) and Sunday 8:00 PM weekly spend digest notifications.
 */
class AndroidSpendAlertsBridge(
    context: Context,
) : SpendAlertsBridge {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        ensureChannel()
    }

    override fun notifyAllowanceThreshold(
        percentUsed: Int,
        spentFormatted: String,
        allowanceFormatted: String,
    ) {
        postNotification(
            notificationId = NOTIFICATION_ID_THRESHOLD,
            title = "Daily Spend at $percentUsed%",
            body = "You've spent $spentFormatted of your $allowanceFormatted allowance today.",
        )
    }

    override fun notifyAllowanceThresholdIfNeeded(
        logicalDate: String,
        thresholdPct: Int,
        percentUsed: Int,
        spentFormatted: String,
        allowanceFormatted: String,
    ): Boolean {
        synchronized(alertLock) {
            val lastDate = prefs.getString(KEY_LAST_THRESHOLD_DATE, null)
            if (lastDate == logicalDate) return false
            prefs.edit().putString(KEY_LAST_THRESHOLD_DATE, logicalDate).apply()
        }
        notifyAllowanceThreshold(percentUsed, spentFormatted, allowanceFormatted)
        return true
    }

    override fun scheduleWeeklySpendDigest(enabled: Boolean) {
        TuduWorkScheduler.scheduleWeeklySpendDigest(appContext, enabled)
    }

    override fun notifyWeeklySpendDigest(title: String, summary: String) {
        postNotification(
            notificationId = NOTIFICATION_ID_WEEKLY_DIGEST,
            title = title,
            body = summary,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = appContext.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Spend Alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Daily allowance threshold warnings and weekly spend summaries"
        }
        nm.createNotificationChannel(channel)
    }

    private fun postNotification(notificationId: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel()
        val nm = appContext.getSystemService(NotificationManager::class.java) ?: return
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(appContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(appContext)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(notificationId, notification) }
    }

    companion object {
        const val CHANNEL_ID = "tudu_spend_alerts"
        private const val PREFS_NAME = "tudu_spend_alerts_prefs"
        private const val KEY_LAST_THRESHOLD_DATE = "last_threshold_alert_logical_date"
        private const val NOTIFICATION_ID_THRESHOLD = 4201
        private const val NOTIFICATION_ID_WEEKLY_DIGEST = 4202
        private val alertLock = Any()
    }
}

/**
 * Activity-backed image picker bridge wired from MainActivity via ActivityResultContracts.GetContent.
 * Scales selected images down to max 256x256 and compresses to WebP/JPEG <= 150 KB as a
 * `data:image/...;base64,...` URI so avatars sync cleanly in `user_settings`.
 */
class AndroidAvatarPickerBridge(
    context: Context,
) : AvatarPickerBridge {
    private val appContext = context.applicationContext
    private val lock = Any()
    private var ownerRef: WeakReference<Any>? = null
    private var launcher: ((onResult: (Uri?) -> Unit) -> Unit)? = null
    private var pendingContinuation: CancellableContinuation<Uri?>? = null

    fun attach(
        owner: Any? = null,
        launcher: (onResult: (Uri?) -> Unit) -> Unit,
    ) {
        synchronized(lock) {
            ownerRef = owner?.let { WeakReference(it) }
            this.launcher = launcher
        }
    }

    fun detach(owner: Any? = null) {
        val toCancel: CancellableContinuation<Uri?>?
        synchronized(lock) {
            val currentOwner = ownerRef?.get()
            if (owner != null && currentOwner != null && currentOwner !== owner) {
                return
            }
            ownerRef = null
            launcher = null
            toCancel = pendingContinuation
            pendingContinuation = null
        }
        if (toCancel != null && toCancel.isActive) {
            toCancel.resume(null)
        }
    }

    override suspend fun pickAvatarDataUri(): Result<String>? = pickCompressedAvatarDataUri()

    override suspend fun pickCompressedAvatarDataUri(): Result<String>? {
        val activeLauncher = synchronized(lock) {
            val ownerStillAlive = ownerRef == null || ownerRef?.get() != null
            if (!ownerStillAlive) {
                ownerRef = null
                launcher = null
                null
            } else {
                launcher
            }
        } ?: return Result.failure(IllegalStateException("Avatar picker is unavailable: no active Activity attached"))

        val uri = suspendCancellableCoroutine<Uri?> { cont ->
            val previous = synchronized(lock) {
                val prev = pendingContinuation
                pendingContinuation = cont
                prev
            }
            if (previous != null && previous.isActive) {
                previous.resume(null)
            }
            cont.invokeOnCancellation {
                synchronized(lock) {
                    if (pendingContinuation === cont) {
                        pendingContinuation = null
                    }
                }
            }
            val deliver: (Uri?) -> Unit = { picked ->
                val target = synchronized(lock) {
                    if (pendingContinuation === cont) {
                        pendingContinuation = null
                        cont
                    } else {
                        null
                    }
                }
                if (target != null && target.isActive) {
                    target.resume(picked)
                }
            }
            try {
                activeLauncher(deliver)
            } catch (_: Exception) {
                deliver(null)
            }
        } ?: return null

        return withContext(Dispatchers.IO) {
            encodeCompressedAvatarDataUri(appContext, uri)
        }
    }

    companion object {
        private const val MAX_DIMENSION_PX = 256
        // 110 KB raw binary -> max ~147 KB base64 data URI, safely under server's 160,000 char cap.
        private const val MAX_ENCODED_BYTES = 110 * 1024

        fun encodeCompressedAvatarDataUri(context: Context, uri: Uri): Result<String> = runCatching {
            val resolver = context.applicationContext.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: throw IllegalStateException("Unable to read selected image")

            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            require(srcW > 0 && srcH > 0) { "Selected file is not a valid image" }

            var sampleSize = 1
            while (max(srcW / sampleSize, srcH / sampleSize) > MAX_DIMENSION_PX * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Unable to decode selected image")

            val maxSide = max(decoded.width, decoded.height)
            val scaled = if (maxSide > MAX_DIMENSION_PX) {
                val ratio = MAX_DIMENSION_PX.toFloat() / maxSide.toFloat()
                val targetW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            try {
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val qualities = intArrayOf(85, 70, 55, 40, 28)
                var chosenBytes: ByteArray? = null
                for (q in qualities) {
                    val out = ByteArrayOutputStream()
                    scaled.compress(format, q, out)
                    val candidate = out.toByteArray()
                    chosenBytes = candidate
                    if (candidate.size <= MAX_ENCODED_BYTES) break
                }
                val bytes = chosenBytes ?: throw IllegalStateException("Failed to compress avatar image")
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                "data:image/webp;base64,$b64"
            } finally {
                scaled.recycle()
            }
        }
    }
}

class AndroidServerControlBridge(
    private val clientFactory: () -> TuduSyncApiClient?,
) : ServerControlBridge {
    private suspend inline fun <T> withClient(block: (TuduSyncApiClient) -> T): Result<T> {
        val client = clientFactory()
            ?: return Result.failure(IllegalStateException("Configure Server URL & Bearer token first"))
        return try {
            Result.success(block(client))
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            client.close()
        }
    }

    override suspend fun fetchServerHealth(): Result<ServerHealthReport> =
        withClient { it.fetchServerHealth() }

    override suspend fun setFanSpeed(level: String): Result<ServerControlActionResponse> =
        withClient { it.setFanSpeed(level) }

    override suspend fun controlService(unit: String, action: String): Result<ServerControlActionResponse> =
        withClient { it.controlService(unit, action) }

    override suspend fun restartTudu(confirmation: String): Result<ServerControlActionResponse> =
        withClient { it.restartTudu(confirmation) }

    override suspend fun rebootServer(confirmation: String): Result<ServerControlActionResponse> =
        withClient { it.rebootServer(confirmation) }

    override suspend fun shutdownServer(confirmation: String): Result<ServerControlActionResponse> =
        withClient { it.shutdownServer(confirmation) }
}
