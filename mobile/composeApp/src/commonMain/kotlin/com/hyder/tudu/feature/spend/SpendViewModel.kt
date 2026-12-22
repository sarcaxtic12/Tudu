package com.hyder.tudu.feature.spend

import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TransactionMetadata
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.data.local.BudgetAllocationEntity
import com.hyder.tudu.data.local.MonthlyMetricRollupEntity
import com.hyder.tudu.data.local.TransactionEntity
import com.hyder.tudu.data.local.TransactionSplitEntity
import com.hyder.tudu.data.local.UserMerchantRuleEntity
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.BudgetCategorySplitInput
import com.hyder.tudu.shared.BudgetEngine
import com.hyder.tudu.shared.BudgetTransactionInput
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.MoneyFormatter
import com.hyder.tudu.shared.MonthlyBudgetConfig
import com.hyder.tudu.shared.NoOpSpendAlertsBridge
import com.hyder.tudu.shared.NoOpWorkspaceSnapshotBridge
import com.hyder.tudu.shared.SpendAlertsBridge
import com.hyder.tudu.shared.SpendSettingsConfig
import com.hyder.tudu.shared.SpendStatsResult
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.ArchivePageState
import com.hyder.tudu.shared.sync.ArchivePager
import com.hyder.tudu.shared.sync.InboxPairDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

enum class SpendHorizon(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
}

enum class SpendSubTab(val label: String) {
    LEDGER("Ledger"),
    PENDING("Pending"),
    STATS("Stats"),
}

typealias SpendTabMode = SpendSubTab

data class SpendTransactionItem(
    val idBytes: ByteArray,
    val idHex: String,
    val merchantName: String,
    val category: String,
    val source: String,
    val cardLast4: String?,
    val amountMinor: Long,
    val homeAmountMinor: Long,
    val currencyCode: String,
    val entryType: String,
    val txKind: String,
    val status: String,
    val isExcludedLarge: Boolean,
    val logicalDate: String,
    val occurredAtUtc: Long,
    val notes: String?,
    val pairId: String?,
    val mergedFromId: String?,
    val largePurchaseFlagged: Boolean,
    val holdWarning: Boolean,
    val splits: List<TransactionSplitEntity>,
) {
    val isRefundCredit: Boolean
        get() = entryType == "REFUND_CREDIT"

    val isMerged: Boolean
        get() = !pairId.isNullOrBlank() || !mergedFromId.isNullOrBlank()

    val hasSplits: Boolean
        get() = splits.isNotEmpty()

    val sourceLabel: String
        get() = when (source.uppercase()) {
            "CIBC" -> if (!cardLast4.isNullOrBlank()) "CIBC ••$cardLast4" else "CIBC"
            "WALLET", "GOOGLE_WALLET" -> if (!cardLast4.isNullOrBlank()) "Wallet ••$cardLast4" else "Wallet"
            "CSV", "CIBC_CSV" -> "CIBC CSV"
            "MANUAL" -> "Manual"
            else -> source.ifBlank { "Manual" }
        }

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is SpendTransactionItem &&
                idBytes.contentEquals(other.idBytes) &&
                idHex == other.idHex &&
                merchantName == other.merchantName &&
                category == other.category &&
                source == other.source &&
                cardLast4 == other.cardLast4 &&
                amountMinor == other.amountMinor &&
                homeAmountMinor == other.homeAmountMinor &&
                currencyCode == other.currencyCode &&
                entryType == other.entryType &&
                txKind == other.txKind &&
                status == other.status &&
                isExcludedLarge == other.isExcludedLarge &&
                logicalDate == other.logicalDate &&
                occurredAtUtc == other.occurredAtUtc &&
                notes == other.notes &&
                pairId == other.pairId &&
                mergedFromId == other.mergedFromId &&
                largePurchaseFlagged == other.largePurchaseFlagged &&
                holdWarning == other.holdWarning &&
                splits == other.splits
            )

    override fun hashCode(): Int {
        var result = idBytes.contentHashCode()
        result = 31 * result + idHex.hashCode()
        result = 31 * result + merchantName.hashCode()
        result = 31 * result + category.hashCode()
        result = 31 * result + homeAmountMinor.hashCode()
        result = 31 * result + status.hashCode()
        result = 31 * result + isExcludedLarge.hashCode()
        result = 31 * result + splits.hashCode()
        return result
    }
}

data class DailyLedgerGroup(
    val logicalDate: String,
    val displayLabel: String,
    val operatingTotalMinor: Long,
    val items: List<SpendTransactionItem>,
)

data class PendingReviewPairItem(
    val pairId: String,
    val primaryTx: SpendTransactionItem?,
    val secondaryTx: SpendTransactionItem?,
    val primaryId: String,
    val secondaryId: String,
    val matchReason: String,
    val confidenceScore: Double,
    val status: String,
)

data class ArchivedTransactionItem(
    val id: String,
    val merchantName: String,
    val category: String,
    val source: String,
    val homeAmountMinor: Long,
    val currencyCode: String,
    val entryType: String,
    val isExcludedLarge: Boolean,
    val logicalDate: String,
    val notes: String?,
)

data class SpendArchiveState(
    val items: List<ArchivedTransactionItem> = emptyList(),
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
)

data class SpendUiState(
    val tabMode: SpendSubTab = SpendSubTab.LEDGER,
    val horizon: SpendHorizon = SpendHorizon.DAY,
    val selectedMonthKey: String = "2026-12",
    val todayLogicalDate: String = "2026-12-14",
    val activeDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    val activeDayOrdinal: Int = 1,
    val totalActiveDaysInMonth: Int = 22,
    val budgetModeWire: String = "MONTHLY",
    val primaryCurrency: CurrencyCode = CurrencyCode.CAD,
    val spendSettings: SpendSettingsConfig = SpendSettingsConfig(),
    val isSpendSettingsOpen: Boolean = false,
    val virtualRoundUpMinor: Long = 0L,
    val merchantRules: List<UserMerchantRuleEntity> = emptyList(),
    val monthlyBudgetMinor: Long = 0L,
    val initialMonthlyBudgetMinor: Long = 0L,
    val budgetLocked: Boolean = false,
    val safeToSpendMinor: Long = 0L,
    val baseAllocationMinor: Long = 0L,
    val priorRolloverMinor: Long = 0L,
    val todaySpentMinor: Long = 0L,
    val monthOperatingSpentMinor: Long = 0L,
    val isTodayActiveDay: Boolean = true,
    val spentPaceFraction: Float = 0f,
    val expectedPaceFraction: Float = 0f,
    val isOverrun: Boolean = false,
    val overrunMinor: Long = 0L,
    val recommendedBudgetMinor: Long = 0L,
    val showOverrunPrompt: Boolean = false,
    val showMonthEndSettlementPrompt: Boolean = false,
    val previousMonthKey: String? = null,
    val previousMonthNetVarianceMinor: Long = 0L,
    val previousMonthOperatingSpendMinor: Long = 0L,
    val previousMonthBudgetMinor: Long = 0L,
    val bankedSavingsYtdMinor: Long = 0L,
    val dailyGroups: List<DailyLedgerGroup> = emptyList(),
    val excludedLargeItems: List<SpendTransactionItem> = emptyList(),
    val excludedLargeTotalMinor: Long = 0L,
    val excludedDrawerExpanded: Boolean = false,
    val pendingItems: List<SpendTransactionItem> = emptyList(),
    val reviewPairs: List<PendingReviewPairItem> = emptyList(),
    val pendingCount: Int = 0,
    val selectedCategoryFilter: String? = null,
    val selectedTransaction: SpendTransactionItem? = null,
    val showInboxSheet: Boolean = false,
    val showBudgetSheet: Boolean = false,
    val showSettlementSheet: Boolean = false,
    val showArchiveSheet: Boolean = false,
    val statsResult: SpendStatsResult? = null,
    val lastMonthCumulativeMinor: List<Long> = emptyList(),
    val statsIncludeExcluded: Boolean = false,
    val statsLoading: Boolean = false,
    val statsShowLastMonth: Boolean = true,
    val statsShowAllCategories: Boolean = false,
    val selectedStatsMerchantForRuleEdit: String? = null,
    val archiveState: SpendArchiveState = SpendArchiveState(),
    val statusBanner: String? = null,
)

