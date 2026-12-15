package com.hyder.tudu.feature.settings

import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val polarity: ThemePolarity = ThemePolarity.DARK,
    val highContrast: Boolean = false,
    val reducedMotion: Boolean = false,
    val reducedTransparency: Boolean = false,
    val logicalDayCutoffHour: Int = 4,
    val lateStartSilentThresholdMinutes: Int = 5,
    val lateStartDefaultAction: LateStartDefaultAction = LateStartDefaultAction.ASK,
    val defaultBreakMinutes: Int = 10,
    val serverBaseUrl: String = "",
    val apiTokenInput: String = "",
    val hasStoredToken: Boolean = false,
    val healthCheckInProgress: Boolean = false,
    val healthStatusMessage: String? = null,
    val healthCheckOk: Boolean? = null,
    val syncInProgress: Boolean = false,
    val syncStatusMessage: String? = null,
    val permissions: OsPermissionsStatus = OsPermissionsStatus(),
)

class SettingsViewModel(
    private val preferencesStore: AppPreferencesStore?,
    private val tokenStore: SecureTokenStore?,
    private val endpointProvider: MutableServerEndpointProvider?,
    private val permissionsBridge: PlatformPermissionsBridge?,
    private val syncTrigger: SyncTrigger?,
    private val healthClientFactory: () -> TuduSyncApiClient?,
    private val scope: CoroutineScope,
    systemReducedMotion: Boolean = false,
    private val onPreferencesApplied: (UserPreferencesSnapshot) -> Unit = {},
) {
    private var explicitReducedMotionOverride: Boolean? = preferencesStore?.load()?.reducedMotionOverride

    private val _uiState = MutableStateFlow(loadInitialState(systemReducedMotion))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private fun loadInitialState(systemReducedMotion: Boolean): SettingsUiState {
        val prefs = preferencesStore?.load() ?: UserPreferencesSnapshot()
        val polarity = when (prefs.themePolarityWire.uppercase()) {
            "LIGHT" -> ThemePolarity.LIGHT
            "SYSTEM" -> ThemePolarity.SYSTEM
            else -> ThemePolarity.DARK
        }
        val storedUrl = endpointProvider?.getBaseUrl().orEmpty()
        val storedToken = tokenStore?.getApiToken()
        return SettingsUiState(
            polarity = polarity,
            highContrast = prefs.highContrast,
            reducedMotion = prefs.reducedMotionOverride ?: systemReducedMotion,
            reducedTransparency = prefs.reducedTransparency,
            logicalDayCutoffHour = prefs.logicalDayCutoffHour,
            lateStartSilentThresholdMinutes = prefs.lateStartSilentThresholdMinutes,
            lateStartDefaultAction = prefs.lateStartDefaultAction,
            defaultBreakMinutes = prefs.defaultBreakMinutes,
            serverBaseUrl = storedUrl,
            apiTokenInput = "",
            hasStoredToken = !storedToken.isNullOrBlank(),
            permissions = permissionsBridge?.getStatus() ?: OsPermissionsStatus(),
        )
    }

    fun refreshPermissions() {
        val status = permissionsBridge?.getStatus() ?: return
        _uiState.update { it.copy(permissions = status) }
    }

    fun setPolarity(polarity: ThemePolarity) {
        updateAndPersist { it.copy(polarity = polarity) }
    }

    fun setHighContrast(enabled: Boolean) {
        updateAndPersist { it.copy(highContrast = enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        explicitReducedMotionOverride = enabled
        updateAndPersist { it.copy(reducedMotion = enabled) }
    }

    fun setReducedTransparency(enabled: Boolean) {
        updateAndPersist { it.copy(reducedTransparency = enabled) }
    }

    fun setLogicalDayCutoffHour(hour: Int) {
        updateAndPersist { it.copy(logicalDayCutoffHour = hour.coerceIn(0, 12)) }
    }

    fun setLateStartThreshold(minutes: Int) {
        updateAndPersist { it.copy(lateStartSilentThresholdMinutes = minutes.coerceIn(0, 30)) }
    }

    fun setLateStartDefaultAction(action: LateStartDefaultAction) {
        updateAndPersist { it.copy(lateStartDefaultAction = action) }
    }

    fun setDefaultBreakMinutes(minutes: Int) {
        updateAndPersist { it.copy(defaultBreakMinutes = minutes.coerceIn(1, 30)) }
    }

    fun onServerBaseUrlInput(url: String) {
        _uiState.update { it.copy(serverBaseUrl = url) }
    }

    fun onApiTokenInput(token: String) {
        _uiState.update { it.copy(apiTokenInput = token) }
    }

    fun saveServerCredentials() {
        val state = _uiState.value
        endpointProvider?.setBaseUrl(state.serverBaseUrl.trim())
        val trimmedToken = state.apiTokenInput.trim()
        if (trimmedToken.isNotEmpty()) {
            tokenStore?.setApiToken(trimmedToken)
        }
        val hasToken = !tokenStore?.getApiToken().isNullOrBlank()
        _uiState.update {
            it.copy(
                apiTokenInput = "",
                hasStoredToken = hasToken,
                healthStatusMessage = "Credentials saved to Keystore",
                healthCheckOk = null,
            )
        }
    }

    fun clearStoredToken() {
        tokenStore?.clearApiToken()
        _uiState.update {
            it.copy(
                apiTokenInput = "",
                hasStoredToken = false,
                healthStatusMessage = "Bearer token cleared",
                healthCheckOk = null,
            )
        }
    }

    fun testServerHealth() {
        // Persist any unsaved URL/token input first so the test uses current fields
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
                        healthStatusMessage = "Sync client unavailable on this platform",
                    )
                }
                return@launch
            }
            try {
                val res = client.health()
                _uiState.update {
                    it.copy(
                        healthCheckInProgress = false,
                        healthCheckOk = res.ok,
                        healthStatusMessage = if (res.ok) "Connected · Tudu Server v${res.version}" else "Server reported ok=false",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        healthCheckInProgress = false,
                        healthCheckOk = false,
                        healthStatusMessage = e.message ?: "Connection failed",
                    )
                }
            } finally {
                client.close()
            }
        }
    }

    fun triggerManualSync() {
        val trigger = syncTrigger
        if (trigger == null) {
            _uiState.update { it.copy(syncStatusMessage = "Sync unavailable on this platform") }
            return
        }
        _uiState.update { it.copy(syncInProgress = true, syncStatusMessage = "Syncing with labserver...") }
        scope.launch {
            val result = trigger.runSyncNow()
            _uiState.update {
                it.copy(
                    syncInProgress = false,
                    syncStatusMessage = result.fold(
                        onSuccess = { msg -> msg },
                        onFailure = { err -> err.message ?: "Sync failed" },
                    ),
                )
            }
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

    private fun updateAndPersist(transform: (SettingsUiState) -> SettingsUiState) {
        val next = transform(_uiState.value)
        _uiState.value = next
        val existing = preferencesStore?.load() ?: UserPreferencesSnapshot()
        val snapshot = existing.copy(
            themePolarityWire = next.polarity.name,
            highContrast = next.highContrast,
            reducedMotionOverride = explicitReducedMotionOverride,
            reducedTransparency = next.reducedTransparency,
            logicalDayCutoffHour = next.logicalDayCutoffHour,
            lateStartSilentThresholdMinutes = next.lateStartSilentThresholdMinutes,
            lateStartDefaultAction = next.lateStartDefaultAction,
            defaultBreakMinutes = next.defaultBreakMinutes,
        )
        preferencesStore?.save(snapshot)
        onPreferencesApplied(snapshot)
    }
}
