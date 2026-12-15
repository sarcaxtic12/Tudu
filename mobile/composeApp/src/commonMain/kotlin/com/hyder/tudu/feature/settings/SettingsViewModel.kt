package com.hyder.tudu.feature.settings

import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.data.RawCaptureLogEntry
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.feature.spend.formatMinorAsInputString
import com.hyder.tudu.feature.spend.parseCadToMinor
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.CsvFilePickerBridge
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.OsPermissionsStatus
import com.hyder.tudu.shared.PlatformPermissionsBridge
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@Serializable
data class PaymentInstrumentConfig(
    val id: String,
    val label: String,
    val last4: String,
    val kind: String, // "DEBIT_INTERAC" | "VISA_DEBIT" | "CREDIT_CARD"
) {
    val kindDisplayLabel: String
        get() = when (kind.uppercase()) {
            KIND_DEBIT_INTERAC -> "Debit Interac"
            KIND_VISA_DEBIT -> "Visa Debit"
            KIND_CREDIT_CARD -> "Credit Card"
            else -> kind
        }

    companion object {
        const val KIND_DEBIT_INTERAC = "DEBIT_INTERAC"
        const val KIND_VISA_DEBIT = "VISA_DEBIT"
        const val KIND_CREDIT_CARD = "CREDIT_CARD"

        val VALID_KINDS: List<String> = listOf(
            KIND_DEBIT_INTERAC,
            KIND_VISA_DEBIT,
            KIND_CREDIT_CARD,
        )

        private val json = Json { ignoreUnknownKeys = true }
        private val listSerializer = ListSerializer(serializer())

        fun parseList(rawJson: String?): List<PaymentInstrumentConfig> {
            if (rawJson.isNullOrBlank()) return emptyList()
            return runCatching {
                json.decodeFromString(listSerializer, rawJson)
            }.getOrDefault(emptyList())
        }

        fun encodeList(items: List<PaymentInstrumentConfig>): String =
            json.encodeToString(listSerializer, items)

        fun normalizeKind(raw: String): String = when (raw.trim().uppercase()) {
            KIND_DEBIT_INTERAC -> KIND_DEBIT_INTERAC
            KIND_VISA_DEBIT -> KIND_VISA_DEBIT
            KIND_CREDIT_CARD -> KIND_CREDIT_CARD
            else -> KIND_DEBIT_INTERAC
        }
    }
}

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
    val defaultActiveDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    val defaultBudgetModeWire: String = "MONTHLY",
    val largePurchaseThresholdInput: String = "150.00",
    val largePurchaseThresholdStatus: String? = null,
    val ignoreKeywords: List<String> = emptyList(),
    val paymentInstruments: List<PaymentInstrumentConfig> = emptyList(),
    val redactedNotificationCount: Int = 0,
    val csvImportInProgress: Boolean = false,
    val csvImportStatus: String? = null,
    val showRawLogSheet: Boolean = false,
    val rawLogLoading: Boolean = false,
    val rawLogEntries: List<RawCaptureLogEntry> = emptyList(),
)

