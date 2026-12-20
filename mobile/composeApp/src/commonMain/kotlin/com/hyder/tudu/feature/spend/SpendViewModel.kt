package com.hyder.tudu.feature.spend

import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TransactionMetadata
import com.hyder.tudu.data.local.BudgetAllocationEntity
import com.hyder.tudu.data.local.MonthlyMetricRollupEntity
import com.hyder.tudu.data.local.TransactionEntity
import com.hyder.tudu.data.local.TransactionSplitEntity
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.BudgetCategorySplitInput
import com.hyder.tudu.shared.BudgetEngine
import com.hyder.tudu.shared.BudgetTransactionInput
import com.hyder.tudu.shared.MonthlyBudgetConfig
import com.hyder.tudu.shared.SpendStatsResult
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.UuidV7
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

enum class SpendTabMode(val label: String) {
    LEDGER("Ledger"),
    STATS("Stats"),
}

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
    val tabMode: SpendTabMode = SpendTabMode.LEDGER,
    val horizon: SpendHorizon = SpendHorizon.DAY,
    val selectedMonthKey: String = "2026-12",
    val todayLogicalDate: String = "2026-12-14",
    val activeDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    val budgetModeWire: String = "MONTHLY",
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
    private val archivePagerFactory: (() -> ArchivePager?)? = null,
    private val clockUtcMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val tzIana: String = Temporal.DEFAULT_TZ_IANA,
) {
    private val _inputs = MutableStateFlow(SpendInputs(preferences = preferencesStore.load()))
    private val preferences: UserPreferencesSnapshot
        get() = _inputs.value.preferences

    private var activeArchivePager: ArchivePager? = null
    private var statsJob: Job? = null
    private val inboxMutex = Mutex()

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
            ) { txs, splits, allocs, rollups ->
                SpendDbSnapshot(
                    transactions = txs,
                    pending = txs.filter { it.status == "PENDING_INBOX" },
                    splits = splits,
                    allocations = allocs,
                    rollups = rollups,
                )
            }.collect { snap ->
                _inputs.update {
                    it.copy(
                        transactions = snap.transactions,
                        pendingTransactions = snap.pending,
                        splits = snap.splits,
                        budgetAllocations = snap.allocations,
                        monthlyRollups = snap.rollups,
                    )
                }
                recomputeState()
                if (_uiState.value.tabMode == SpendTabMode.STATS) {
                    refreshStats()
                }
            }
        }
        refreshInbox()
    }

    fun setTabMode(mode: SpendTabMode) {
        if (_uiState.value.tabMode == mode) return
        _uiState.update { it.copy(tabMode = mode) }
        if (mode == SpendTabMode.STATS) {
            refreshStats()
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
        currencyCode: String = "CAD",
        cardLast4: String? = null,
    ) {
        val cleanMerchant = merchantName.trim()
        if (cleanMerchant.isEmpty() || amountMinor <= 0L) return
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
                )
            }.onSuccess { saved ->
                val formatted = formatCadMinor(saved.homeAmountMinor)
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
            _uiState.update { it.copy(statsLoading = true) }
            val result = runCatching {
                repository.loadMonthlyStats(
                    monthKey = current.selectedMonthKey,
                    includeExcluded = current.statsIncludeExcluded,
                    defaultMonthlyBudgetMinor = current.monthlyBudgetMinor,
                    defaultActiveDaysMask = current.activeDaysMask,
                    budgetLocked = current.budgetLocked,
                    largePurchaseThresholdMinor = preferences.largePurchaseThresholdMinor,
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

        // Budget allocation strictly for selectedMonth
        val monthAllocs = inputs.budgetAllocations.filter { it.monthKey == selectedMonth }
        val currentBudgetMinor = monthAllocs.sumOf { it.currentAssignedMinor }
        val initialBudgetMinor = if (monthAllocs.isNotEmpty()) {
            monthAllocs.sumOf { it.initialAssignedMinor }
        } else {
            currentBudgetMinor
        }
        val activeDaysMask = monthAllocs.firstOrNull()?.activeDaysMask ?: prefs.defaultActiveDaysMask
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
            ),
            transactions = monthBudgetInputs,
        )

        val monthDays = Temporal.daysInMonth(selectedMonth)
        val asOfDate = when {
            today.startsWith(selectedMonth) -> today
            selectedMonth < today.take(7) -> monthDays.last()
            else -> monthDays.first()
        }
        val todaySafe = BudgetEngine.computeTodaySafeToSpend(rollover, asOfDate)
        val asOfIndex = rollover.daily.indexOfFirst { it.date == asOfDate }.coerceAtLeast(0)
        val asOfRow = rollover.daily.getOrNull(asOfIndex)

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
                budgetModeWire = prefs.defaultBudgetModeWire,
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
        val transactions: List<TransactionEntity> = emptyList(),
        val pendingTransactions: List<TransactionEntity> = emptyList(),
        val splits: List<TransactionSplitEntity> = emptyList(),
        val budgetAllocations: List<BudgetAllocationEntity> = emptyList(),
        val monthlyRollups: List<MonthlyMetricRollupEntity> = emptyList(),
        val reviewPairs: List<InboxPairDto> = emptyList(),
        val dismissedOverrunMonths: Set<String> = emptySet(),
    )

    private data class SpendDbSnapshot(
        val transactions: List<TransactionEntity>,
        val pending: List<TransactionEntity>,
        val splits: List<TransactionSplitEntity>,
        val allocations: List<BudgetAllocationEntity>,
        val rollups: List<MonthlyMetricRollupEntity>,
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
    val labels = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val active = (0..6).filter { (activeDaysMask and (1 shl it)) != 0 }.map { labels[it] }
    return if (active.isEmpty()) "Mon–Fri" else active.joinToString(", ")
}
