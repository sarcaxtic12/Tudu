package com.hyder.tudu.feature.menu

import com.hyder.tudu.app.AppBuildInfo
import com.hyder.tudu.app.NoOpServerControlBridge
import com.hyder.tudu.app.ServerControlBridge
import com.hyder.tudu.core.designsystem.MenuDensityStyle
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.data.RawCaptureLogEntry
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.AppUpdateBridge
import com.hyder.tudu.shared.AppUpdateInstallResult
import com.hyder.tudu.shared.AvatarPickerBridge
import com.hyder.tudu.shared.CsvFilePickerBridge
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.LatestReleaseInfo
import com.hyder.tudu.shared.ReleaseChangelogEntry
import com.hyder.tudu.shared.NoOpAppUpdateBridge
import com.hyder.tudu.shared.NoOpAvatarPickerBridge
import com.hyder.tudu.shared.NoOpWorkspaceSnapshotBridge
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.ScheduleMode
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SemverComparator
import com.hyder.tudu.shared.ServerHealthReport
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.UserSettingsDocument
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

enum class MenuRoute {
    ROOT,
    PROFILE,
    ACCOUNT,
    SELF_HOSTED_SETUP,
    SERVER_CONTROLS,
    PREFERENCES,
    SETTINGS,
    UPDATES,
}

enum class MenuSyncStatus {
    SYNCED,
    WAITING_TO_SYNC,
    OFFLINE,
}

data class MenuUiState(
    val currentRoute: MenuRoute = MenuRoute.ROOT,
    val appVersion: String = AppBuildInfo.DISPLAY_VERSION,
    // Profile (15)
    val displayName: String = "",
    val workspaceHandle: String = "",
    val focusRole: String = "",
    val email: String? = null,
    val avatarDataUri: String? = null,
    val avatarPickingInProgress: Boolean = false,
    // Account & Self-Hosted Server
    val serverBaseUrl: String = "",
    val apiTokenInput: String = "",
    val hasStoredToken: Boolean = false,
    val isServerConnected: Boolean = false,
    val pendingSyncCount: Int = 0,
    val healthCheckInProgress: Boolean = false,
    val healthCheckOk: Boolean? = null,
    val healthStatusMessage: String? = null,
    val syncInProgress: Boolean = false,
    val syncStatusMessage: String? = null,
    val backupInProgress: Boolean = false,
    val backupStatusMessage: String? = null,
    val lastBackupAtUtc: Long? = null,
    val localDbSizeBytes: Long = 0L,
    val clearCacheInProgress: Boolean = false,
    val snapshotInProgress: Boolean = false,
    val snapshotStatusMessage: String? = null,
    val dangerStatusMessage: String? = null,
    // Server Controls
    val serverHealthReport: ServerHealthReport? = null,
    val serverHealthLoading: Boolean = false,
    val serverHealthError: String? = null,
    val serverControlBusy: Boolean = false,
    val serverControlMessage: String? = null,
    val serverRefreshIntervalSeconds: Int = 1,
    // Preferences (17)
    val defaultReminderPreset: ReminderPreset = ReminderPreset.OFF,
    val autoOrderByPriority: Boolean = true,
    val archiveYesterdayAtMidnight: Boolean = true,
    val logicalDayCutoffHour: Int = Temporal.DEFAULT_CUTOFF_HOUR,
    val baseTags: List<String> = UserSettingsDocument.DEFAULT_BASE_TAGS,
    val customTags: List<String> = emptyList(),
    val defaultScheduleMode: ScheduleMode = ScheduleMode.ROUND_ROBIN,
    val defaultWorkBlockMinutes: Int = 30,
    val defaultBreakMinutes: Int = 10,
    val lateStartSilentThresholdMinutes: Int = 5,
    val lateStartDefaultAction: LateStartDefaultAction = LateStartDefaultAction.ASK,
    // App Settings (18)
    val menuStyle: MenuDensityStyle = MenuDensityStyle.GROUPED_CARDS,
    val polarity: ThemePolarity = ThemePolarity.DARK,
    val highContrast: Boolean = false,
    val reducedMotion: Boolean = false,
    val reducedTransparency: Boolean = false,
    val glassClarity: GlassClarity = GlassClarity.REGULAR,
    val hapticsAndChimes: Boolean = true,
    val dockBadgeCounts: Boolean = true,
    val permissions: OsPermissionsStatus = OsPermissionsStatus(),
    // Spend & Notification Capture Bridges
    val ignoreKeywords: List<String> = emptyList(),
    val paymentInstruments: List<PaymentInstrumentConfig> = emptyList(),
    val redactedNotificationCount: Int = 0,
    val csvImportInProgress: Boolean = false,
    val csvImportStatus: String? = null,
    val showRawLogSheet: Boolean = false,
    val rawLogLoading: Boolean = false,
    val rawLogEntries: List<RawCaptureLogEntry> = emptyList(),
    // App Updates
    val availableUpdate: LatestReleaseInfo? = null,
    val changelogs: List<ReleaseChangelogEntry> = emptyList(),
    val dismissedUpdateVersion: String? = null,
    val updateCheckInProgress: Boolean = false,
    val updateStatusMessage: String? = null,
    val updateDownloadProgress: Float? = null,
    val isUpdateDownloaded: Boolean = false,
    val updateError: String? = null,
    val statusBanner: String? = null,
) {
    val resolvedDisplayName: String
        get() = displayName.trim().ifEmpty { "Tudu Workspace" }

    val resolvedHandle: String
        get() {
            val raw = workspaceHandle.trim()
            if (raw.isEmpty()) return "@local"
            return if (raw.startsWith("@")) raw else "@$raw"
        }

    val syncStatus: MenuSyncStatus
        get() = when {
            serverBaseUrl.isBlank() || !hasStoredToken || healthCheckOk == false -> MenuSyncStatus.OFFLINE
            pendingSyncCount > 0 || syncInProgress -> MenuSyncStatus.WAITING_TO_SYNC
            else -> MenuSyncStatus.SYNCED
        }

    val formattedDbSize: String
        get() = formatBytesReadable(localDbSizeBytes)
}

fun formatBytesReadable(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return "${kb.roundToInt().coerceAtLeast(1)} KB"
    }
    val mbTenths = ((bytes * 10.0) / (1024.0 * 1024.0)).roundToInt().coerceAtLeast(10)
    return "${mbTenths / 10}.${mbTenths % 10} MB"
}

fun computeProfileInitials(displayName: String): String {
    val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "TD"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts.first().first()}${parts.last().first()}".uppercase()
    }
}

fun MenuDensityStyle.toWireValue(): String = name

fun parseMenuDensityStyle(raw: String?): MenuDensityStyle = when (raw?.trim()?.uppercase()) {
    "COMPACT_LIST", "DRAWER" -> MenuDensityStyle.COMPACT_LIST
    "MINIMAL", "TAB" -> MenuDensityStyle.MINIMAL
    else -> MenuDensityStyle.GROUPED_CARDS
}

fun MenuDensityStyle.displayLabel(): String = when (this) {
    MenuDensityStyle.GROUPED_CARDS -> "Grouped Cards"
    MenuDensityStyle.COMPACT_LIST -> "Compact List"
    MenuDensityStyle.MINIMAL -> "Minimal"
}