@OptIn(ExperimentalTime::class)
class SpendViewModel(
    private val scope: CoroutineScope,
    private val repository: SpendRepository,
    private val preferencesStore: AppPreferencesStore,
    private val userSettingsRepository: UserSettingsRepository? = null,
    private val workspaceSnapshotBridge: WorkspaceSnapshotBridge = NoOpWorkspaceSnapshotBridge,
    private val spendAlertsBridge: SpendAlertsBridge = NoOpSpendAlertsBridge,
    private val archivePagerFactory: (() -> ArchivePager?)? = null,
    private val clockUtcMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val tzIana: String = Temporal.DEFAULT_TZ_IANA,
) {
    private val _inputs = MutableStateFlow(SpendInputs(preferences = preferencesStore.load()))
    private val preferences: UserPreferencesSnapshot
        get() = _inputs.value.preferences

    private var activeArchivePager: ArchivePager? = null
    private var statsJob: Job? = null
    private data class PendingSpendSettingsPersist(
        val inFlightCount: Int = 0,
        val revision: Long = 0L,
        val syncMonthlyBudget: Boolean = false,
        val syncWeeklyDigest: Boolean = false,
        val closeAfterSave: Boolean = false,
    )

    private val inboxMutex = Mutex()
    private val settingsWriteMutex = Mutex()
    private val _pendingSpendSettingsPersist = MutableStateFlow(PendingSpendSettingsPersist())
    private var lastPersistedSettingsRevision: Long = 0L
    private var lastAlertedLogicalDate: String? = null

    private val initialToday: String = currentTodayLogicalDate()
    private val initialMonth: String = initialToday.take(7)

    private val _uiState = MutableStateFlow(
        SpendUiState(
            selectedMonthKey = initialMonth,
            todayLogicalDate = initialToday,
            activeDaysMask = preferences.defaultActiveDaysMask,
            budgetModeWire = preferences.defaultBudgetModeWire,
            bankedSavingsYtdMinor = preferences.bankedSavingsYtdMinor,
        ),
    )
    val uiState: StateFlow<SpendUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            combine(
                repository.observeActiveTransactions(),
                repository.observeAllSplits(),
                repository.observeAllActiveBudgetAllocations(),
                repository.observeMonthlyMetricRollups(),
                repository.observeMerchantRules(),
            ) { txs, splits, allocs, rollups, rules ->
                SpendDbSnapshot(
                    transactions = txs,
                    pending = txs.filter { it.status == "PENDING_INBOX" },
                    splits = splits,
                    allocations = allocs,
                    rollups = rollups,
                    merchantRules = rules,
                )
            }.collect { snap ->
                _inputs.update {
                    it.copy(
                        transactions = snap.transactions,
                        pendingTransactions = snap.pending,
                        splits = snap.splits,
                        budgetAllocations = snap.allocations,
                        monthlyRollups = snap.rollups,
                        merchantRules = snap.merchantRules,
                    )
                }
                recomputeState()
                if (_uiState.value.tabMode == SpendSubTab.STATS) {
                    refreshStats()
                }
            }
        }
        if (userSettingsRepository != null) {
            scope.launch {
                userSettingsRepository.observeSettings().collect { doc ->
                    val hasInFlightLocalWrite = _pendingSpendSettingsPersist.value.inFlightCount > 0
                    _inputs.update { cur ->
                        cur.copy(
                            spendSettings = if (hasInFlightLocalWrite) cur.spendSettings else doc.spendSettings,
                            preferences = cur.preferences.copy(
                                logicalDayCutoffHour = doc.preferences.logicalDayCutoffHour,
                                defaultBudgetModeWire = doc.preferences.defaultBudgetModeWire,
                                largePurchaseThresholdMinor = doc.preferences.largePurchaseThresholdMinor,
                                ignoreKeywords = doc.preferences.ignoreKeywords,
                                defaultActiveDaysMask = if (hasInFlightLocalWrite) {
                                    cur.preferences.defaultActiveDaysMask
                                } else {
                                    doc.spendSettings.activeDaysMask
                                },
                            ),
                        )
                    }
                    recomputeState()
                    if (_uiState.value.tabMode == SpendSubTab.STATS) {
                        refreshStats()
                    }
                }
            }
        }
        refreshInbox()
    }

    fun setTabMode(mode: SpendSubTab) {
        if (_uiState.value.tabMode == mode) return
        _uiState.update { it.copy(tabMode = mode) }
        when (mode) {
            SpendSubTab.STATS -> refreshStats()
            SpendSubTab.PENDING -> refreshInbox()
            SpendSubTab.LEDGER -> Unit
        }
    }

    fun openSpendSettings() {
        _uiState.update { it.copy(isSpendSettingsOpen = true) }
    }

    fun closeSpendSettings() {
        _uiState.update { it.copy(isSpendSettingsOpen = false) }
    }

    private fun sanitizeSpendSettings(config: SpendSettingsConfig): SpendSettingsConfig {
        val safeMask = if (config.activeDaysMask == 0) Temporal.ACTIVE_DAYS_MON_FRI else config.activeDaysMask
        return config.copy(
            primaryCurrency = config.currencyCode.code,
            activeDaysMask = safeMask,
            rolloverCeilingMinor = config.rolloverCeilingMinor?.coerceAtLeast(0L),
            holdAutoReleaseHours = config.holdAutoReleaseHours.coerceIn(1, 24 * 30),
            allowanceThresholdPct = if (config.allowanceThresholdPct in setOf(0, 80, 90)) {
                config.allowanceThresholdPct
            } else {
                80
            },
        )
    }

    /**
     * Applies an immediate-effect setting change atomically to local state, then serializes
     * Room + `sync_outbox` persistence under [settingsWriteMutex] so rapid consecutive toggles
     * never clobber one another or overwrite an unrelated custom monthly budget.
     */
    fun updateSpendSettings(transform: (SpendSettingsConfig) -> SpendSettingsConfig) {
        var previousConfig = _inputs.value.spendSettings
        val sanitized = _inputs.updateAndGet { cur ->
            previousConfig = cur.spendSettings
            val next = sanitizeSpendSettings(transform(cur.spendSettings))
            cur.copy(
                spendSettings = next,
                preferences = cur.preferences.copy(defaultActiveDaysMask = next.activeDaysMask),
            )
        }.spendSettings
        if (sanitized == previousConfig) return

        recomputeState()
        val budgetChanged =
            sanitized.monthlyCapMinor != previousConfig.monthlyCapMinor ||
                sanitized.dailyAllowanceMinor != previousConfig.dailyAllowanceMinor ||
                sanitized.activeDaysMask != previousConfig.activeDaysMask
        val digestChanged = sanitized.weeklySpendDigest != previousConfig.weeklySpendDigest

        _pendingSpendSettingsPersist.update { cur ->
            cur.copy(
                inFlightCount = cur.inFlightCount + 1,
                revision = cur.revision + 1L,
                syncMonthlyBudget = cur.syncMonthlyBudget || budgetChanged,
                syncWeeklyDigest = cur.syncWeeklyDigest || digestChanged,
            )
        }
        scope.launch {
            flushPendingSpendSettings()
        }
    }

    fun saveSpendSettings(config: SpendSettingsConfig, closeAfterSave: Boolean = true) {
        val sanitized = sanitizeSpendSettings(config)
        _inputs.update {
            it.copy(
                spendSettings = sanitized,
                preferences = it.preferences.copy(defaultActiveDaysMask = sanitized.activeDaysMask),
            )
        }
        recomputeState()
        _pendingSpendSettingsPersist.update { cur ->
            cur.copy(
                inFlightCount = cur.inFlightCount + 1,
                revision = cur.revision + 1L,
                syncMonthlyBudget = true,
                syncWeeklyDigest = true,
                closeAfterSave = cur.closeAfterSave || closeAfterSave,
            )
        }
        scope.launch {
            flushPendingSpendSettings()
        }
    }

    private suspend fun flushPendingSpendSettings() {
        settingsWriteMutex.withLock {
            try {
                var pending = PendingSpendSettingsPersist()
                _pendingSpendSettingsPersist.update { cur ->
                    pending = cur
                    cur.copy(
                        syncMonthlyBudget = false,
                        syncWeeklyDigest = false,
                        closeAfterSave = false,
                    )
                }
                val needsPersist =
                    pending.revision != lastPersistedSettingsRevision ||
                        pending.syncMonthlyBudget ||
                        pending.syncWeeklyDigest ||
                        pending.closeAfterSave
                if (needsPersist) {
                    val latestInputs = _inputs.value
                    persistSpendSettingsLocked(
                        sanitized = latestInputs.spendSettings,
                        preferencesSnapshot = latestInputs.preferences,
                        syncMonthlyBudget = pending.syncMonthlyBudget,
                        syncWeeklyDigest = pending.syncWeeklyDigest,
                        closeAfterSave = pending.closeAfterSave,
                    )
                    lastPersistedSettingsRevision = pending.revision
                }
            } finally {
                _pendingSpendSettingsPersist.update { cur ->
                    cur.copy(inFlightCount = (cur.inFlightCount - 1).coerceAtLeast(0))
                }
            }
        }
    }

    private suspend fun persistSpendSettingsLocked(
        sanitized: SpendSettingsConfig,
        preferencesSnapshot: UserPreferencesSnapshot,
        syncMonthlyBudget: Boolean,
        syncWeeklyDigest: Boolean,
        closeAfterSave: Boolean,
    ) {
        val nowUtc = clockUtcMs()
        val safeMask = sanitized.activeDaysMask
        preferencesStore.save(preferencesSnapshot)
        userSettingsRepository?.updateSpendSettings(nowUtc) { sanitized }

        if (syncMonthlyBudget) {
            val monthKey = _uiState.value.selectedMonthKey
            val monthDays = Temporal.daysInMonth(monthKey)
            val activeDayCount = monthDays.count { Temporal.isDayActive(it, safeMask) }.coerceAtLeast(1)
            val configuredCap = sanitized.monthlyCapMinor
            val configuredDaily = sanitized.dailyAllowanceMinor
            val targetMonthlyBudget = when {
                configuredCap != null && configuredCap > 0L -> configuredCap
                configuredDaily != null && configuredDaily > 0L ->
                    configuredDaily * activeDayCount.toLong()
                else -> null
            }
            if (targetMonthlyBudget != null) {
                repository.saveMonthlyBudget(
                    monthKey = monthKey,
                    budgetMinor = targetMonthlyBudget,
                    activeDaysMask = safeMask,
                    modeWire = _uiState.value.budgetModeWire,
                )
            }
        }

        if (syncWeeklyDigest) {
            spendAlertsBridge.scheduleWeeklySpendDigest(sanitized.weeklySpendDigest)
        }

        if (closeAfterSave) {
            _uiState.update {
                it.copy(
                    isSpendSettingsOpen = false,
                    statusBanner = "Spend settings saved",
                )
            }
        }
        recomputeState()
        if (_uiState.value.tabMode == SpendSubTab.STATS) {
            refreshStats()
        }
    }

    fun addOrUpdateMerchantRule(merchantName: String, category: String) {
        val cleanMerchant = merchantName.trim()
        if (cleanMerchant.isEmpty()) return
        scope.launch {
            repository.saveMerchantRule(cleanMerchant, category)
            _uiState.update { it.copy(statusBanner = "Saved rule: $cleanMerchant → $category") }
        }
    }

    fun deleteMerchantRule(idBytes: ByteArray) {
        scope.launch {
            repository.deleteMerchantRule(idBytes)
            _uiState.update { it.copy(statusBanner = "Merchant rule removed") }
        }
    }

    fun exportLedgerCsv() {
        scope.launch {
            val today = currentTodayLogicalDate()
            val currency = _inputs.value.spendSettings.currencyCode
            val splitsByTxId = _inputs.value.splits.groupBy { UuidV7.formatBytes(it.transactionId) }
            val items = repository.listAllTransactionsForExport().map { mapEntityToItem(it, splitsByTxId) }
            val csv = buildLedgerCsv(items = items, currency = currency)
            val result = workspaceSnapshotBridge.exportFile(
                suggestedFileName = "tudu-spend-$today.csv",
                mimeType = "text/csv",
                content = csv,
            )
            _uiState.update { state ->
                val message = when {
                    result == null -> "Export cancelled"
                    result.isSuccess -> result.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Exported ${items.size} transactions to CSV"
                    else -> result.exceptionOrNull()?.message ?: "CSV export failed"
                }
                state.copy(statusBanner = message)
            }
        }
    }

    fun exportLedgerJson() {
        scope.launch {
            val nowUtc = clockUtcMs()
            val today = currentTodayLogicalDate()
            val currency = _inputs.value.spendSettings.currencyCode
            val splitsByTxId = _inputs.value.splits.groupBy { UuidV7.formatBytes(it.transactionId) }
            val items = repository.listAllTransactionsForExport().map { mapEntityToItem(it, splitsByTxId) }
            val jsonStr = buildLedgerJson(items = items, currency = currency, exportedAtUtc = nowUtc)
            val result = workspaceSnapshotBridge.exportFile(
                suggestedFileName = "tudu-spend-$today.json",
                mimeType = "application/json",
                content = jsonStr,
            )
            _uiState.update { state ->
                val message = when {
                    result == null -> "Export cancelled"
                    result.isSuccess -> result.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Exported ${items.size} transactions to JSON"
                    else -> result.exceptionOrNull()?.message ?: "JSON export failed"
                }
                state.copy(statusBanner = message)
            }
        }
    }

    fun resetRolloverAndLedger(syncToServer: Boolean) {
        scope.launch {
            if (syncToServer) {
                val remote = repository.resetSpendLedgerRemote()
                if (remote.isFailure) {
                    _uiState.update {
                        it.copy(
                            statusBanner = remote.exceptionOrNull()?.message
                                ?: "Server reset failed — local data untouched",
                        )
                    }
                    return@launch
                }
            } else {
                repository.clearLocalSpendLedger()
            }

            val updatedInputs = _inputs.updateAndGet { current ->
                current.copy(
                    preferences = current.preferences.copy(
                        settledMonths = emptySet(),
                        lockedBudgetMonths = emptySet(),
                        bankedSavingsYtdMinor = 0L,
                    ),
                    reviewPairs = emptyList(),
                    dismissedOverrunMonths = emptySet(),
                )
            }
            preferencesStore.save(updatedInputs.preferences)
            lastAlertedLogicalDate = null
            recomputeState()
            if (_uiState.value.tabMode == SpendSubTab.STATS) {
                refreshStats()
            }
            _uiState.update {
                it.copy(
                    statusBanner = if (syncToServer) {
                        "Spend ledger & rollover reset locally and on labserver"
                    } else {
                        "Local spend ledger & rollover reset"
                    },
                )
            }
        }
    }

    fun setHorizon(horizon: SpendHorizon) {
        if (_uiState.value.horizon == horizon) return
        _uiState.update { it.copy(horizon = horizon) }
        recomputeState()
    }

    fun selectMonth(monthKey: String) {
        if (!MONTH_KEY_REGEX.matches(monthKey)) return
        if (_uiState.value.selectedMonthKey == monthKey) return
        _uiState.update { it.copy(selectedMonthKey = monthKey, selectedCategoryFilter = null) }
        recomputeState()
        if (_uiState.value.tabMode == SpendTabMode.STATS) {
            refreshStats()
        }
    }

    fun shiftMonth(deltaMonths: Int) {
        val next = shiftMonthKey(_uiState.value.selectedMonthKey, deltaMonths)
        selectMonth(next)
    }

    fun applyPreferencesUpdate(snapshot: UserPreferencesSnapshot) {
        _inputs.update { it.copy(preferences = snapshot) }
        recomputeState()
        if (_uiState.value.tabMode == SpendTabMode.STATS) {
            refreshStats()
        }
    }

    fun refreshLogicalDay() {
        val newToday = currentTodayLogicalDate()
        val prevToday = _uiState.value.todayLogicalDate
        val shouldRollMonth = _uiState.value.selectedMonthKey == prevToday.take(7) &&
            newToday.take(7) != prevToday.take(7)
        _uiState.update {
            it.copy(
                todayLogicalDate = newToday,
                selectedMonthKey = if (shouldRollMonth) newToday.take(7) else it.selectedMonthKey,
            )
        }
        recomputeState()
    }

    fun logQuickExpense(
        merchantName: String,
        amountMinor: Long,
        category: String,
        notes: String? = null,
        isExcludedLarge: Boolean = false,
        currencyCode: String = _inputs.value.spendSettings.currencyCode.code,
        cardLast4: String? = null,
        source: String = "MANUAL",
    ) {
        val cleanMerchant = merchantName.trim().ifEmpty { category.trim().ifEmpty { "Expense" } }
        if (amountMinor <= 0L) return
        scope.launch {
            runCatching {
                val selectedMonth = _uiState.value.selectedMonthKey
                val today = currentTodayLogicalDate()
                val logicalDate = if (today.startsWith(selectedMonth)) today else "$selectedMonth-01"
                repository.logManualExpense(
                    merchantName = cleanMerchant,
                    amountMinor = amountMinor,
                    category = category.ifBlank { "Other" },
                    logicalDate = logicalDate,
                    tzIana = tzIana,
                    notes = notes,
                    isExcludedLarge = isExcludedLarge,
                    largeThresholdMinor = preferences.largePurchaseThresholdMinor,
                    monthlyBudgetMinor = _uiState.value.monthlyBudgetMinor,
                    cutoffHour = preferences.logicalDayCutoffHour,
                    currencyCode = currencyCode,
                    cardLast4 = cardLast4,
                    source = source,
                )
            }.onSuccess { saved ->
                val formatted = MoneyFormatter.format(saved.homeAmountMinor, CurrencyCode.fromWire(saved.currencyCode))
                val excludedNote = if (saved.isExcludedLarge == 1) " (Excluded large)" else ""
                _uiState.update {
                    it.copy(statusBanner = "Logged $cleanMerchant · $formatted$excludedNote")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusBanner = err.message ?: "Could not log expense")
                }
            }
        }
    }

    fun openTransactionDetail(item: SpendTransactionItem) {
        _uiState.update { it.copy(selectedTransaction = item) }
    }

    fun closeTransactionDetail() {
        _uiState.update { it.copy(selectedTransaction = null) }
    }

    fun saveTransactionEdits(
        txIdBytes: ByteArray,
        merchantName: String,
        category: String,
        notes: String?,
        isExcludedLarge: Boolean,
        saveMerchantRule: Boolean,
    ) {
        scope.launch {
            val cleanNotes = notes?.trim()
            val updated = repository.updateTransaction(
                txIdBytes = txIdBytes,
                merchantName = merchantName,
                category = category,
                notes = cleanNotes,
                isExcludedLarge = isExcludedLarge,
                saveMerchantRule = saveMerchantRule,
                clearNotes = cleanNotes.isNullOrEmpty(),
            )
            _uiState.update {
                it.copy(
                    selectedTransaction = null,
                    statusBanner = if (updated != null) {
                        if (saveMerchantRule) "Saved edits & merchant rule" else "Transaction updated"
                    } else {
                        "Transaction not found"
                    },
                )
            }
        }
    }

    fun saveTransactionSplits(
        txIdBytes: ByteArray,
        splits: List<Pair<String, Long>>,
    ) {
        scope.launch {
            val result = repository.saveSplits(txIdBytes, splits)
            result.onSuccess { savedSplits ->
                _uiState.update { state ->
                    val updatedSelected = state.selectedTransaction?.takeIf { it.idBytes.contentEquals(txIdBytes) }
                        ?.copy(splits = savedSplits)
                    state.copy(
                        selectedTransaction = updatedSelected ?: state.selectedTransaction,
                        statusBanner = if (savedSplits.isEmpty()) "Splits cleared" else "Saved ${savedSplits.size} category splits",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusBanner = err.message ?: "Split amounts must match transaction total")
                }
            }
        }
    }

    fun toggleExcludeTransaction(txIdBytes: ByteArray, exclude: Boolean) {
        scope.launch {
            repository.updateTransaction(
                txIdBytes = txIdBytes,
                isExcludedLarge = exclude,
            )
            _uiState.update {
                it.copy(
                    statusBanner = if (exclude) "Excluded from operating budget" else "Restored to operating budget",
                )
            }
        }
    }

    fun deleteTransaction(txIdBytes: ByteArray) {
        scope.launch {
            repository.softDeleteTransaction(txIdBytes)
            _uiState.update { state ->
                val cleared = if (state.selectedTransaction?.idBytes?.contentEquals(txIdBytes) == true) {
                    null
                } else {
                    state.selectedTransaction
                }
                state.copy(
                    selectedTransaction = cleared,
                    statusBanner = "Transaction deleted",
                )
            }
        }
    }

    fun unmergeTransaction(txIdOrPairId: String) {
        scope.launch {
            inboxMutex.withLock {
                repository.unmergeTransaction(txIdOrPairId)
                    .onSuccess {
                        _uiState.update {
                            it.copy(
                                selectedTransaction = null,
                                statusBanner = "Unmerged back into Pending Inbox",
                            )
                        }
                        refreshInboxLocked()
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(statusBanner = err.message ?: "Unmerge requires server connection")
                        }
                    }
            }
        }
    }

    fun toggleExcludedDrawer() {
        _uiState.update { it.copy(excludedDrawerExpanded = !it.excludedDrawerExpanded) }
    }

    fun openInboxSheet() {
        _uiState.update { it.copy(showInboxSheet = true) }
        refreshInbox()
    }

    fun closeInboxSheet() {
        _uiState.update { it.copy(showInboxSheet = false) }
    }

    fun refreshInbox() {
        scope.launch {
            inboxMutex.withLock {
                refreshInboxLocked()
            }
        }
    }

    private suspend fun refreshInboxLocked() {
        repository.refreshInbox().onSuccess { resp ->
            _inputs.update { it.copy(reviewPairs = resp.reviewPairs) }
            recomputeState()
        }
    }

    fun approveAllPending() {
        scope.launch {
            inboxMutex.withLock {
                repository.approveAll()
                    .onSuccess { count ->
                        _uiState.update {
                            it.copy(
                                statusBanner = if (count > 0) "Approved $count pending transactions" else "No pending transactions",
                            )
                        }
                        refreshInboxLocked()
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(statusBanner = err.message ?: "Could not approve all") }
                    }
            }
        }
    }

    fun approvePendingItem(
        txIdBytes: ByteArray,
        category: String?,
        isExcludedLarge: Boolean?,
        saveMerchantRule: Boolean,
    ) {
        scope.launch {
            inboxMutex.withLock {
                repository.approveTransaction(
                    txIdBytes = txIdBytes,
                    category = category,
                    isExcludedLarge = isExcludedLarge,
                    saveMerchantRule = saveMerchantRule,
                ).onSuccess {
                    _uiState.update {
                        it.copy(
                            statusBanner = if (isExcludedLarge == true) {
                                "Approved & excluded from operating budget"
                            } else {
                                "Transaction approved"
                            },
                        )
                    }
                    refreshInboxLocked()
                }.onFailure { err ->
                    _uiState.update { it.copy(statusBanner = err.message ?: "Approval failed") }
                }
            }
        }
    }

    fun dismissPendingItem(txIdBytes: ByteArray) {
        scope.launch {
            inboxMutex.withLock {
                repository.dismissTransaction(txIdBytes)
                    .onSuccess {
                        _uiState.update { it.copy(statusBanner = "Capture dismissed") }
                        refreshInboxLocked()
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(statusBanner = err.message ?: "Dismiss failed") }
                    }
            }
        }
    }

    fun mergeReviewPair(pairId: String) {
        resolveReviewPairInternal(pairId, "merge", "Merged duplicate capture")
    }

    fun keepBothReviewPair(pairId: String) {
        resolveReviewPairInternal(pairId, "keep_both", "Kept both transactions")
    }

    fun dismissReviewPair(pairId: String) {
        resolveReviewPairInternal(pairId, "dismiss", "Dismissed duplicate match")
    }

    private fun resolveReviewPairInternal(pairId: String, action: String, successMsg: String) {
        scope.launch {
            inboxMutex.withLock {
                repository.resolvePair(pairId, action)
                    .onSuccess {
                        _inputs.update { inputs ->
                            inputs.copy(reviewPairs = inputs.reviewPairs.filterNot { it.id == pairId })
                        }
                        recomputeState()
                        _uiState.update { it.copy(statusBanner = successMsg) }
                        refreshInboxLocked()
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(statusBanner = err.message ?: "Pair resolution requires server connection") }
                    }
            }
        }
    }

    fun openBudgetSheet() {
        _uiState.update { it.copy(showBudgetSheet = true) }
    }

    fun closeBudgetSheet() {
        _uiState.update { it.copy(showBudgetSheet = false) }
    }

    fun saveBudgetCustomization(
        budgetMinor: Long,
        activeDaysMask: Int,
        modeWire: String,
    ) {
        val monthKey = _uiState.value.selectedMonthKey
        val safeMask = if (activeDaysMask == 0) Temporal.ACTIVE_DAYS_MON_FRI else activeDaysMask
        val cleanMode = if (modeWire.equals("WEEKLY", ignoreCase = true)) "WEEKLY" else "MONTHLY"
        scope.launch {
            repository.saveMonthlyBudget(
                monthKey = monthKey,
                budgetMinor = budgetMinor.coerceAtLeast(0L),
                activeDaysMask = safeMask,
                modeWire = cleanMode,
            )
            // Update default mode preference; activeDaysMask stays strictly independent per month in BudgetAllocationEntity
            val updatedInputs = _inputs.updateAndGet { current ->
                current.copy(
                    preferences = current.preferences.copy(
                        defaultBudgetModeWire = cleanMode,
                        lockedBudgetMonths = current.preferences.lockedBudgetMonths - monthKey,
                    ),
                    dismissedOverrunMonths = current.dismissedOverrunMonths - monthKey,
                )
            }
            preferencesStore.save(updatedInputs.preferences)
            userSettingsRepository?.updatePreferences(clockUtcMs()) {
                it.copy(defaultBudgetModeWire = cleanMode)
            }
            _uiState.update {
                it.copy(
                    showBudgetSheet = false,
                    statusBanner = "Saved ${formatMonthKeyLabel(monthKey)} budget · ${formatCadMinor(budgetMinor)}",
                )
            }
            recomputeState()
            if (_uiState.value.tabMode == SpendTabMode.STATS) {
                refreshStats()
            }
        }
    }

    fun raiseBudgetToRecommended() {
        val state = _uiState.value
        val target = state.recommendedBudgetMinor.coerceAtLeast(state.monthlyBudgetMinor)
        saveBudgetCustomization(
            budgetMinor = target,
            activeDaysMask = state.activeDaysMask,
            modeWire = state.budgetModeWire,
        )
    }

    fun lockBudgetForMonth() {
        val monthKey = _uiState.value.selectedMonthKey
        val updatedInputs = _inputs.updateAndGet { current ->
            current.copy(
                preferences = current.preferences.copy(
                    lockedBudgetMonths = current.preferences.lockedBudgetMonths + monthKey,
                ),
            )
        }
        preferencesStore.save(updatedInputs.preferences)
        _uiState.update {
            it.copy(
                showOverrunPrompt = false,
                statusBanner = "Budget locked for ${formatMonthKeyLabel(monthKey)}",
            )
        }
        recomputeState()
        if (_uiState.value.tabMode == SpendTabMode.STATS) {
            refreshStats()
        }
    }

    fun dismissOverrunPrompt() {
        val monthKey = _uiState.value.selectedMonthKey
        _inputs.update { it.copy(dismissedOverrunMonths = it.dismissedOverrunMonths + monthKey) }
        _uiState.update { it.copy(showOverrunPrompt = false) }
    }

    fun openSettlementSheet() {
        _uiState.update { it.copy(showSettlementSheet = true) }
    }

    fun closeSettlementSheet() {
        _uiState.update { it.copy(showSettlementSheet = false) }
    }

    fun settleMonth(rolloverMinor: Long, bankedMinor: Long) {
        val state = _uiState.value
        val targetMonth = state.previousMonthKey ?: state.selectedMonthKey
        val netSpend = if (state.previousMonthKey != null) state.previousMonthOperatingSpendMinor else state.monthOperatingSpentMinor
        val budget = if (state.previousMonthKey != null) state.previousMonthBudgetMinor else state.monthlyBudgetMinor
        scope.launch {
            repository.settleMonth(
                monthKey = targetMonth,
                rolloverMinor = rolloverMinor,
                bankedSavingsMinor = bankedMinor,
                netSpendMinor = netSpend,
                budgetMinor = budget,
            )
            val updatedInputs = _inputs.updateAndGet { current ->
                current.copy(
                    preferences = current.preferences.copy(
                        settledMonths = current.preferences.settledMonths + targetMonth,
                        bankedSavingsYtdMinor = (current.preferences.bankedSavingsYtdMinor + bankedMinor).coerceAtLeast(0L),
                    ),
                )
            }
            preferencesStore.save(updatedInputs.preferences)
            _uiState.update {
                it.copy(
                    showSettlementSheet = false,
                    showMonthEndSettlementPrompt = false,
                    statusBanner = "Settled ${formatMonthKeyLabel(targetMonth)} · Banked ${formatCadMinor(bankedMinor)}",
                )
            }
            recomputeState()
            if (_uiState.value.tabMode == SpendTabMode.STATS) {
                refreshStats()
            }
        }
    }

    fun setStatsIncludeExcluded(include: Boolean) {
        if (_uiState.value.statsIncludeExcluded == include) return
        _uiState.update { it.copy(statsIncludeExcluded = include) }
        refreshStats()
    }

    fun toggleStatsLastMonth() {
        _uiState.update { it.copy(statsShowLastMonth = !it.statsShowLastMonth) }
    }

    fun toggleStatsShowAllCategories() {
        _uiState.update { it.copy(statsShowAllCategories = !it.statsShowAllCategories) }
    }

    fun filterLedgerByCategory(category: String?) {
        _uiState.update {
            it.copy(
                selectedCategoryFilter = category,
                tabMode = if (category != null) SpendTabMode.LEDGER else it.tabMode,
            )
        }
        recomputeState()
    }

    fun openStatsMerchantRuleEditor(merchantName: String?) {
        _uiState.update { it.copy(selectedStatsMerchantForRuleEdit = merchantName) }
    }

    fun saveMerchantCategoryRule(merchantName: String, category: String) {
        val cleanMerchant = merchantName.trim()
        val cleanCategory = category.trim().ifEmpty { "Other" }
        if (cleanMerchant.isEmpty()) return
        scope.launch {
            val matching = _inputs.value.transactions.filter { entity ->
                val meta = TransactionMetadata.parse(entity.metadataJson)
                val resolved = meta.merchantName ?: entity.merchantId ?: ""
                resolved.equals(cleanMerchant, ignoreCase = true)
            }
            if (matching.isNotEmpty()) {
                val monthKey = _uiState.value.selectedMonthKey
                val inMonth = matching.filter { it.logicalDate.startsWith(monthKey) }
                val targets = if (inMonth.isNotEmpty()) inMonth else listOf(matching.first())
                targets.forEachIndexed { idx, tx ->
                    repository.updateTransaction(
                        txIdBytes = tx.id,
                        merchantName = cleanMerchant,
                        category = cleanCategory,
                        saveMerchantRule = idx == 0,
                    )
                }
            }
            _uiState.update {
                it.copy(
                    selectedStatsMerchantForRuleEdit = null,
                    statusBanner = "Saved rule: $cleanMerchant → $cleanCategory",
                )
            }
            refreshStats()
        }
    }

    fun refreshStats() {
        statsJob?.cancel()
        statsJob = scope.launch {
            val current = _uiState.value
            val spendCfg = _inputs.value.spendSettings
            _uiState.update { it.copy(statsLoading = true) }
            val result = runCatching {
                repository.loadMonthlyStats(
                    monthKey = current.selectedMonthKey,
                    includeExcluded = current.statsIncludeExcluded,
                    defaultMonthlyBudgetMinor = current.monthlyBudgetMinor,
                    defaultActiveDaysMask = current.activeDaysMask,
                    budgetLocked = current.budgetLocked,
                    largePurchaseThresholdMinor = preferences.largePurchaseThresholdMinor,
                    rolloverEnabled = spendCfg.rolloverEnabled,
                    rolloverCeilingMinor = spendCfg.rolloverCeilingMinor,
                    overspendHandling = spendCfg.overspendPolicy,
                )
            }.getOrNull()
            _uiState.update {
                it.copy(
                    statsResult = result ?: it.statsResult,
                    statsLoading = false,
                )
            }
        }
    }

    fun openArchiveSheet() {
        activeArchivePager?.close()
        val pager = archivePagerFactory?.invoke()
        activeArchivePager = pager
        _uiState.update {
            it.copy(
                showArchiveSheet = true,
                archiveState = SpendArchiveState(
                    items = emptyList(),
                    hasMore = pager != null,
                    isLoading = false,
                    isOffline = false,
                    errorMessage = null,
                ),
            )
        }
        if (pager != null) {
            loadNextArchivePage()
        } else {
            _uiState.update {
                it.copy(
                    archiveState = it.archiveState.copy(
                        hasMore = false,
                        isOffline = true,
                        errorMessage = "Configure Server URL & Token in Settings to browse transactions older than 90 days.",
                    ),
                )
            }
        }
    }

    fun closeArchiveSheet() {
        activeArchivePager?.close()
        activeArchivePager = null
        _uiState.update { it.copy(showArchiveSheet = false) }
    }

    fun loadNextArchivePage() {
        val pager = activeArchivePager ?: archivePagerFactory?.invoke()?.also { activeArchivePager = it }
        if (pager == null) {
            _uiState.update {
                it.copy(
                    archiveState = it.archiveState.copy(
                        hasMore = false,
                        isOffline = true,
                        isLoading = false,
                        errorMessage = "Configure Server URL & Token in Settings to browse transactions older than 90 days.",
                    ),
                )
            }
            return
        }
        if (_uiState.value.archiveState.isLoading) return
        _uiState.update {
            it.copy(archiveState = it.archiveState.copy(isLoading = true, errorMessage = null))
        }
        scope.launch {
            val page: ArchivePageState = pager.loadNextPage()
            val mapped = page.items.mapNotNull { parseArchivedTransaction(it) }.distinctBy { it.id }
            _uiState.update {
                it.copy(
                    archiveState = SpendArchiveState(
                        items = mapped,
                        hasMore = page.hasMore,
                        isLoading = false,
                        isOffline = page.isOffline,
                        errorMessage = page.errorMessage,
                    ),
                )
            }
        }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun currentTodayLogicalDate(): String =
        Temporal.computeLogicalDate(clockUtcMs(), tzIana, preferences.logicalDayCutoffHour)

    private fun recomputeState() {
        _uiState.update { state ->
            val inputs = _inputs.value
            val prefs = inputs.preferences
            val today = Temporal.computeLogicalDate(clockUtcMs(), tzIana, prefs.logicalDayCutoffHour)
            val selectedMonth = state.selectedMonthKey
            val splitsByTxId = inputs.splits.groupBy { UuidV7.formatBytes(it.transactionId) }

            val allItems = inputs.transactions.map { entity -> mapEntityToItem(entity, splitsByTxId) }
            val allItemsById = allItems.associateBy { it.idHex }

            // Pending items + review pairs
            val pendingAll = inputs.pendingTransactions.map { entity -> mapEntityToItem(entity, splitsByTxId) }
            val pendingById = pendingAll.associateBy { it.idHex }

            val activePairs = inputs.reviewPairs
            .filter { pair ->
                val s = pair.status.uppercase()
                s != "MERGED" && s != "DISMISSED" && s != "KEEP_BOTH" && s != "RESOLVED"
            }
            .map { dto ->
                PendingReviewPairItem(
                    pairId = dto.id,
                    primaryTx = pendingById[dto.primaryTxId] ?: allItemsById[dto.primaryTxId],
                    secondaryTx = pendingById[dto.secondaryTxId] ?: allItemsById[dto.secondaryTxId],
                    primaryId = dto.primaryTxId,
                    secondaryId = dto.secondaryTxId,
                    matchReason = dto.matchReason,
                    confidenceScore = dto.similarityScore,
                    status = dto.status,
                )
            }

        val pairedTxIds = HashSet<String>(activePairs.size * 2).apply {
            activePairs.forEach {
                add(it.primaryId)
                add(it.secondaryId)
            }
        }
        val standalonePending = pendingAll.filterNot { it.idHex in pairedTxIds }
        val pendingCount = activePairs.size + standalonePending.size

        // Budget allocation strictly for selectedMonth (falling back to SpendSettingsConfig if unset)
        val spendSettings = inputs.spendSettings
        val primaryCurrency = spendSettings.currencyCode
        val monthAllocs = inputs.budgetAllocations.filter { it.monthKey == selectedMonth }
        val activeDaysMask = monthAllocs.firstOrNull()?.activeDaysMask ?: spendSettings.activeDaysMask
        val monthDays = Temporal.daysInMonth(selectedMonth)
        val activeDayCount = monthDays.count { Temporal.isDayActive(it, activeDaysMask) }.coerceAtLeast(1)
        val configuredCap = spendSettings.monthlyCapMinor
        val configuredDaily = spendSettings.dailyAllowanceMinor
        val fallbackBudgetMinor = when {
            configuredCap != null && configuredCap > 0L -> configuredCap
            configuredDaily != null && configuredDaily > 0L ->
                configuredDaily * activeDayCount.toLong()
            else -> 0L
        }
        val currentBudgetMinor = if (monthAllocs.isNotEmpty()) {
            monthAllocs.sumOf { it.currentAssignedMinor }
        } else {
            fallbackBudgetMinor
        }
        val initialBudgetMinor = if (monthAllocs.isNotEmpty()) {
            monthAllocs.sumOf { it.initialAssignedMinor }
        } else {
            currentBudgetMinor
        }
        val budgetLocked = selectedMonth in prefs.lockedBudgetMonths

        val monthItems = allItems.filter {
            it.logicalDate.startsWith(selectedMonth) && it.status !in HIDDEN_LEDGER_STATUSES
        }

        val monthBudgetInputs = monthItems.map { item ->
            BudgetTransactionInput(
                id = item.idHex,
                logicalDate = item.logicalDate,
                homeAmountMinor = item.homeAmountMinor,
                entryType = item.entryType,
                isExcludedLarge = item.isExcludedLarge,
                status = item.status,
                category = item.category,
                merchantName = item.merchantName,
                splits = item.splits.map { BudgetCategorySplitInput(it.categoryId, it.amountMinor) },
            )
        }

        val rollover = BudgetEngine.computeMonthlyRollover(
            config = MonthlyBudgetConfig(
                monthKey = selectedMonth,
                initialAssignedMinor = initialBudgetMinor,
                currentAssignedMinor = currentBudgetMinor,
                activeDaysMask = activeDaysMask,
                budgetLocked = budgetLocked,
                largePurchaseThresholdMinor = prefs.largePurchaseThresholdMinor,
                rolloverEnabled = spendSettings.rolloverEnabled,
                rolloverCeilingMinor = spendSettings.rolloverCeilingMinor,
                overspendHandling = spendSettings.overspendPolicy,
            ),
            transactions = monthBudgetInputs,
        )

        val asOfDate = when {
            today.startsWith(selectedMonth) -> today
            selectedMonth < today.take(7) -> monthDays.last()
            else -> monthDays.first()
        }
        val todaySafe = BudgetEngine.computeTodaySafeToSpend(rollover, asOfDate)
        val asOfIndex = rollover.daily.indexOfFirst { it.date == asOfDate }.coerceAtLeast(0)
        val asOfRow = rollover.daily.getOrNull(asOfIndex)
        val activeDayOrdinal = rollover.daily
            .count { it.isActiveDay && it.date <= asOfDate }
            .coerceIn(if (rollover.totalActiveDays > 0) 1 else 0, rollover.totalActiveDays)
        val virtualRoundUpMinor = BudgetEngine.computeVirtualRoundUpMinor(
            monthItems
                .filter { !it.isRefundCredit && !it.isExcludedLarge }
                .map { it.homeAmountMinor },
        )

        // Evaluate daily allowance threshold alert (deduped once per logical day)
        val thresholdPct = spendSettings.allowanceThresholdPct
        val effectiveTodayAllowance = asOfRow?.effectiveAllowanceMinor ?: 0L
        if (
            thresholdPct > 0 &&
            today.startsWith(selectedMonth) &&
            todaySafe.isActiveDay &&
            effectiveTodayAllowance > 0L &&
            todaySafe.spentTodayMinor > 0L &&
            lastAlertedLogicalDate != today
        ) {
            val percentUsed = ((todaySafe.spentTodayMinor * 100L) / effectiveTodayAllowance).toInt()
            if (percentUsed >= thresholdPct) {
                lastAlertedLogicalDate = today
                spendAlertsBridge.notifyAllowanceThresholdIfNeeded(
                    logicalDate = today,
                    thresholdPct = thresholdPct,
                    percentUsed = percentUsed,
                    spentFormatted = MoneyFormatter.format(todaySafe.spentTodayMinor, primaryCurrency),
                    allowanceFormatted = MoneyFormatter.format(effectiveTodayAllowance, primaryCurrency),
                )
            }
        }

        // Compute horizon-specific rollover breakdown (Day / Week / Month)
        val (horizonSafeMinor, horizonBaseMinor, horizonPriorMinor, horizonSpentMinor) = when (state.horizon) {
            SpendHorizon.DAY -> {
                HorizonCalc(
                    safeToSpendMinor = todaySafe.safeToSpendMinor,
                    baseAllocationMinor = asOfRow?.baseAllowanceMinor ?: 0L,
                    priorRolloverMinor = todaySafe.rolledInFromPriorDayMinor,
                    spentInHorizonMinor = todaySafe.spentTodayMinor,
                )
            }
            SpendHorizon.WEEK -> {
                val dow = Temporal.dayOfWeekIndex(asOfDate) // 0=Sun..6=Sat
                val weekStartDate = Temporal.addDays(asOfDate, -dow)
                val weekEndDate = Temporal.addDays(weekStartDate, 6)
                val weekRows = rollover.daily.filter { it.date in weekStartDate..weekEndDate }
                val firstWeekIdx = rollover.daily.indexOfFirst { it.date in weekStartDate..weekEndDate }
                val priorWeekRollover = if (firstWeekIdx > 0) {
                    rollover.daily[firstWeekIdx - 1].endOfDayRolloverMinor
                } else {
                    0L
                }
                val weekBase = weekRows.sumOf { it.baseAllowanceMinor }
                val weekSpent = weekRows.sumOf { it.operatingSpendMinor + it.offDaySpendMinor }
                val weekSafe = if (rollover.budgetLocked && rollover.isOverrun) {
                    0L
                } else {
                    weekBase + priorWeekRollover - weekSpent
                }
                HorizonCalc(
                    safeToSpendMinor = weekSafe,
                    baseAllocationMinor = weekBase,
                    priorRolloverMinor = priorWeekRollover,
                    spentInHorizonMinor = weekSpent,
                )
            }
            SpendHorizon.MONTH -> {
                val monthSafe = if (rollover.budgetLocked && rollover.isOverrun) {
                    0L
                } else {
                    rollover.remainingPoolMinor
                }
                HorizonCalc(
                    safeToSpendMinor = monthSafe,
                    baseAllocationMinor = rollover.currentBudgetMinor,
                    priorRolloverMinor = 0L,
                    spentInHorizonMinor = rollover.operatingSpendMinor,
                )
            }
        }

        val spentPaceFraction = if (rollover.currentBudgetMinor > 0L) {
            (rollover.operatingSpendMinor.toFloat() / rollover.currentBudgetMinor.toFloat()).coerceIn(0f, 1.5f)
        } else {
            0f
        }
        val expectedPaceFraction = if (rollover.currentBudgetMinor > 0L) {
            val ideal = asOfRow?.cumulativeIdealSpendMinor ?: 0L
            (ideal.toFloat() / rollover.currentBudgetMinor.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val recommendedBudget = BudgetEngine.recommendedBudgetToRestoreNormalSplits(rollover, asOfDate)
            .coerceAtLeast(rollover.recommendedBudgetMinor)
        val showOverrunPrompt = rollover.isOverrun &&
            rollover.currentBudgetMinor > 0L &&
            !budgetLocked &&
            selectedMonth !in inputs.dismissedOverrunMonths

        // Excluded large purchases drawer (separate from active daily feed)
        val excludedLarge = monthItems
            .filter { it.isExcludedLarge && !it.isRefundCredit }
            .sortedWith(compareByDescending<SpendTransactionItem> { it.logicalDate }.thenByDescending { it.occurredAtUtc })
        val excludedTotal = excludedLarge.sumOf { it.homeAmountMinor }

        // Chronological daily feed (operating purchases + softly muted refund credits)
        val categoryFilter = state.selectedCategoryFilter
        val feedItems = monthItems
            .filter { !it.isExcludedLarge || it.isRefundCredit }
            .filter { item ->
                if (categoryFilter.isNullOrBlank()) {
                    true
                } else {
                    item.category.equals(categoryFilter, ignoreCase = true) ||
                        item.splits.any { it.categoryId.equals(categoryFilter, ignoreCase = true) }
                }
            }
            .sortedWith(compareByDescending<SpendTransactionItem> { it.logicalDate }.thenByDescending { it.occurredAtUtc })

        val yesterday = Temporal.addDays(today, -1)
        val dailyGroups = feedItems
            .groupBy { it.logicalDate }
            .entries
            .sortedByDescending { it.key }
            .map { (date, items) ->
                val label = when (date) {
                    today -> "Today"
                    yesterday -> "Yesterday"
                    else -> Temporal.formatShortDate(date)
                }
                val opTotal = items
                    .filter { !it.isRefundCredit && !it.isExcludedLarge }
                    .sumOf { it.homeAmountMinor }
                DailyLedgerGroup(
                    logicalDate = date,
                    displayLabel = label,
                    operatingTotalMinor = opTotal,
                    items = items,
                )
            }

        // Month-end settlement check for the previous calendar month
        val prevMonthKey = Temporal.previousMonths(today.take(7), 2).firstOrNull()
        val prevSettledInDb = prevMonthKey != null && inputs.monthlyRollups.any {
            it.monthKey == prevMonthKey && it.metricKey == SpendRepository.ROLLUP_MONTH_SETTLED
        }
        val prevSettled = prevMonthKey == null || prevMonthKey in prefs.settledMonths || prevSettledInDb
        var showSettlementPrompt = false
        var prevNetVariance = 0L
        var prevOpSpend = 0L
        var prevBudget = 0L

        if (!prevSettled && prevMonthKey != null) {
            val prevAllocs = inputs.budgetAllocations.filter { it.monthKey == prevMonthKey }
            val prevBudgetSum = prevAllocs.sumOf { it.currentAssignedMinor }
            val prevItems = allItems.filter {
                it.logicalDate.startsWith(prevMonthKey) && it.status !in HIDDEN_LEDGER_STATUSES
            }
            if (prevBudgetSum > 0L && prevItems.isNotEmpty()) {
                val prevRollover = BudgetEngine.computeMonthlyRollover(
                    config = MonthlyBudgetConfig(
                        monthKey = prevMonthKey,
                        initialAssignedMinor = prevAllocs.sumOf { it.initialAssignedMinor },
                        currentAssignedMinor = prevBudgetSum,
                        activeDaysMask = prevAllocs.firstOrNull()?.activeDaysMask ?: prefs.defaultActiveDaysMask,
                        budgetLocked = prevMonthKey in prefs.lockedBudgetMonths,
                    ),
                    transactions = prevItems.map { item ->
                        BudgetTransactionInput(
                            id = item.idHex,
                            logicalDate = item.logicalDate,
                            homeAmountMinor = item.homeAmountMinor,
                            entryType = item.entryType,
                            isExcludedLarge = item.isExcludedLarge,
                            status = item.status,
                            category = item.category,
                            merchantName = item.merchantName,
                        )
                    },
                )
                showSettlementPrompt = true
                prevNetVariance = prevRollover.remainingPoolMinor
                prevOpSpend = prevRollover.operatingSpendMinor
                prevBudget = prevRollover.currentBudgetMinor
            }
        }

        // Annual Banked Savings YTD (current year rollups + preferences floor)
        val currentYearPrefix = today.take(4)
        val rollupBankedYtd = inputs.monthlyRollups
            .filter { it.monthKey.startsWith(currentYearPrefix) && it.metricKey == SpendRepository.ROLLUP_BANKED_SAVINGS }
            .sumOf { it.valueMinor }
        val bankedYtd = maxOf(rollupBankedYtd, prefs.bankedSavingsYtdMinor)

        // Prior-month cumulative operating spend ghost curve for Daily Spend Pace chart
        val priorSelectedMonthKey = shiftMonthKey(selectedMonth, -1)
        val priorSelectedItems = allItems.filter {
            it.logicalDate.startsWith(priorSelectedMonthKey) && it.status !in HIDDEN_LEDGER_STATUSES
        }
        val lastMonthCumulativeMinor = if (priorSelectedItems.isNotEmpty()) {
            val priorSelectedAllocs = inputs.budgetAllocations.filter { it.monthKey == priorSelectedMonthKey }
            val priorSelectedRollover = BudgetEngine.computeMonthlyRollover(
                config = MonthlyBudgetConfig(
                    monthKey = priorSelectedMonthKey,
                    initialAssignedMinor = priorSelectedAllocs.sumOf { it.initialAssignedMinor },
                    currentAssignedMinor = priorSelectedAllocs.sumOf { it.currentAssignedMinor },
                    activeDaysMask = priorSelectedAllocs.firstOrNull()?.activeDaysMask ?: prefs.defaultActiveDaysMask,
                    budgetLocked = priorSelectedMonthKey in prefs.lockedBudgetMonths,
                    largePurchaseThresholdMinor = prefs.largePurchaseThresholdMinor,
                ),
                transactions = priorSelectedItems.map { item ->
                    BudgetTransactionInput(
                        id = item.idHex,
                        logicalDate = item.logicalDate,
                        homeAmountMinor = item.homeAmountMinor,
                        entryType = item.entryType,
                        isExcludedLarge = item.isExcludedLarge,
                        status = item.status,
                        category = item.category,
                        merchantName = item.merchantName,
                        splits = item.splits.map { BudgetCategorySplitInput(it.categoryId, it.amountMinor) },
                    )
                },
            )
            if (priorSelectedRollover.operatingSpendMinor > 0L) {
                priorSelectedRollover.daily.map { it.cumulativeOperatingSpendMinor }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        // Refresh currently open transaction detail if still present
        val updatedSelectedTx = state.selectedTransaction?.let { open ->
            allItemsById[open.idHex] ?: pendingById[open.idHex] ?: open
        }

            state.copy(
                todayLogicalDate = today,
                activeDaysMask = activeDaysMask,
                activeDayOrdinal = activeDayOrdinal,
                totalActiveDaysInMonth = rollover.totalActiveDays,
                budgetModeWire = prefs.defaultBudgetModeWire,
                primaryCurrency = primaryCurrency,
                spendSettings = spendSettings,
                virtualRoundUpMinor = virtualRoundUpMinor,
                merchantRules = inputs.merchantRules,
                monthlyBudgetMinor = currentBudgetMinor,
                initialMonthlyBudgetMinor = initialBudgetMinor,
                budgetLocked = budgetLocked,
                safeToSpendMinor = horizonSafeMinor,
                baseAllocationMinor = horizonBaseMinor,
                priorRolloverMinor = horizonPriorMinor,
                todaySpentMinor = horizonSpentMinor,
                monthOperatingSpentMinor = rollover.operatingSpendMinor,
                isTodayActiveDay = todaySafe.isActiveDay,
                spentPaceFraction = spentPaceFraction,
                expectedPaceFraction = expectedPaceFraction,
                isOverrun = rollover.isOverrun,
                overrunMinor = rollover.overrunMinor,
                recommendedBudgetMinor = recommendedBudget,
                showOverrunPrompt = showOverrunPrompt,
                showMonthEndSettlementPrompt = showSettlementPrompt,
                previousMonthKey = prevMonthKey,
                previousMonthNetVarianceMinor = prevNetVariance,
                previousMonthOperatingSpendMinor = prevOpSpend,
                previousMonthBudgetMinor = prevBudget,
                bankedSavingsYtdMinor = bankedYtd,
                dailyGroups = dailyGroups,
                excludedLargeItems = excludedLarge,
                excludedLargeTotalMinor = excludedTotal,
                pendingItems = standalonePending,
                reviewPairs = activePairs,
                pendingCount = pendingCount,
                lastMonthCumulativeMinor = lastMonthCumulativeMinor,
                selectedTransaction = updatedSelectedTx,
            )
        }
    }

    private fun mapEntityToItem(
        entity: TransactionEntity,
        splitsByTxId: Map<String, List<TransactionSplitEntity>>,
    ): SpendTransactionItem {
        val idHex = UuidV7.formatBytes(entity.id)
        val meta = TransactionMetadata.parse(entity.metadataJson)
        val merchant = meta.merchantName?.takeIf { it.isNotBlank() }
            ?: entity.merchantId?.takeIf { it.isNotBlank() }
            ?: "Unknown Merchant"
        val category = meta.category?.takeIf { it.isNotBlank() } ?: "Other"
        val source = meta.source?.takeIf { it.isNotBlank() } ?: "MANUAL"
        return SpendTransactionItem(
            idBytes = entity.id,
            idHex = idHex,
            merchantName = merchant,
            category = category,
            source = source,
            cardLast4 = meta.cardLast4,
            amountMinor = entity.amountMinor,
            homeAmountMinor = entity.homeAmountMinor,
            currencyCode = entity.currencyCode,
            entryType = entity.entryType,
            txKind = entity.txKind,
            status = entity.status,
            isExcludedLarge = entity.isExcludedLarge == 1,
            logicalDate = entity.logicalDate,
            occurredAtUtc = entity.occurredAtUtc,
            notes = entity.notes,
            pairId = meta.pairId,
            mergedFromId = meta.mergedFromId,
            largePurchaseFlagged = meta.largePurchaseFlagged == true,
            holdWarning = meta.holdWarning == true,
            splits = splitsByTxId[idHex].orEmpty(),
        )
    }

    private fun parseArchivedTransaction(obj: JsonObject): ArchivedTransactionItem? {
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return null
        val metadataRaw = (obj["metadata_json"] as? JsonPrimitive)?.contentOrNull
        val meta = TransactionMetadata.parse(metadataRaw)
        val merchant = meta.merchantName
            ?: (obj["merchant_id"] as? JsonPrimitive)?.contentOrNull
            ?: "Archived Expense"
        val category = meta.category ?: "Other"
        val source = meta.source ?: "ARCHIVE"
        val homeAmount = (obj["home_amount_minor"] as? JsonPrimitive)?.longOrNull
            ?: (obj["amount_minor"] as? JsonPrimitive)?.longOrNull
            ?: 0L
        val currency = (obj["currency_code"] as? JsonPrimitive)?.contentOrNull ?: "CAD"
        val entryType = (obj["entry_type"] as? JsonPrimitive)?.contentOrNull ?: "PURCHASE"
        val isExcluded = ((obj["is_excluded_large"] as? JsonPrimitive)?.intOrNull ?: 0) == 1
        val logicalDate = (obj["logical_date"] as? JsonPrimitive)?.contentOrNull ?: ""
        val notes = (obj["notes"] as? JsonPrimitive)?.contentOrNull
        return ArchivedTransactionItem(
            id = id,
            merchantName = merchant,
            category = category,
            source = source,
            homeAmountMinor = homeAmount,
            currencyCode = currency,
            entryType = entryType,
            isExcludedLarge = isExcluded,
            logicalDate = logicalDate,
            notes = notes,
        )
    }

    private data class SpendInputs(
        val preferences: UserPreferencesSnapshot,
        val spendSettings: SpendSettingsConfig = SpendSettingsConfig(),
        val transactions: List<TransactionEntity> = emptyList(),
        val pendingTransactions: List<TransactionEntity> = emptyList(),
        val splits: List<TransactionSplitEntity> = emptyList(),
        val budgetAllocations: List<BudgetAllocationEntity> = emptyList(),
        val monthlyRollups: List<MonthlyMetricRollupEntity> = emptyList(),
        val merchantRules: List<UserMerchantRuleEntity> = emptyList(),
        val reviewPairs: List<InboxPairDto> = emptyList(),
        val dismissedOverrunMonths: Set<String> = emptySet(),
    )

    private data class SpendDbSnapshot(
        val transactions: List<TransactionEntity>,
        val pending: List<TransactionEntity>,
        val splits: List<TransactionSplitEntity>,
        val allocations: List<BudgetAllocationEntity>,
        val rollups: List<MonthlyMetricRollupEntity>,
        val merchantRules: List<UserMerchantRuleEntity>,
    )

    private data class HorizonCalc(
        val safeToSpendMinor: Long,
        val baseAllocationMinor: Long,
        val priorRolloverMinor: Long,
        val spentInHorizonMinor: Long,
    )

    companion object {
        private val MONTH_KEY_REGEX = Regex("^(\\d{4})-(\\d{2})$")
        private val HIDDEN_LEDGER_STATUSES = setOf(
            "PENDING_INBOX",
            "DISMISSED",
            "MERGED_SECONDARY",
            "PREAUTH_RELEASE",
            "PROVISIONAL_HOLD",
            "TRANSIT_TAP_HOLD",
        )
        val AVAILABLE_CATEGORIES: List<String> = CORE_SPEND_CATEGORIES
    }
}

/**
 * Pure integer-cent string parser for user CAD inputs (zero Double arithmetic).
 * Accepts forms like "12", "12.5", "12.50", "$1,234.56". Rejects negative or invalid strings.
 */
fun parseCadToMinor(raw: String): Long? {
    val cleaned = raw.trim().replace("$", "").replace(",", "").replace(" ", "")
    if (cleaned.isEmpty() || cleaned.startsWith("-")) return null
    val parts = cleaned.split(".")
    if (parts.size > 2) return null
    val dollarsPart = parts[0].ifEmpty { "0" }
    val centsPart = parts.getOrNull(1).orEmpty()
    if (!dollarsPart.all { it.isDigit() } || !centsPart.all { it.isDigit() }) return null
    if (centsPart.length > 2) return null
    val dollars = dollarsPart.toLongOrNull() ?: return null
    if (dollars > 999_999_999L) return null
    val cents = when (centsPart.length) {
        0 -> 0L
        1 -> (centsPart.toLongOrNull() ?: return null) * 10L
        else -> centsPart.toLongOrNull() ?: return null
    }
    return dollars * 100L + cents
}

/**
 * Pure integer-cent CAD formatter with optional comma grouping and currency suffix.
 */
fun formatCadMinor(
    amountMinor: Long,
    includeCurrencyCode: Boolean = false,
    showPlusSign: Boolean = false,
    useThousandsGrouping: Boolean = true,
): String {
    val sign = when {
        amountMinor < 0L -> "-"
        showPlusSign && amountMinor > 0L -> "+"
        else -> ""
    }
    val absMinor = abs(amountMinor)
    val dollars = absMinor / 100L
    val cents = (absMinor % 100L).toString().padStart(2, '0')
    val dollarsStr = if (useThousandsGrouping) {
        formatWithCommas(dollars)
    } else {
        dollars.toString()
    }
    val suffix = if (includeCurrencyCode) " CAD" else ""
    return "$sign\$$dollarsStr.$cents$suffix"
}

/**
 * Plain decimal input string (e.g. "42.50") for pre-filling text fields without currency symbols.
 */
fun formatMinorAsInputString(amountMinor: Long): String {
    val absMinor = abs(amountMinor)
    val dollars = absMinor / 100L
    val cents = (absMinor % 100L).toString().padStart(2, '0')
    return "$dollars.$cents"
}

private fun formatWithCommas(value: Long): String {
    val raw = value.toString()
    if (raw.length <= 3) return raw
    val sb = StringBuilder(raw.length + raw.length / 3)
    val rem = raw.length % 3
    for (i in raw.indices) {
        if (i > 0 && (i - rem) % 3 == 0) sb.append(',')
        sb.append(raw[i])
    }
    return sb.toString()
}

private val SHORT_MONTH_NAMES = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

fun formatMonthKeyLabel(monthKey: String): String {
    val parts = monthKey.split("-")
    if (parts.size != 2) return monthKey
    val year = parts[0]
    val monthIdx = (parts[1].toIntOrNull() ?: return monthKey) - 1
    if (monthIdx !in SHORT_MONTH_NAMES.indices) return monthKey
    return "${SHORT_MONTH_NAMES[monthIdx]} $year"
}

fun shiftMonthKey(monthKey: String, deltaMonths: Int): String {
    val parts = monthKey.split("-")
    if (parts.size != 2) return monthKey
    val year = parts[0].toIntOrNull() ?: return monthKey
    val month = parts[1].toIntOrNull() ?: return monthKey
    val zeroBasedTotal = year * 12 + (month - 1) + deltaMonths
    val nextYear = zeroBasedTotal.floorDiv(12)
    val nextMonth = zeroBasedTotal.mod(12) + 1
    return "${nextYear.toString().padStart(4, '0')}-${nextMonth.toString().padStart(2, '0')}"
}

fun formatActiveDaysSummary(activeDaysMask: Int): String {
    if (activeDaysMask == Temporal.ACTIVE_DAYS_ALL) return "Every day"
    if (activeDaysMask == Temporal.ACTIVE_DAYS_MON_FRI) return "Mon–Fri"
    if (activeDaysMask == 0b1000001) return "Weekends"
    val labels = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val active = (0..6).filter { (activeDaysMask and (1 shl it)) != 0 }.map { labels[it] }
    return if (active.isEmpty()) "Mon–Fri" else active.joinToString(", ")
}

/**
 * Pure RFC-4180 CSV serializer for Spend ledger exports (zero floating-point money).
 */
fun buildLedgerCsv(
    items: List<SpendTransactionItem>,
    currency: CurrencyCode = CurrencyCode.CAD,
): String {
    val sb = StringBuilder()
    sb.append("id,logical_date,occurred_at_utc,merchant,category,source,card_last4,amount,amount_minor,currency,entry_type,status,excluded_large,notes\r\n")
    for (item in items) {
        val txCurrency = CurrencyCode.fromWire(item.currencyCode.ifBlank { currency.code })
        val formattedAmount = MoneyFormatter.format(
            minor = item.homeAmountMinor,
            currency = txCurrency,
            useThousandsGrouping = false,
        )
        val fields = listOf(
            item.idHex,
            item.logicalDate,
            item.occurredAtUtc.toString(),
            item.merchantName,
            item.category,
            item.source,
            item.cardLast4.orEmpty(),
            formattedAmount,
            item.homeAmountMinor.toString(),
            txCurrency.code,
            item.entryType,
            item.status,
            item.isExcludedLarge.toString(),
            item.notes.orEmpty(),
        )
        sb.append(fields.joinToString(",") { escapeCsvField(it) })
        sb.append("\r\n")
    }
    return sb.toString()
}

private fun escapeCsvField(raw: String): String {
    val needsQuoting = raw.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
    if (!needsQuoting) return raw
    return "\"${raw.replace("\"", "\"\"")}\""
}

/**
 * Pure JSON serializer for Spend ledger exports preserving exact integer minor units.
 */
fun buildLedgerJson(
    items: List<SpendTransactionItem>,
    currency: CurrencyCode = CurrencyCode.CAD,
    exportedAtUtc: Long = 0L,
): String {
    val txObjects = items.map { item ->
        val txCurrency = CurrencyCode.fromWire(item.currencyCode.ifBlank { currency.code })
        JsonObject(
            mapOf(
                "id" to JsonPrimitive(item.idHex),
                "logical_date" to JsonPrimitive(item.logicalDate),
                "occurred_at_utc" to JsonPrimitive(item.occurredAtUtc),
                "merchant" to JsonPrimitive(item.merchantName),
                "category" to JsonPrimitive(item.category),
                "source" to JsonPrimitive(item.source),
                "card_last4" to (item.cardLast4?.let { JsonPrimitive(it) } ?: JsonNull),
                "amount_minor" to JsonPrimitive(item.amountMinor),
                "home_amount_minor" to JsonPrimitive(item.homeAmountMinor),
                "amount_formatted" to JsonPrimitive(MoneyFormatter.format(item.homeAmountMinor, txCurrency)),
                "currency" to JsonPrimitive(txCurrency.code),
                "entry_type" to JsonPrimitive(item.entryType),
                "status" to JsonPrimitive(item.status),
                "is_excluded_large" to JsonPrimitive(item.isExcludedLarge),
                "notes" to (item.notes?.let { JsonPrimitive(it) } ?: JsonNull),
            ),
        )
    }
    return JsonObject(
        mapOf(
            "exported_at_utc" to JsonPrimitive(exportedAtUtc),
            "primary_currency" to JsonPrimitive(currency.code),
            "transaction_count" to JsonPrimitive(items.size),
            "transactions" to JsonArray(txObjects),
        ),
    ).toString()
}