@OptIn(ExperimentalTime::class)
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
    private val spendRepository: SpendRepository? = null,
    private val ingestSource: TransactionIngestSource? = null,
    private val csvFilePicker: CsvFilePickerBridge? = null,
    private val tzIanaProvider: () -> String = { Temporal.DEFAULT_TZ_IANA },
) {
    private var explicitReducedMotionOverride: Boolean? = preferencesStore?.load()?.reducedMotionOverride
    private var savedLargePurchaseThresholdMinor: Long =
        preferencesStore?.load()?.largePurchaseThresholdMinor ?: 15_000L

    private val _uiState = MutableStateFlow(loadInitialState(systemReducedMotion))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private fun loadInitialState(systemReducedMotion: Boolean): SettingsUiState {
        val prefs = preferencesStore?.load() ?: UserPreferencesSnapshot()
        savedLargePurchaseThresholdMinor = prefs.largePurchaseThresholdMinor
        val polarity = when (prefs.themePolarityWire.uppercase()) {
            "LIGHT" -> ThemePolarity.LIGHT
            "SYSTEM" -> ThemePolarity.SYSTEM
            else -> ThemePolarity.DARK
        }
        val storedUrl = endpointProvider?.getBaseUrl().orEmpty()
        val storedToken = tokenStore?.getApiToken()
        val redacted = ingestSource?.getRedactedCount() ?: prefs.redactedNotificationCount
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
            defaultActiveDaysMask = if (prefs.defaultActiveDaysMask == 0) {
                Temporal.ACTIVE_DAYS_MON_FRI
            } else {
                prefs.defaultActiveDaysMask
            },
            defaultBudgetModeWire = normalizeBudgetMode(prefs.defaultBudgetModeWire),
            largePurchaseThresholdInput = formatMinorAsInputString(prefs.largePurchaseThresholdMinor),
            ignoreKeywords = prefs.ignoreKeywords,
            paymentInstruments = PaymentInstrumentConfig.parseList(prefs.paymentInstrumentsJson),
            redactedNotificationCount = redacted,
        )
    }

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

    /**
     * Toggles a single day bit (`1 shl dayOfWeekIndex`, where `0 = Sun .. 6 = Sat`)
     * in [SettingsUiState.defaultActiveDaysMask], ensuring at least 1 day remains active.
     */
    fun toggleDefaultActiveDay(dayBit: Int) {
        val bit = dayBit and Temporal.ACTIVE_DAYS_ALL
        if (bit == 0) return
        val candidate = _uiState.value.defaultActiveDaysMask xor bit
        if (candidate == 0) return
        updateAndPersist { it.copy(defaultActiveDaysMask = candidate) }
    }

    fun setDefaultBudgetMode(modeWire: String) {
        val normalized = normalizeBudgetMode(modeWire)
        updateAndPersist { it.copy(defaultBudgetModeWire = normalized) }
    }

    fun onLargePurchaseThresholdInput(cadInput: String) {
        _uiState.update {
            it.copy(
                largePurchaseThresholdInput = cadInput,
                largePurchaseThresholdStatus = null,
            )
        }
    }

    fun setLargePurchaseThreshold(cadInput: String) {
        val parsed = parseCadToMinor(cadInput)
        if (parsed == null || parsed <= 0L) {
            _uiState.update {
                it.copy(
                    largePurchaseThresholdInput = cadInput,
                    largePurchaseThresholdStatus = "Enter a valid positive CAD amount",
                )
            }
            return
        }
        savedLargePurchaseThresholdMinor = parsed
        val formatted = formatMinorAsInputString(parsed)
        updateAndPersist {
            it.copy(
                largePurchaseThresholdInput = formatted,
                largePurchaseThresholdStatus = "Saved threshold: \$$formatted CAD",
            )
        }
    }

    fun addIgnoreKeyword(keyword: String) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.ignoreKeywords.any { it.equals(clean, ignoreCase = true) }) return
        updateAndPersist { it.copy(ignoreKeywords = it.ignoreKeywords + clean) }
    }

    fun removeIgnoreKeyword(keyword: String) {
        updateAndPersist { state ->
            state.copy(ignoreKeywords = state.ignoreKeywords.filterNot { it == keyword })
        }
    }

    fun addPaymentInstrument(label: String, last4: String, kind: String) {
        val cleanLabel = label.trim()
        val cleanLast4 = last4.filter { it.isDigit() }.takeLast(4)
        if (cleanLabel.isEmpty() || cleanLast4.length != 4) return
        val normalizedKind = PaymentInstrumentConfig.normalizeKind(kind)
        val newEntry = PaymentInstrumentConfig(
            id = UuidV7.generate(Clock.System.now().toEpochMilliseconds()),
            label = cleanLabel,
            last4 = cleanLast4,
            kind = normalizedKind,
        )
        updateAndPersist { it.copy(paymentInstruments = it.paymentInstruments + newEntry) }
    }

    fun removePaymentInstrument(id: String) {
        updateAndPersist { state ->
            state.copy(paymentInstruments = state.paymentInstruments.filterNot { it.id == id })
        }
    }

    fun importCibcCsv() {
        val picker = csvFilePicker
        val repo = spendRepository
        if (picker == null || repo == null) {
            _uiState.update {
                it.copy(csvImportStatus = "CSV import unavailable on this platform")
            }
            return
        }
        if (_uiState.value.csvImportInProgress) return
        _uiState.update {
            it.copy(csvImportInProgress = true, csvImportStatus = "Select CIBC CSV export...")
        }
        scope.launch {
            val picked = try {
                picker.pickCsvText()
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (picked == null) {
                _uiState.update {
                    it.copy(csvImportInProgress = false, csvImportStatus = null)
                }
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
            _uiState.update {
                it.copy(
                    rawLogLoading = false,
                    rawLogEntries = entries,
                )
            }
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

    fun openAppInfoSettings() {
        permissionsBridge?.openAppInfoSettings()
        refreshPermissions()
    }

    private fun normalizeBudgetMode(raw: String): String =
        if (raw.equals("WEEKLY", ignoreCase = true)) "WEEKLY" else "MONTHLY"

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
            defaultActiveDaysMask = next.defaultActiveDaysMask,
            defaultBudgetModeWire = next.defaultBudgetModeWire,
            largePurchaseThresholdMinor = savedLargePurchaseThresholdMinor,
            ignoreKeywords = next.ignoreKeywords,
            paymentInstrumentsJson = PaymentInstrumentConfig.encodeList(next.paymentInstruments),
        )
        preferencesStore?.save(snapshot)
        onPreferencesApplied(snapshot)
    }
}