fun ThemePolarity.surfaceLabel(): String = when (this) {
    ThemePolarity.DARK -> "Obsidian Charcoal"
    ThemePolarity.LIGHT -> "Light Porcelain"
    ThemePolarity.SYSTEM -> "System"
}

@OptIn(ExperimentalTime::class)
class MenuViewModel(
    private val userSettingsRepository: UserSettingsRepository?,
    private val preferencesStore: AppPreferencesStore?,
    private val tokenStore: SecureTokenStore?,
    private val endpointProvider: MutableServerEndpointProvider?,
    private val permissionsBridge: PlatformPermissionsBridge?,
    private val syncTrigger: SyncTrigger?,
    private val healthClientFactory: () -> TuduSyncApiClient?,
    private val serverControlBridge: ServerControlBridge = NoOpServerControlBridge,
    private val workspaceSnapshotBridge: WorkspaceSnapshotBridge = NoOpWorkspaceSnapshotBridge,
    private val avatarPickerBridge: AvatarPickerBridge = NoOpAvatarPickerBridge,
    private val localDbSizeBytesProvider: () -> Long = { 0L },
    private val appVersion: String = AppBuildInfo.DISPLAY_VERSION,
    private val scope: CoroutineScope,
    private val systemReducedMotion: Boolean = false,
    private val onPreferencesApplied: (UserPreferencesSnapshot) -> Unit = {},
    private val spendRepository: SpendRepository? = null,
    private val ingestSource: TransactionIngestSource? = null,
    private val csvFilePicker: CsvFilePickerBridge? = null,
    private val clockUtcMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val tzIanaProvider: () -> String = { Temporal.DEFAULT_TZ_IANA },
    private val appUpdateBridge: AppUpdateBridge = NoOpAppUpdateBridge,
) {
    private var explicitReducedMotionOverride: Boolean? = preferencesStore?.load()?.reducedMotionOverride
    private val settingsWriteMutex = Mutex()
    private var isHealthPollInFlight: Boolean = false
    private var lastAutoSyncAtUtc: Long = 0L

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<MenuUiState> = _uiState.asStateFlow()

    init {
        observeUserSettings()
        observePendingSyncOutbox()
        probeServerConnectionSilently()
        checkForUpdates(manual = false)
    }

    private fun loadInitialState(): MenuUiState {
        val prefs = preferencesStore?.load() ?: UserPreferencesSnapshot()
        val polarity = parseThemePolarity(prefs.themePolarityWire)
        val storedUrl = endpointProvider?.getBaseUrl().orEmpty()
        val storedToken = tokenStore?.getApiToken()
        val redacted = ingestSource?.getRedactedCount() ?: prefs.redactedNotificationCount
        return MenuUiState(
            appVersion = appVersion,
            serverBaseUrl = storedUrl,
            apiTokenInput = "",
            hasStoredToken = !storedToken.isNullOrBlank(),
            localDbSizeBytes = runCatching { localDbSizeBytesProvider() }.getOrDefault(0L),
            logicalDayCutoffHour = prefs.logicalDayCutoffHour,
            lateStartSilentThresholdMinutes = prefs.lateStartSilentThresholdMinutes,
            lateStartDefaultAction = prefs.lateStartDefaultAction,
            defaultBreakMinutes = prefs.defaultBreakMinutes,
            polarity = polarity,
            highContrast = prefs.highContrast,
            reducedMotion = prefs.reducedMotionOverride ?: systemReducedMotion,
            reducedTransparency = prefs.reducedTransparency,
            glassClarity = parseGlassClarity(prefs.glassClarity),
            serverRefreshIntervalSeconds = prefs.serverRefreshIntervalSeconds.coerceIn(1, 300),
            permissions = permissionsBridge?.getStatus() ?: OsPermissionsStatus(),
            ignoreKeywords = prefs.ignoreKeywords,
            paymentInstruments = PaymentInstrumentConfig.parseList(prefs.paymentInstrumentsJson),
            redactedNotificationCount = redacted,
        )
    }

    private fun observeUserSettings() {
        val repo = userSettingsRepository ?: return
        scope.launch {
            repo.observeSettings().collect { doc ->
                explicitReducedMotionOverride = doc.appSettings.reducedMotionOverride
                // Keep SharedPreferences snapshot in sync when settings arrive via server pull/bootstrap
                // so background workers and cold start always read the latest synced preferences.
                val bridged = repo.bridgeToPreferencesStore(doc)
                if (bridged != null) {
                    onPreferencesApplied(bridged)
                }
                _uiState.update { state ->
                    state.copy(
                        displayName = doc.profile.displayName,
                        workspaceHandle = doc.profile.workspaceHandle,
                        focusRole = doc.profile.focusRole.ifBlank { doc.profile.subtitle },
                        email = doc.profile.email,
                        avatarDataUri = doc.avatarDataUri,
                        defaultReminderPreset = ReminderPreset.fromWire(doc.preferences.defaultReminderPreset),
                        autoOrderByPriority = doc.preferences.autoOrderByPriority,
                        archiveYesterdayAtMidnight = doc.preferences.archiveYesterdayAtMidnight,
                        logicalDayCutoffHour = doc.preferences.logicalDayCutoffHour,
                        baseTags = doc.baseTags,
                        customTags = doc.customTags,
                        defaultScheduleMode = parseScheduleMode(doc.preferences.defaultScheduleMode),
                        defaultWorkBlockMinutes = doc.preferences.defaultWorkBlockMinutes,
                        defaultBreakMinutes = doc.preferences.defaultBreakMinutes,
                        lateStartSilentThresholdMinutes = doc.preferences.lateStartSilentThresholdMinutes,
                        lateStartDefaultAction = LateStartDefaultAction.fromWire(doc.preferences.lateStartDefaultAction),
                        menuStyle = parseMenuDensityStyle(doc.appSettings.menuStyle),
                        polarity = parseThemePolarity(doc.appSettings.themePolarityWire),
                        highContrast = doc.appSettings.highContrast,
                        reducedMotion = doc.appSettings.reducedMotionOverride ?: systemReducedMotion,
                        reducedTransparency = doc.appSettings.reducedTransparency,
                        glassClarity = parseGlassClarity(doc.appSettings.glassClarity),
                        serverRefreshIntervalSeconds = doc.appSettings.serverRefreshIntervalSeconds.coerceIn(1, 300),
                        hapticsAndChimes = doc.appSettings.hapticsEnabled,
                        dockBadgeCounts = doc.appSettings.dockBadgeCounts,
                        lastBackupAtUtc = doc.appSettings.lastBackupAtUtc ?: state.lastBackupAtUtc,
                        ignoreKeywords = doc.preferences.ignoreKeywords,
                    )
                }
            }
        }
    }

    private fun observePendingSyncOutbox() {
        val repo = userSettingsRepository ?: return
        scope.launch {
            repo.observePendingSyncCount().collect { count ->
                _uiState.update { it.copy(pendingSyncCount = count) }
            }
        }
    }

    // --- Navigation ---

    fun openRoute(route: MenuRoute) {
        _uiState.update { it.copy(currentRoute = route) }
        when (route) {
            MenuRoute.ACCOUNT -> refreshLocalDbSize()
            MenuRoute.SETTINGS -> refreshPermissions()
            MenuRoute.SERVER_CONTROLS -> refreshServerHealth()
            MenuRoute.ROOT -> if (!_uiState.value.isServerConnected) probeServerConnectionSilently()
            else -> Unit
        }
    }

    fun navigateBack(): Boolean {
        if (_uiState.value.currentRoute == MenuRoute.ROOT) return false
        _uiState.update { it.copy(currentRoute = MenuRoute.ROOT) }
        return true
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    // --- In-App Updates ---

    fun checkForUpdates(manual: Boolean = false) {
        if (_uiState.value.updateCheckInProgress) return
        val baseUrl = endpointProvider?.getBaseUrl()?.trim().orEmpty()
        val token = tokenStore?.getApiToken()?.trim().orEmpty()
        if (baseUrl.isBlank() || token.isBlank()) {
            if (manual) {
                _uiState.update {
                    it.copy(
                        updateStatusMessage = "Connect your server first",
                        updateError = null,
                    )
                }
            }
            return
        }
        val client = healthClientFactory()
        if (client == null) {
            if (manual) {
                _uiState.update {
                    it.copy(
                        updateStatusMessage = "Connect your server first",
                        updateError = null,
                    )
                }
            }
            return
        }

        _uiState.update {
            it.copy(
                updateCheckInProgress = true,
                updateError = if (manual) null else it.updateError,
            )
        }

        scope.launch {
            try {
                val release = client.fetchLatestRelease(baseUrl = baseUrl, token = token)
                val isNewer = release.available && SemverComparator.isNewer(
                    currentVersion = AppBuildInfo.VERSION_NAME,
                    candidateVersion = release.version,
                )
                if (isNewer) {
                    val alreadyDownloaded = runCatching {
                        appUpdateBridge.isUpdateDownloaded(release.sha256)
                    }.getOrDefault(false)
                    _uiState.update { cur ->
                        cur.copy(
                            updateCheckInProgress = false,
                            availableUpdate = release,
                            changelogs = release.changelogs.ifEmpty { cur.changelogs },
                            dismissedUpdateVersion = if (manual) null else cur.dismissedUpdateVersion,
                            isUpdateDownloaded = alreadyDownloaded,
                            updateStatusMessage = if (alreadyDownloaded) {
                                "Update v${release.version} downloaded · Ready to install"
                            } else {
                                "Update available: v${release.version}"
                            },
                            updateError = null,
                        )
                    }
                } else if (manual) {
                    _uiState.update { cur ->
                        cur.copy(
                            updateCheckInProgress = false,
                            availableUpdate = null,
                            isUpdateDownloaded = false,
                            changelogs = release.changelogs.ifEmpty { cur.changelogs },
                            updateStatusMessage = "Up to date (v${AppBuildInfo.VERSION_NAME})",
                            updateError = null,
                        )
                    }
                } else {
                    _uiState.update { cur ->
                        cur.copy(
                            updateCheckInProgress = false,
                            availableUpdate = null,
                            isUpdateDownloaded = false,
                            changelogs = release.changelogs.ifEmpty { cur.changelogs },
                        )
                    }
                }
            } catch (c: CancellationException) {
                _uiState.update { it.copy(updateCheckInProgress = false) }
                throw c
            } catch (e: Exception) {
                _uiState.update { cur ->
                    cur.copy(
                        updateCheckInProgress = false,
                        updateError = if (manual) (e.message ?: "Could not check for updates") else cur.updateError,
                    )
                }
            } finally {
                client.close()
            }
        }
    }

    fun dismissUpdatePrompt() {
        _uiState.update { cur ->
            cur.copy(
                dismissedUpdateVersion = cur.availableUpdate?.version,
                updateError = null,
            )
        }
    }

    fun refreshUpdateDownloadState(bridge: AppUpdateBridge = appUpdateBridge) {
        val release = _uiState.value.availableUpdate ?: return
        scope.launch {
            val cached = runCatching { bridge.isUpdateDownloaded(release.sha256) }.getOrDefault(false)
            _uiState.update { cur ->
                if (cur.availableUpdate?.version != release.version) return@update cur
                cur.copy(
                    isUpdateDownloaded = cached,
                    updateStatusMessage = if (cached && cur.updateDownloadProgress == null) {
                        "Update v${release.version} downloaded · Ready to install"
                    } else {
                        cur.updateStatusMessage
                    },
                )
            }
        }
    }

    fun installAvailableUpdate(bridge: AppUpdateBridge = appUpdateBridge) {
        if (_uiState.value.updateDownloadProgress != null) return
        val release = _uiState.value.availableUpdate ?: return
        scope.launch {
            val alreadyDownloaded = runCatching { bridge.isUpdateDownloaded(release.sha256) }.getOrDefault(false)
            if (alreadyDownloaded) {
                _uiState.update {
                    it.copy(
                        isUpdateDownloaded = true,
                        updateError = null,
                        updateStatusMessage = "Opening installer...",
                    )
                }
                val installResult = try {
                    bridge.installDownloadedApk(expectedSha256 = release.sha256)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    AppUpdateInstallResult.Failed(e.message ?: "Could not open installer")
                }
                when (installResult) {
                    AppUpdateInstallResult.InstallerLaunched -> {
                        _uiState.update {
                            it.copy(
                                isUpdateDownloaded = true,
                                updateDownloadProgress = null,
                                updateStatusMessage = "Update v${release.version} downloaded · Ready to install",
                                updateError = null,
                            )
                        }
                    }
                    AppUpdateInstallResult.PermissionRequired -> {
                        _uiState.update {
                            it.copy(
                                isUpdateDownloaded = true,
                                updateDownloadProgress = null,
                                updateError = "Allow installs from Tudu in Android Settings, then tap Install again.",
                            )
                        }
                    }
                    is AppUpdateInstallResult.Failed -> {
                        _uiState.update {
                            it.copy(
                                isUpdateDownloaded = false,
                                updateDownloadProgress = null,
                                updateError = installResult.message,
                            )
                        }
                    }
                }
                return@launch
            }

            val baseUrl = endpointProvider?.getBaseUrl()?.trim().orEmpty()
            val token = tokenStore?.getApiToken()?.trim().orEmpty()
            if (baseUrl.isBlank() || token.isBlank()) {
                _uiState.update { it.copy(updateError = "Connect your server first") }
                return@launch
            }
            val apkUrl = TuduSyncApiClient.latestReleaseApkUrl(baseUrl)
            _uiState.update {
                it.copy(
                    updateDownloadProgress = 0f,
                    updateError = null,
                    updateStatusMessage = "Downloading update...",
                )
            }
            val result = try {
                bridge.downloadAndInstall(
                    apkUrl = apkUrl,
                    bearerToken = token,
                    expectedSha256 = release.sha256,
                    onProgress = { progress ->
                        val clamped = progress.coerceIn(0f, 1f)
                        _uiState.update { cur -> cur.copy(updateDownloadProgress = clamped) }
                    },
                )
            } catch (c: CancellationException) {
                _uiState.update { it.copy(updateDownloadProgress = null) }
                throw c
            } catch (e: Exception) {
                AppUpdateInstallResult.Failed(e.message ?: "Update download failed")
            }

            when (result) {
                AppUpdateInstallResult.InstallerLaunched -> {
                    _uiState.update {
                        it.copy(
                            isUpdateDownloaded = true,
                            updateDownloadProgress = null,
                            updateStatusMessage = "Update v${release.version} downloaded · Ready to install",
                            updateError = null,
                        )
                    }
                }
                AppUpdateInstallResult.PermissionRequired -> {
                    val cachedAfterPerm = runCatching { bridge.isUpdateDownloaded(release.sha256) }.getOrDefault(false)
                    _uiState.update {
                        it.copy(
                            isUpdateDownloaded = cachedAfterPerm,
                            updateDownloadProgress = null,
                            updateError = if (cachedAfterPerm) {
                                "Allow installs from Tudu in Android Settings, then tap Install again."
                            } else {
                                "Allow installs from Tudu in Android Settings, then tap Update now again."
                            },
                        )
                    }
                }
                is AppUpdateInstallResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            isUpdateDownloaded = false,
                            updateDownloadProgress = null,
                            updateError = result.message,
                        )
                    }
                }
            }
        }
    }

    fun refreshLocalDbSize() {
        val size = runCatching { localDbSizeBytesProvider() }.getOrDefault(0L)
        _uiState.update { it.copy(localDbSizeBytes = size) }
    }

    // --- Header Server Backup Action ---

    fun triggerServerBackup() {
        if (_uiState.value.backupInProgress) return
        _uiState.update {
            it.copy(
                backupInProgress = true,
                backupStatusMessage = "Running server backup...",
            )
        }
        scope.launch {
            val client = healthClientFactory()
            if (client == null) {
                _uiState.update {
                    it.copy(
                        backupInProgress = false,
                        backupStatusMessage = "Configure labserver URL & token first",
                        statusBanner = "Configure labserver URL & token first",
                    )
                }
                return@launch
            }
            try {
                val res = client.triggerServerBackup()
                res.fold(
                    onSuccess = { backup ->
                        val now = clockUtcMs()
                        settingsWriteMutex.withLock {
                            userSettingsRepository?.updateAppSettings(now) { app ->
                                app.copy(lastBackupAtUtc = now)
                            }
                        }
                        val msg = if (backup.ok) {
                            "Backup complete · ${backup.retained} retained"
                        } else {
                            "Backup returned ok=false"
                        }
                        _uiState.update {
                            it.copy(
                                backupInProgress = false,
                                lastBackupAtUtc = now,
                                backupStatusMessage = msg,
                                statusBanner = msg,
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Server backup failed"
                        _uiState.update {
                            it.copy(
                                backupInProgress = false,
                                backupStatusMessage = msg,
                                statusBanner = msg,
                            )
                        }
                    },
                )
            } finally {
                client.close()
            }
        }
    }

    // --- Profile (15) ---

    fun saveProfile(
        displayName: String,
        workspaceHandle: String,
        focusRole: String,
        avatarDataUri: String? = _uiState.value.avatarDataUri,
    ) {
        val cleanName = displayName.trim()
        val cleanHandle = workspaceHandle.trim().removePrefix("@").let {
            if (it.isEmpty()) "" else "@$it"
        }
        val cleanRole = focusRole.trim()
        val cleanAvatar = avatarDataUri?.trim()?.takeIf { it.isNotEmpty() }

        _uiState.update {
            it.copy(
                displayName = cleanName,
                workspaceHandle = cleanHandle,
                focusRole = cleanRole,
                avatarDataUri = cleanAvatar,
                statusBanner = "Profile saved",
            )
        }

        val repo = userSettingsRepository ?: return
        scope.launch {
            settingsWriteMutex.withLock {
                repo.updateSettings(clockUtcMs()) { cur ->
                    cur.copy(
                        profile = cur.profile.copy(
                            displayName = cleanName,
                            workspaceHandle = cleanHandle,
                            focusRole = cleanRole,
                            subtitle = cleanRole,
                            tzIana = tzIanaProvider(),
                        ),
                        avatarDataUri = cleanAvatar,
                    )
                }
            }
        }
    }

    fun pickAvatar() {
        if (_uiState.value.avatarPickingInProgress) return
        _uiState.update { it.copy(avatarPickingInProgress = true) }
        scope.launch {
            val result = runCatching { avatarPickerBridge.pickCompressedAvatarDataUri() }.getOrNull()
            if (result == null) {
                _uiState.update { it.copy(avatarPickingInProgress = false) }
                return@launch
            }
            result.fold(
                onSuccess = { dataUri ->
                    val clean = dataUri.trim().takeIf { it.isNotEmpty() }
                    _uiState.update {
                        it.copy(
                            avatarPickingInProgress = false,
                            avatarDataUri = clean,
                            statusBanner = "Avatar updated",
                        )
                    }
                    settingsWriteMutex.withLock {
                        userSettingsRepository?.updateAvatar(clockUtcMs(), clean)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            avatarPickingInProgress = false,
                            statusBanner = err.message ?: "Could not load avatar",
                        )
                    }
                },
            )
        }
    }

    // --- Account & labserver (16) ---

    fun onServerBaseUrlInput(url: String) {
        _uiState.update { it.copy(serverBaseUrl = url) }
    }

    fun onApiTokenInput(token: String) {
        _uiState.update { it.copy(apiTokenInput = token) }
    }

    fun saveServerConnection(baseUrl: String, bearerToken: String) {
        endpointProvider?.setBaseUrl(baseUrl.trim())
        val trimmedToken = bearerToken.trim()
        if (trimmedToken.isNotEmpty()) {
            tokenStore?.setApiToken(trimmedToken)
        }
        val hasToken = !tokenStore?.getApiToken().isNullOrBlank()
        _uiState.update {
            it.copy(
                serverBaseUrl = baseUrl.trim(),
                apiTokenInput = "",
                hasStoredToken = hasToken,
                healthStatusMessage = "Credentials saved to Keystore",
                healthCheckOk = null,
            )
        }
        if (baseUrl.trim().isNotEmpty() && hasToken) {
            probeServerConnectionSilently()
            syncNow(silent = true)
            checkForUpdates(manual = false)
        }
    }

    fun saveServerCredentials() {
        val state = _uiState.value
        saveServerConnection(state.serverBaseUrl, state.apiTokenInput)
    }

    fun clearStoredToken() {
        tokenStore?.clearApiToken()
        _uiState.update {
            it.copy(
                apiTokenInput = "",
                hasStoredToken = false,
                isServerConnected = false,
                serverHealthReport = null,
                healthStatusMessage = "Bearer token cleared",
                healthCheckOk = null,
            )
        }
    }

    fun probeServerConnectionSilently() {
        val state = _uiState.value
        if (state.serverBaseUrl.isBlank() || !state.hasStoredToken) return
        scope.launch {
            val client = healthClientFactory() ?: return@launch
            try {
                val res = client.health()
                if (res.ok) {
                    _uiState.update { cur ->
                        cur.copy(
                            isServerConnected = cur.serverBaseUrl.isNotBlank() && cur.hasStoredToken,
                            healthCheckOk = true,
                        )
                    }
                }
            } catch (_: Exception) {
                // Silent probe: do not overwrite user-visible messages if offline
            } finally {
                client.close()
            }
        }
    }

    fun testConnectionHealth() {
        val state = _uiState.value
        if (state.serverBaseUrl.isNotBlank()) {
            endpointProvider?.setBaseUrl(state.serverBaseUrl.trim())
        }
        if (state.apiTokenInput.isNotBlank()) {
            tokenStore?.setApiToken(state.apiTokenInput.trim())
        }
        val hasToken = !tokenStore?.getApiToken().isNullOrBlank()

        _uiState.update {
            it.copy(
                apiTokenInput = "",
                hasStoredToken = hasToken,
                healthCheckInProgress = true,
                healthStatusMessage = "Testing /api/health...",
                healthCheckOk = null,
            )
        }

        scope.launch {
            val client = healthClientFactory()
            if (client == null) {
                _uiState.update {
                    it.copy(
                        healthCheckInProgress = false,
                        healthCheckOk = false,
                        isServerConnected = false,
                        healthStatusMessage = "Configure Server URL first",
                    )
                }
                return@launch
            }
            try {
                val res = client.health()
                val connected = res.ok && hasToken
                _uiState.update {
                    it.copy(
                        healthCheckInProgress = false,
                        healthCheckOk = res.ok,
                        isServerConnected = connected,
                        healthStatusMessage = if (res.ok) {
                            "Connected · Tudu Server v${res.version}"
                        } else {
                            "Server reported ok=false"
                        },
                    )
                }
                if (connected) {
                    syncNow(silent = true)
                    checkForUpdates(manual = false)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        healthCheckInProgress = false,
                        healthCheckOk = false,
                        isServerConnected = false,
                        healthStatusMessage = e.message ?: "Connection failed",
                    )
                }
            } finally {
                client.close()
            }
        }
    }

    fun syncIfStale(minIntervalMs: Long = 15_000L) {
        val state = _uiState.value
        if (state.serverBaseUrl.isBlank() || !state.hasStoredToken || state.syncInProgress) return
        val now = clockUtcMs()
        if (now - lastAutoSyncAtUtc < minIntervalMs) return
        lastAutoSyncAtUtc = now
        syncNow(silent = true)
    }

    fun syncNow(silent: Boolean = false) {
        val trigger = syncTrigger
        if (trigger == null) {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        syncStatusMessage = "Sync unavailable on this platform",
                        statusBanner = "Sync unavailable on this platform",
                    )
                }
            }
            return
        }
        val state = _uiState.value
        if (state.syncInProgress) return
        if (state.serverBaseUrl.isNotBlank()) {
            endpointProvider?.setBaseUrl(state.serverBaseUrl.trim())
        }
        if (state.apiTokenInput.isNotBlank()) {
            tokenStore?.setApiToken(state.apiTokenInput.trim())
        }
        val hasToken = !tokenStore?.getApiToken().isNullOrBlank()
        _uiState.update {
            it.copy(
                serverBaseUrl = state.serverBaseUrl.trim(),
                apiTokenInput = "",
                hasStoredToken = hasToken,
                syncInProgress = true,
                syncStatusMessage = if (silent) it.syncStatusMessage else "Syncing with labserver...",
            )
        }
        scope.launch {
            val result = trigger.runSyncNow()
            lastAutoSyncAtUtc = clockUtcMs()
            refreshLocalDbSize()
            _uiState.update { cur ->
                val succeeded = result.isSuccess
                val formattedMsg = result.fold(
                    onSuccess = { msg -> normalizeSyncSuccessMessage(msg) },
                    onFailure = { err -> err.message ?: "Sync failed" },
                )
                cur.copy(
                    syncInProgress = false,
                    healthCheckOk = if (succeeded) true else false,
                    isServerConnected = if (succeeded && cur.serverBaseUrl.isNotBlank() && cur.hasStoredToken) {
                        true
                    } else {
                        cur.isServerConnected
                    },
                    syncStatusMessage = formattedMsg,
                    statusBanner = when {
                        !succeeded && !silent -> "Sync failed: $formattedMsg"
                        else -> cur.statusBanner
                    },
                )
            }
        }
    }

    fun forceBootstrapResync() {
        val trigger = syncTrigger
        if (trigger == null) {
            _uiState.update {
                it.copy(
                    syncStatusMessage = "Sync unavailable on this platform",
                    statusBanner = "Sync unavailable on this platform",
                )
            }
            return
        }
        val state = _uiState.value
        if (state.syncInProgress) return
        if (state.serverBaseUrl.isNotBlank()) {
            endpointProvider?.setBaseUrl(state.serverBaseUrl.trim())
        }
        if (state.apiTokenInput.isNotBlank()) {
            tokenStore?.setApiToken(state.apiTokenInput.trim())
        }
        val hasToken = !tokenStore?.getApiToken().isNullOrBlank()
        _uiState.update {
            it.copy(
                serverBaseUrl = state.serverBaseUrl.trim(),
                apiTokenInput = "",
                hasStoredToken = hasToken,
                syncInProgress = true,
                syncStatusMessage = "Resetting cursor & resyncing...",
            )
        }
        scope.launch {
            userSettingsRepository?.resetSyncCursorForBootstrap()
            val result = trigger.runSyncNow()
            lastAutoSyncAtUtc = clockUtcMs()
            refreshLocalDbSize()
            _uiState.update { cur ->
                val succeeded = result.isSuccess
                val formattedMsg = result.fold(
                    onSuccess = { msg -> normalizeSyncSuccessMessage(msg) },
                    onFailure = { err -> err.message ?: "Resync failed" },
                )
                cur.copy(
                    syncInProgress = false,
                    healthCheckOk = if (succeeded) true else false,
                    isServerConnected = if (succeeded && cur.serverBaseUrl.isNotBlank() && cur.hasStoredToken) {
                        true
                    } else {
                        cur.isServerConnected
                    },
                    syncStatusMessage = formattedMsg,
                    statusBanner = if (!succeeded) "Resync failed: $formattedMsg" else "Resync complete",
                )
            }
        }
    }

    private fun normalizeSyncSuccessMessage(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed == "Synced · pushed 0, pulled 0") "Up to date" else trimmed
    }

    // --- Safe Local Cache Clear ---

    fun clearCache() {
        if (_uiState.value.clearCacheInProgress) return
        _uiState.update { it.copy(clearCacheInProgress = true) }
        scope.launch {
            val count = runCatching {
                userSettingsRepository?.clearSyncedLocalCache() ?: 0
            }.getOrDefault(0)
            refreshLocalDbSize()
            val msg = if (count > 0) {
                "Cleared $count cached items (server untouched)"
            } else {
                "Local cache already clean"
            }
            _uiState.update {
                it.copy(
                    clearCacheInProgress = false,
                    statusBanner = msg,
                )
            }
        }
    }

    // --- Server Controls ---

    fun setServerRefreshIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(1, 300)
        updateLocalPrefs { it.copy(serverRefreshIntervalSeconds = clamped) }
        persistAppSettings { it.copy(serverRefreshIntervalSeconds = clamped) }
    }

    fun refreshServerHealth(silent: Boolean = false) {
        if (isHealthPollInFlight) return
        isHealthPollInFlight = true
        if (!silent) {
            _uiState.update { it.copy(serverHealthLoading = true, serverHealthError = null) }
        }
        scope.launch {
            try {
                val res = serverControlBridge.fetchServerHealth()
                res.fold(
                    onSuccess = { report ->
                        _uiState.update { cur ->
                            cur.copy(
                                serverHealthReport = report,
                                serverHealthLoading = if (silent) cur.serverHealthLoading else false,
                                serverHealthError = null,
                                isServerConnected = true,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update { cur ->
                            cur.copy(
                                serverHealthLoading = if (silent) cur.serverHealthLoading else false,
                                serverHealthError = err.message ?: "Failed to load server health",
                            )
                        }
                    },
                )
            } finally {
                isHealthPollInFlight = false
            }
        }
    }

    fun setServerFanSpeed(level: String) {
        if (_uiState.value.serverControlBusy) return
        _uiState.update { it.copy(serverControlBusy = true, serverControlMessage = null) }
        scope.launch {
            val res = serverControlBridge.setFanSpeed(level)
            res.fold(
                onSuccess = { resp ->
                    val appliedMode = resp.fanMode ?: resp.level ?: level
                    val msg = resp.message ?: "Fan speed set to $appliedMode"
                    _uiState.update { cur ->
                        cur.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                            serverHealthReport = cur.serverHealthReport?.copy(currentFanMode = appliedMode),
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to set fan speed"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
            )
        }
    }

    fun controlServerService(unit: String, action: String) {
        if (_uiState.value.serverControlBusy) return
        _uiState.update { it.copy(serverControlBusy = true, serverControlMessage = null) }
        scope.launch {
            val res = serverControlBridge.controlService(unit, action)
            res.fold(
                onSuccess = { resp ->
                    val msg = resp.message ?: "Service $unit: $action completed"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                    refreshServerHealth()
                },
                onFailure = { err ->
                    val msg = err.message ?: "Service action failed"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
            )
        }
    }

    fun restartTuduServer(confirmation: String) {
        if (_uiState.value.serverControlBusy) return
        _uiState.update { it.copy(serverControlBusy = true, serverControlMessage = null) }
        scope.launch {
            val res = serverControlBridge.restartTudu(confirmation)
            res.fold(
                onSuccess = { resp ->
                    val msg = resp.message ?: "Tudu server restart scheduled"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Restart failed"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
            )
        }
    }

    fun rebootHostServer(confirmation: String) {
        if (_uiState.value.serverControlBusy) return
        _uiState.update { it.copy(serverControlBusy = true, serverControlMessage = null) }
        scope.launch {
            val res = serverControlBridge.rebootServer(confirmation)
            res.fold(
                onSuccess = { resp ->
                    val msg = resp.message ?: "Server reboot scheduled"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Reboot failed"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
            )
        }
    }

    fun shutdownHostServer(confirmation: String) {
        if (_uiState.value.serverControlBusy) return
        _uiState.update { it.copy(serverControlBusy = true, serverControlMessage = null) }
        scope.launch {
            val res = serverControlBridge.shutdownServer(confirmation)
            res.fold(
                onSuccess = { resp ->
                    val msg = resp.message ?: "Server shutdown scheduled"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Shutdown failed"
                    _uiState.update {
                        it.copy(
                            serverControlBusy = false,
                            serverControlMessage = msg,
                            statusBanner = msg,
                        )
                    }
                },
            )
        }
    }

    // --- Backup & Restore (JSON Snapshot) ---

    fun exportWorkspaceSnapshotJson() {
        if (_uiState.value.snapshotInProgress) return
        _uiState.update { it.copy(snapshotInProgress = true, snapshotStatusMessage = "Preparing JSON snapshot...") }
        scope.launch {
            val now = clockUtcMs()
            val serverJson = healthClientFactory()?.let { client ->
                try {
                    client.exportWorkspaceSnapshot().getOrNull()
                } finally {
                    client.close()
                }
            }
            val payloadJson = serverJson
                ?: userSettingsRepository?.exportLocalWorkspaceSnapshotJson(now)
                ?: """{"schema_version":1,"exported_at_utc":$now}"""

            val exportResult = workspaceSnapshotBridge.exportFile(
                suggestedFileName = "tudu-workspace-snapshot.json",
                mimeType = "application/json",
                content = payloadJson,
            )
            if (exportResult == null) {
                _uiState.update { it.copy(snapshotInProgress = false, snapshotStatusMessage = null) }
                return@launch
            }
            val msg = exportResult.fold(
                onSuccess = { savedMsg -> savedMsg },
                onFailure = { err -> err.message ?: "Export failed" },
            )
            _uiState.update {
                it.copy(
                    snapshotInProgress = false,
                    snapshotStatusMessage = msg,
                    statusBanner = msg,
                )
            }
        }
    }

    fun importWorkspaceSnapshotJson() {
        if (_uiState.value.snapshotInProgress) return
        _uiState.update { it.copy(snapshotInProgress = true, snapshotStatusMessage = "Select .json backup...") }
        scope.launch {
            val picked = workspaceSnapshotBridge.pickSnapshotJson()
            if (picked == null) {
                _uiState.update { it.copy(snapshotInProgress = false, snapshotStatusMessage = null) }
                return@launch
            }
            val rawJson = picked.getOrElse { err ->
                val msg = err.message ?: "Failed to read backup file"
                _uiState.update {
                    it.copy(snapshotInProgress = false, snapshotStatusMessage = msg, statusBanner = msg)
                }
                return@launch
            }
            if (rawJson.isBlank()) {
                _uiState.update {
                    it.copy(snapshotInProgress = false, snapshotStatusMessage = "Selected JSON file is empty")
                }
                return@launch
            }

            // Try server import first when online, always restore locally as well so UI updates immediately
            val serverImported = healthClientFactory()?.let { client ->
                try {
                    client.importWorkspaceSnapshot(rawJson).getOrNull()
                } finally {
                    client.close()
                }
            }

            val localResult = runCatching {
                userSettingsRepository?.importLocalWorkspaceSnapshotJson(rawJson, clockUtcMs()) ?: 0
            }

            if (serverImported != null && serverImported.ok) {
                syncTrigger?.requestImmediateSync()
            }

            refreshLocalDbSize()
            val msg = localResult.fold(
                onSuccess = { count ->
                    if (serverImported != null && serverImported.ok) {
                        val serverTotal = serverImported.importedCounts.values.sum()
                        "Restored $serverTotal items to server & device"
                    } else {
                        "Restored $count items locally"
                    }
                },
                onFailure = { err -> err.message ?: "Invalid workspace JSON snapshot" },
            )
            _uiState.update {
                it.copy(
                    snapshotInProgress = false,
                    snapshotStatusMessage = msg,
                    statusBanner = msg,
                )
            }
        }
    }

    // --- Danger Zone ---

    fun clearCompletedAndArchive(syncTombstonesToServer: Boolean = false) {
        scope.launch {
            val count = runCatching {
                userSettingsRepository?.clearCompletedAndArchive(
                    syncTombstonesToServer = syncTombstonesToServer,
                    nowUtc = clockUtcMs(),
                ) ?: 0
            }.getOrDefault(0)
            refreshLocalDbSize()
            val scopeLabel = if (syncTombstonesToServer) "and synced to labserver" else "on this device"
            val msg = "Cleared $count completed/archived tasks $scopeLabel"
            _uiState.update {
                it.copy(
                    dangerStatusMessage = msg,
                    statusBanner = msg,
                )
            }
        }
    }

    fun resetLocalWorkspaceAndProfile() {
        tokenStore?.clearApiToken()
        val defaults = UserPreferencesSnapshot()
        preferencesStore?.save(defaults)
        onPreferencesApplied(defaults)
        explicitReducedMotionOverride = null

        scope.launch {
            settingsWriteMutex.withLock {
                runCatching { userSettingsRepository?.resetLocalWorkspaceCache() }
            }
            refreshLocalDbSize()
            val msg = "Local workspace & profile reset (labserver untouched)"
            _uiState.update { state ->
                state.copy(
                    displayName = "",
                    workspaceHandle = "",
                    focusRole = "",
                    email = null,
                    avatarDataUri = null,
                    apiTokenInput = "",
                    hasStoredToken = false,
                    isServerConnected = false,
                    serverHealthReport = null,
                    pendingSyncCount = 0,
                    healthCheckOk = null,
                    healthStatusMessage = null,
                    syncStatusMessage = null,
                    defaultReminderPreset = ReminderPreset.OFF,
                    autoOrderByPriority = true,
                    archiveYesterdayAtMidnight = true,
                    logicalDayCutoffHour = Temporal.DEFAULT_CUTOFF_HOUR,
                    baseTags = UserSettingsDocument.DEFAULT_BASE_TAGS,
                    customTags = emptyList(),
                    defaultScheduleMode = ScheduleMode.ROUND_ROBIN,
                    defaultWorkBlockMinutes = 30,
                    defaultBreakMinutes = 10,
                    lateStartSilentThresholdMinutes = 5,
                    lateStartDefaultAction = LateStartDefaultAction.ASK,
                    menuStyle = MenuDensityStyle.GROUPED_CARDS,
                    polarity = ThemePolarity.DARK,
                    highContrast = false,
                    reducedMotion = systemReducedMotion,
                    reducedTransparency = false,
                    glassClarity = GlassClarity.REGULAR,
                    serverRefreshIntervalSeconds = 1,
                    hapticsAndChimes = true,
                    dockBadgeCounts = true,
                    ignoreKeywords = emptyList(),
                    paymentInstruments = emptyList(),
                    dangerStatusMessage = msg,
                    statusBanner = msg,
                )
            }
        }
    }

    // --- Preferences (17) ---

    fun setDefaultReminderPreset(preset: ReminderPreset) {
        _uiState.update { it.copy(defaultReminderPreset = preset) }
        persistPreferences { it.copy(defaultReminderPreset = preset.wireValue) }
    }

    fun setAutoOrderByPriority(enabled: Boolean) {
        _uiState.update { it.copy(autoOrderByPriority = enabled) }
        persistPreferences { it.copy(autoOrderByPriority = enabled) }
    }

    fun setArchiveYesterdayAtMidnight(enabled: Boolean) {
        _uiState.update { it.copy(archiveYesterdayAtMidnight = enabled) }
        persistPreferences { it.copy(archiveYesterdayAtMidnight = enabled) }
    }

    fun setLogicalDayCutoffHour(hour: Int) {
        val clamped = hour.coerceIn(0, 12)
        updateLocalPrefs { it.copy(logicalDayCutoffHour = clamped) }
        persistPreferences { it.copy(logicalDayCutoffHour = clamped) }
    }

    fun addBaseTag(tag: String) {
        val clean = tag.trim()
        if (clean.isEmpty()) return
        val current = _uiState.value.baseTags
        if (current.any { it.equals(clean, ignoreCase = true) }) return
        val updated = current + clean
        _uiState.update { it.copy(baseTags = updated) }
        val repo = userSettingsRepository ?: return
        scope.launch { settingsWriteMutex.withLock { repo.updateTags(clockUtcMs(), baseTags = updated) } }
    }

    fun removeBaseTag(tag: String) {
        val updated = _uiState.value.baseTags.filterNot { it.equals(tag, ignoreCase = true) }
        _uiState.update { it.copy(baseTags = updated) }
        val repo = userSettingsRepository ?: return
        scope.launch { settingsWriteMutex.withLock { repo.updateTags(clockUtcMs(), baseTags = updated) } }
    }

    fun setDefaultSegmentationMode(mode: ScheduleMode) {
        _uiState.update { it.copy(defaultScheduleMode = mode) }
        persistPreferences { it.copy(defaultScheduleMode = mode.name) }
    }

    fun setDefaultWorkBlockMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(10, 120)
        _uiState.update { it.copy(defaultWorkBlockMinutes = clamped) }
        persistPreferences { it.copy(defaultWorkBlockMinutes = clamped) }
    }

    fun setDefaultBreakIntervalMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 30)
        updateLocalPrefs { it.copy(defaultBreakMinutes = clamped) }
        persistPreferences { it.copy(defaultBreakMinutes = clamped) }
    }

    fun setLateStartThreshold(minutes: Int) {
        val clamped = minutes.coerceIn(0, 30)
        updateLocalPrefs { it.copy(lateStartSilentThresholdMinutes = clamped) }
        persistPreferences { it.copy(lateStartSilentThresholdMinutes = clamped) }
    }

    fun setLateStartDefaultAction(action: LateStartDefaultAction) {
        updateLocalPrefs { it.copy(lateStartDefaultAction = action) }
        persistPreferences { it.copy(lateStartDefaultAction = action.wireValue) }
    }

    // --- App Settings (18) ---

    fun setMenuStyle(style: MenuDensityStyle) {
        _uiState.update { it.copy(menuStyle = style) }
        persistAppSettings { it.copy(menuStyle = style.toWireValue()) }
    }

    fun setPolarity(polarity: ThemePolarity) {
        updateLocalPrefs { it.copy(polarity = polarity) }
        persistAppSettings { it.copy(themePolarityWire = polarity.name) }
    }

    fun setHighContrast(enabled: Boolean) {
        updateLocalPrefs { it.copy(highContrast = enabled) }
        persistAppSettings { it.copy(highContrast = enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        explicitReducedMotionOverride = enabled
        updateLocalPrefs { it.copy(reducedMotion = enabled) }
        persistAppSettings { it.copy(reducedMotionOverride = enabled) }
    }

    fun setReducedTransparency(enabled: Boolean) {
        updateLocalPrefs { it.copy(reducedTransparency = enabled) }
        persistAppSettings { it.copy(reducedTransparency = enabled) }
    }

    fun setGlassClarity(clarity: GlassClarity) {
        updateLocalPrefs { it.copy(glassClarity = clarity) }
        persistAppSettings { it.copy(glassClarity = clarity.name) }
    }

    fun setHapticsAndChimes(enabled: Boolean) {
        _uiState.update { it.copy(hapticsAndChimes = enabled) }
        persistAppSettings { it.copy(hapticsEnabled = enabled) }
    }

    fun setDockBadgeCounts(enabled: Boolean) {
        _uiState.update { it.copy(dockBadgeCounts = enabled) }
        persistAppSettings { it.copy(dockBadgeCounts = enabled) }
    }

    // --- OS Permissions ---

    fun refreshPermissions() {
        val status = permissionsBridge?.getStatus()
        val redacted = ingestSource?.getRedactedCount()
            ?: preferencesStore?.load()?.redactedNotificationCount
        _uiState.update { state ->
            state.copy(
                permissions = status ?: state.permissions,
                redactedNotificationCount = redacted ?: state.redactedNotificationCount,
            )
        }
    }

    fun requestNotificationsPermission() {
        permissionsBridge?.requestOrOpenNotifications()
        refreshPermissions()
    }

    fun openExactAlarmSettings() {
        permissionsBridge?.openExactAlarmSettings()
        refreshPermissions()
    }

    fun openBatteryOptimizationSettings() {
        permissionsBridge?.openBatteryOptimizationSettings()
        refreshPermissions()
    }

    fun openNotificationAccessSettings() {
        permissionsBridge?.openNotificationAccessSettings()
        refreshPermissions()
    }

    fun openAppInfoSettings() {
        permissionsBridge?.openAppInfoSettings()
        refreshPermissions()
    }

    // --- Spend Settings & Notification Capture Bridges ---

    fun addIgnoreKeyword(keyword: String) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.ignoreKeywords.any { it.equals(clean, ignoreCase = true) }) return
        val updated = _uiState.value.ignoreKeywords + clean
        updateLocalPrefs { it.copy(ignoreKeywords = updated) }
        persistPreferences { it.copy(ignoreKeywords = updated) }
    }

    fun removeIgnoreKeyword(keyword: String) {
        val updated = _uiState.value.ignoreKeywords.filterNot { it == keyword }
        updateLocalPrefs { it.copy(ignoreKeywords = updated) }
        persistPreferences { it.copy(ignoreKeywords = updated) }
    }

    fun addPaymentInstrument(label: String, last4: String, kind: String) {
        val cleanLabel = label.trim()
        val cleanLast4 = last4.filter { it.isDigit() }.takeLast(4)
        if (cleanLabel.isEmpty() || cleanLast4.length != 4) return
        val newEntry = PaymentInstrumentConfig(
            id = UuidV7.generate(clockUtcMs()),
            label = cleanLabel,
            last4 = cleanLast4,
            kind = PaymentInstrumentConfig.normalizeKind(kind),
        )
        updateLocalPrefs { it.copy(paymentInstruments = it.paymentInstruments + newEntry) }
    }

    fun removePaymentInstrument(id: String) {
        updateLocalPrefs { state ->
            state.copy(paymentInstruments = state.paymentInstruments.filterNot { it.id == id })
        }
    }

    fun importCibcCsv() {
        val picker = csvFilePicker
        val repo = spendRepository
        if (picker == null || repo == null) {
            _uiState.update { it.copy(csvImportStatus = "CSV import unavailable on this platform") }
            return
        }
        if (_uiState.value.csvImportInProgress) return
        _uiState.update { it.copy(csvImportInProgress = true, csvImportStatus = "Select CIBC CSV export...") }
        scope.launch {
            val picked = try {
                picker.pickCsvText()
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (picked == null) {
                _uiState.update { it.copy(csvImportInProgress = false, csvImportStatus = null) }
                return@launch
            }
            val csvText = picked.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        csvImportInProgress = false,
                        csvImportStatus = err.message ?: "Failed to read selected CSV file",
                    )
                }
                return@launch
            }
            if (csvText.isBlank()) {
                _uiState.update {
                    it.copy(csvImportInProgress = false, csvImportStatus = "Selected CSV file is empty")
                }
                return@launch
            }
            _uiState.update { it.copy(csvImportStatus = "Importing CIBC CSV...") }
            val result = repo.importCibcCsv(csvText = csvText, tzIana = tzIanaProvider())
            _uiState.update { state ->
                state.copy(
                    csvImportInProgress = false,
                    csvImportStatus = result.fold(
                        onSuccess = { resp ->
                            "Imported: ${resp.matchedCount} matched, ${resp.createdPendingCount} pending, ${resp.refundCount} refunds"
                        },
                        onFailure = { err ->
                            err.message ?: "CSV import failed (server offline or unreachable)"
                        },
                    ),
                )
            }
        }
    }

    fun openRawNotificationLog() {
        _uiState.update { it.copy(showRawLogSheet = true) }
        refreshRawNotificationLog()
    }

    fun closeRawNotificationLog() {
        _uiState.update { it.copy(showRawLogSheet = false) }
    }

    fun refreshRawNotificationLog() {
        val repo = spendRepository
        if (repo == null) {
            _uiState.update { it.copy(rawLogLoading = false, rawLogEntries = emptyList()) }
            return
        }
        _uiState.update { it.copy(rawLogLoading = true) }
        scope.launch {
            val entries = runCatching { repo.loadRawNotificationLog(limit = 100) }
                .getOrDefault(emptyList())
            _uiState.update { it.copy(rawLogLoading = false, rawLogEntries = entries) }
        }
    }

    fun flushNotificationOutbox() {
        ingestSource?.triggerFlush()
        if (_uiState.value.showRawLogSheet) {
            refreshRawNotificationLog()
        }
    }

    fun resetRedactedNotificationCount() {
        ingestSource?.resetRedactedCount()
        val existing = preferencesStore?.load()
        if (existing != null && existing.redactedNotificationCount != 0) {
            preferencesStore.save(existing.copy(redactedNotificationCount = 0))
        }
        _uiState.update { it.copy(redactedNotificationCount = 0) }
    }

    // --- Persistence Helpers ---

    private fun updateLocalPrefs(transform: (MenuUiState) -> MenuUiState) {
        val next = transform(_uiState.value)
        _uiState.value = next
        val existing = preferencesStore?.load() ?: UserPreferencesSnapshot()
        val snapshot = existing.copy(
            themePolarityWire = next.polarity.name,
            highContrast = next.highContrast,
            reducedMotionOverride = explicitReducedMotionOverride,
            reducedTransparency = next.reducedTransparency,
            glassClarity = next.glassClarity.name,
            serverRefreshIntervalSeconds = next.serverRefreshIntervalSeconds.coerceIn(1, 300),
            logicalDayCutoffHour = next.logicalDayCutoffHour,
            lateStartSilentThresholdMinutes = next.lateStartSilentThresholdMinutes,
            lateStartDefaultAction = next.lateStartDefaultAction,
            defaultBreakMinutes = next.defaultBreakMinutes,
            ignoreKeywords = next.ignoreKeywords,
            paymentInstrumentsJson = PaymentInstrumentConfig.encodeList(next.paymentInstruments),
        )
        preferencesStore?.save(snapshot)
        onPreferencesApplied(snapshot)
    }

    private fun persistPreferences(
        transform: (com.hyder.tudu.shared.TaskFocusPreferences) -> com.hyder.tudu.shared.TaskFocusPreferences,
    ) {
        val repo = userSettingsRepository ?: return
        scope.launch {
            settingsWriteMutex.withLock {
                repo.updatePreferences(clockUtcMs(), transform)
            }
        }
    }

    private fun persistAppSettings(
        transform: (com.hyder.tudu.shared.AppUiSettings) -> com.hyder.tudu.shared.AppUiSettings,
    ) {
        val repo = userSettingsRepository ?: return
        scope.launch {
            settingsWriteMutex.withLock {
                repo.updateAppSettings(clockUtcMs(), transform)
            }
        }
    }

    private fun parseThemePolarity(raw: String): ThemePolarity = when (raw.trim().uppercase()) {
        "LIGHT" -> ThemePolarity.LIGHT
        "SYSTEM" -> ThemePolarity.SYSTEM
        else -> ThemePolarity.DARK
    }

    private fun parseScheduleMode(raw: String): ScheduleMode = when (raw.trim().uppercase()) {
        "FOCUS", "CONSECUTIVE" -> ScheduleMode.FOCUS
        else -> ScheduleMode.ROUND_ROBIN
    }

    private fun parseGlassClarity(raw: String?): GlassClarity = when (raw?.trim()?.uppercase()) {
        "TINTED" -> GlassClarity.TINTED
        "SOLID" -> GlassClarity.SOLID
        else -> GlassClarity.REGULAR
    }
}
