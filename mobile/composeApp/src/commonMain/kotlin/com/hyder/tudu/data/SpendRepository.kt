package com.hyder.tudu.data

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import com.hyder.tudu.data.local.BudgetAllocationEntity
import com.hyder.tudu.data.local.EnvelopeEntity
import com.hyder.tudu.data.local.MonthlyMetricRollupEntity
import com.hyder.tudu.data.local.RawNotificationOutboxEntity
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TransactionEntity
import com.hyder.tudu.data.local.TransactionSplitEntity
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.data.local.UserMerchantRuleEntity
import com.hyder.tudu.shared.BudgetCategorySplitInput
import com.hyder.tudu.shared.BudgetEngine
import com.hyder.tudu.shared.BudgetTransactionInput
import com.hyder.tudu.shared.MonthlyBudgetConfig
import com.hyder.tudu.shared.OverspendHandling
import com.hyder.tudu.shared.SixMonthColumnItem
import com.hyder.tudu.shared.SpendStatsResult
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.ApproveInboxTransactionRequestDto
import com.hyder.tudu.shared.sync.CibcCsvImportResponseDto
import com.hyder.tudu.shared.sync.InboxPairResolutionResponseDto
import com.hyder.tudu.shared.sync.InboxResponseDto
import com.hyder.tudu.shared.sync.SpendResetResult
import com.hyder.tudu.shared.sync.SpendTransactionDto
import com.hyder.tudu.shared.sync.SplitItemInputDto
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

val CORE_SPEND_CATEGORIES: List<String> = listOf(
    "Groceries",
    "Dining & Coffee",
    "Transit & Auto",
    "Shopping",
    "Subscriptions",
    "Utilities & Bills",
    "Health & Pharmacy",
    "Entertainment",
    "Travel",
    "Personal Care",
    "Other",
)

/**
 * Typed wrapper around `TransactionEntity.metadataJson` that preserves unknown JSON fields
 * written by the server categorization/dedup pipeline.
 */
data class TransactionMetadata(
    val merchantName: String? = null,
    val category: String? = null,
    val source: String? = null,
    val cardLast4: String? = null,
    val pairId: String? = null,
    val mergedFromId: String? = null,
    val largePurchaseFlagged: Boolean? = null,
    val holdWarning: Boolean? = null,
    val rawTitle: String? = null,
    val rawBody: String? = null,
    val extraFields: Map<String, JsonElement> = emptyMap(),
) {
    fun encode(): String {
        val out = LinkedHashMap<String, JsonElement>(extraFields)
        if (merchantName != null) {
            out["merchant_name"] = JsonPrimitive(merchantName)
            out["canonical_merchant"] = JsonPrimitive(merchantName)
        }
        if (category != null) out["category"] = JsonPrimitive(category)
        if (source != null) out["source"] = JsonPrimitive(source)
        if (cardLast4 != null) out["card_last4"] = JsonPrimitive(cardLast4)
        if (pairId != null) out["pair_id"] = JsonPrimitive(pairId)
        if (mergedFromId != null) out["merged_from_id"] = JsonPrimitive(mergedFromId)
        if (largePurchaseFlagged != null) out["large_purchase_flagged"] = JsonPrimitive(largePurchaseFlagged)
        if (holdWarning != null) out["hold_warning"] = JsonPrimitive(holdWarning)
        if (rawTitle != null) out["raw_title"] = JsonPrimitive(rawTitle)
        if (rawBody != null) out["raw_body"] = JsonPrimitive(rawBody)
        return JsonObject(out).toString()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val managedKeys = setOf(
            "merchant_name",
            "category",
            "source",
            "card_last4",
            "pair_id",
            "merged_from_id",
            "large_purchase_flagged",
            "hold_warning",
            "raw_title",
            "raw_body",
        )

        fun parse(raw: String?): TransactionMetadata {
            if (raw.isNullOrBlank()) return TransactionMetadata()
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: return TransactionMetadata()

            fun str(key: String): String? = (obj[key] as? JsonPrimitive)?.contentOrNull
            fun bool(key: String): Boolean? = (obj[key] as? JsonPrimitive)?.booleanOrNull

            val resolvedMerchant = str("merchant_name")
                ?: str("canonical_merchant")
                ?: str("normalized_merchant")
                ?: str("raw_merchant")

            val extras = obj.filterKeys { it !in managedKeys }
            return TransactionMetadata(
                merchantName = resolvedMerchant,
                category = str("category"),
                source = str("source"),
                cardLast4 = str("card_last4"),
                pairId = str("pair_id"),
                mergedFromId = str("merged_from_id"),
                largePurchaseFlagged = bool("large_purchase_flagged"),
                holdWarning = bool("hold_warning"),
                rawTitle = str("raw_title"),
                rawBody = str("raw_body"),
                extraFields = extras,
            )
        }
    }
}

data class RawCaptureLogEntry(
    val id: String,
    val payloadSha256: String,
    val source: String,
    val packageName: String,
    val channelId: String?,
    val title: String?,
    val body: String?,
    val postedAtUtc: Long,
    val status: String,
    val isLocalOnly: Boolean,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val linkedTransactionId: String? = null,
)

@OptIn(ExperimentalTime::class)
class SpendRepository(
    private val db: TuduDatabase,
    private val localStore: RoomSyncLocalStore,
    private val apiClientProvider: () -> TuduSyncApiClient? = { null },
    private val syncTrigger: SyncTrigger? = null,
    private val clockUtcMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    fun observeActiveTransactions(): Flow<List<TransactionEntity>> =
        db.spendDao().observeActiveTransactions()

    fun observePendingInboxTransactions(): Flow<List<TransactionEntity>> =
        db.spendDao().observePendingInboxTransactions()

    fun observeAllSplits(): Flow<List<TransactionSplitEntity>> =
        db.spendDao().observeAllSplits()

    fun observeActiveEnvelopes(): Flow<List<EnvelopeEntity>> =
        db.spendDao().observeActiveEnvelopes()

    fun observeAllActiveBudgetAllocations(): Flow<List<BudgetAllocationEntity>> =
        db.spendDao().observeAllActiveBudgetAllocations()

    fun observeMerchantRules(): Flow<List<UserMerchantRuleEntity>> =
        db.pinnedSyncDao().observeMerchantRules()

    fun observeMonthlyMetricRollups(): Flow<List<MonthlyMetricRollupEntity>> =
        db.pinnedSyncDao().observeMonthlyMetricRollups()

    fun observeLocalRawNotifications(limit: Int = 100): Flow<List<RawNotificationOutboxEntity>> =
        db.rawNotificationOutboxDao().observeRecent(limit)

    /**
     * Logs a manual CAD expense directly to Room + sync_outbox with status APPROVED.
     * Auto-flags large purchases when toggled by the user or when exceeding the threshold / 40% cap.
     */
    suspend fun logManualExpense(
        merchantName: String,
        amountMinor: Long,
        category: String = "Other",
        logicalDate: String? = null,
        tzIana: String = Temporal.DEFAULT_TZ_IANA,
        notes: String? = null,
        isExcludedLarge: Boolean = false,
        largeThresholdMinor: Long = 15_000L,
        monthlyBudgetMinor: Long = 0L,
        cutoffHour: Int = Temporal.DEFAULT_CUTOFF_HOUR,
        currencyCode: String = "CAD",
        cardLast4: String? = null,
        source: String = "MANUAL",
    ): TransactionEntity {
        val cleanMerchant = merchantName.trim()
        require(cleanMerchant.isNotEmpty()) { "Merchant name must not be blank" }
        require(amountMinor > 0L) { "Expense amount must be positive integer cents" }

        val nowUtc = clockUtcMs()
        val resolvedLogicalDate = logicalDate?.takeIf { it.isNotBlank() }
            ?: Temporal.computeLogicalDate(nowUtc, tzIana, cutoffHour)
        val monthKey = resolvedLogicalDate.take(7)

        val effectiveMonthBudget = if (monthlyBudgetMinor > 0L) {
            monthlyBudgetMinor
        } else {
            db.spendDao().getBudgetAllocationsForMonth(monthKey).sumOf { it.currentAssignedMinor }
        }

        val autoExcluded = BudgetEngine.shouldAutoExcludeLargePurchase(
            amountMinor = amountMinor,
            monthlyBudgetMinor = effectiveMonthBudget,
            thresholdMinor = largeThresholdMinor,
        )
        val finalExcluded = isExcludedLarge || autoExcluded
        val cleanCategory = category.trim().ifEmpty { "Other" }
        val cleanCurrency = currencyCode.trim().uppercase().ifEmpty { "CAD" }
        val cleanCardLast4 = cardLast4?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedMerchant = normalizeMerchantKey(cleanMerchant)

        val cleanSource = source.trim().ifEmpty { "MANUAL" }
        val metadata = TransactionMetadata(
            merchantName = cleanMerchant,
            category = cleanCategory,
            source = cleanSource,
            cardLast4 = cleanCardLast4,
            largePurchaseFlagged = autoExcluded,
            extraFields = mapOf("normalized_merchant" to JsonPrimitive(normalizedMerchant)),
        )

        val operatingEnvelope = db.spendDao().listActiveEnvelopes()
            .firstOrNull { it.envelopeKind == "operating" }

        val entity = TransactionEntity(
            id = UuidV7.generateBytes(nowUtc),
            envelopeId = operatingEnvelope?.id,
            merchantId = normalizedMerchant.ifEmpty { null },
            entryType = "PURCHASE",
            txKind = "EXPENSE",
            amountMinor = amountMinor,
            currencyCode = cleanCurrency,
            homeAmountMinor = amountMinor,
            isDiscretionary = 1,
            isExcludedLarge = if (finalExcluded) 1 else 0,
            status = "APPROVED",
            fxStatus = if (cleanCurrency == "CAD") "DOMESTIC" else "FOREIGN_PENDING",
            occurredAtUtc = nowUtc,
            tzIana = tzIana,
            logicalDate = resolvedLogicalDate,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            metadataJson = metadata.encode(),
            version = 1,
            serverSeq = 0L,
            syncState = "pending",
            deletedAtUtc = null,
        )

        val committed = localStore.commitTransactionWithOutbox(entity, nowUtc = nowUtc)
        syncTrigger?.requestImmediateSync()
        return committed
    }

    suspend fun updateTransaction(
        txIdBytes: ByteArray,
        merchantName: String? = null,
        category: String? = null,
        notes: String? = null,
        isExcludedLarge: Boolean? = null,
        saveMerchantRule: Boolean = false,
        clearNotes: Boolean = false,
    ): TransactionEntity? {
        val existing = db.spendDao().getTransactionById(txIdBytes) ?: return null
        val nowUtc = clockUtcMs()
        val parsedMeta = TransactionMetadata.parse(existing.metadataJson)
        val existingNormalized = (parsedMeta.extraFields["normalized_merchant"] as? JsonPrimitive)
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val nextMerchant = merchantName?.trim()?.takeIf { it.isNotEmpty() } ?: parsedMeta.merchantName
        val nextCategory = category?.trim()?.takeIf { it.isNotEmpty() } ?: parsedMeta.category
        val merchantChanged = merchantName != null &&
            !merchantName.trim().equals(parsedMeta.merchantName?.trim().orEmpty(), ignoreCase = true)
        val nextNormalized = if (!merchantChanged && existingNormalized != null) {
            existingNormalized
        } else {
            nextMerchant?.let { normalizeMerchantKey(it) }?.takeIf { it.isNotEmpty() }
        }

        val nextExtra = parsedMeta.extraFields.toMutableMap()
        if (nextNormalized != null) {
            nextExtra["normalized_merchant"] = JsonPrimitive(nextNormalized)
        }

        val updatedMeta = parsedMeta.copy(
            merchantName = nextMerchant,
            category = nextCategory,
            extraFields = nextExtra,
        )

        val nextNotes = when {
            clearNotes -> null
            notes != null -> notes.trim().takeIf { it.isNotEmpty() }
            else -> existing.notes
        }

        val updated = existing.copy(
            merchantId = nextNormalized ?: existing.merchantId,
            notes = nextNotes,
            isExcludedLarge = isExcludedLarge?.let { if (it) 1 else 0 } ?: existing.isExcludedLarge,
            metadataJson = updatedMeta.encode(),
        )

        val committed = localStore.commitTransactionWithOutbox(updated, nowUtc = nowUtc)

        if (saveMerchantRule && !nextNormalized.isNullOrBlank() && !nextCategory.isNullOrBlank()) {
            upsertLocalMerchantRule(
                normalizedMerchant = nextNormalized,
                coreCategory = nextCategory,
                nowUtc = nowUtc,
            )
        }

        syncTrigger?.requestImmediateSync()
        return committed
    }

    suspend fun softDeleteTransaction(txIdBytes: ByteArray): TransactionEntity? {
        val existing = db.spendDao().getTransactionById(txIdBytes) ?: return null
        val nowUtc = clockUtcMs()
        val committed = localStore.commitTransactionWithOutbox(
            tx = existing.copy(deletedAtUtc = nowUtc),
            nowUtc = nowUtc,
            op = "delete",
        )
        syncTrigger?.requestImmediateSync()
        return committed
    }

    /**
     * Validates that non-empty split amounts sum exactly to `abs(homeAmountMinor)`,
     * updates local `transaction_splits`, and pushes to `/api/v1/transactions/:id/splits` when online.
     */
    suspend fun saveSplits(
        txIdBytes: ByteArray,
        splits: List<Pair<String, Long>>,
    ): Result<List<TransactionSplitEntity>> {
        val existing = db.spendDao().getTransactionById(txIdBytes)
            ?: return Result.failure(IllegalArgumentException("Transaction not found"))

        val expectedMinor = abs(existing.homeAmountMinor)
        if (splits.isNotEmpty()) {
            if (splits.any { it.first.isBlank() || it.second <= 0L }) {
                return Result.failure(
                    IllegalArgumentException("Every split must have a non-empty category and positive amount"),
                )
            }
            val actualMinor = splits.sumOf { it.second }
            if (actualMinor != expectedMinor) {
                return Result.failure(
                    IllegalArgumentException(
                        "Split amounts ($actualMinor) must equal transaction amount ($expectedMinor)",
                    ),
                )
            }
        }

        val nowUtc = clockUtcMs()
        val localEntities = splits.mapIndexed { idx, (cat, amt) ->
            TransactionSplitEntity(
                id = UuidV7.generateBytes(nowUtc + idx),
                transactionId = existing.id,
                categoryId = cat.trim(),
                amountMinor = amt,
                logicalDate = existing.logicalDate,
                serverSeq = existing.serverSeq,
                syncState = "pending",
            )
        }

        localStore.replaceTransactionSplitsLocal(existing.id, localEntities)

        val apiClient = apiClientProvider()
        if (apiClient != null) {
            val txIdStr = UuidV7.formatBytes(existing.id)
            val inputDtos = localEntities.map { s ->
                SplitItemInputDto(
                    id = UuidV7.formatBytes(s.id),
                    categoryId = s.categoryId,
                    amountMinor = s.amountMinor,
                )
            }
            val remote = runCatching { apiClient.putTransactionSplits(txIdStr, inputDtos) }.getOrNull()
            if (remote != null) {
                val syncedEntities = remote.splits.mapNotNull { dto ->
                    if (!UuidV7.isValid(dto.id)) return@mapNotNull null
                    TransactionSplitEntity(
                        id = UuidV7.parseToBytes(dto.id),
                        transactionId = existing.id,
                        categoryId = dto.categoryId,
                        amountMinor = dto.amountMinor,
                        logicalDate = existing.logicalDate,
                        serverSeq = existing.serverSeq,
                        syncState = "synced",
                    )
                }
                localStore.replaceTransactionSplitsLocal(existing.id, syncedEntities)
                return Result.success(syncedEntities)
            }
        }

        syncTrigger?.requestImmediateSync()
        return Result.success(localEntities)
    }

    /**
     * Ensures a default `"Operating Budget"` envelope exists and creates or updates the
     * `BudgetAllocationEntity` strictly for [monthKey] (never mutating any other month).
     */
    suspend fun saveMonthlyBudget(
        monthKey: String,
        budgetMinor: Long,
        activeDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
        modeWire: String = "MONTHLY",
    ): BudgetAllocationEntity {
        require(budgetMinor >= 0L) { "Budget amount must be non-negative integer cents" }
        val days = Temporal.daysInMonth(monthKey)
        val effectiveMask = if (activeDaysMask == 0) Temporal.ACTIVE_DAYS_MON_FRI else activeDaysMask
        val nowUtc = clockUtcMs()

        val operatingEnvelope = ensureOperatingEnvelope(modeWire = modeWire, nowUtc = nowUtc)
        val existingForMonth = db.spendDao().getBudgetAllocationsForMonth(monthKey)
            .firstOrNull { it.envelopeId.contentEquals(operatingEnvelope.id) }
            ?: db.spendDao().getBudgetAllocationsForMonth(monthKey).firstOrNull()

        val entity = if (existingForMonth != null) {
            val initial = if (existingForMonth.initialAssignedMinor > 0L) {
                existingForMonth.initialAssignedMinor
            } else {
                budgetMinor
            }
            existingForMonth.copy(
                initialAssignedMinor = initial,
                currentAssignedMinor = budgetMinor,
                activeDaysMask = effectiveMask,
            )
        } else {
            BudgetAllocationEntity(
                id = UuidV7.generateBytes(nowUtc + 1L),
                envelopeId = operatingEnvelope.id,
                monthKey = monthKey,
                startDate = days.first(),
                endDate = days.last(),
                currencyCode = "CAD",
                initialAssignedMinor = budgetMinor,
                currentAssignedMinor = budgetMinor,
                activeDaysMask = effectiveMask,
                version = 1,
                serverSeq = 0L,
                syncState = "pending",
                deletedAtUtc = null,
            )
        }

        val committed = localStore.commitBudgetAllocationWithOutbox(entity, nowUtc = nowUtc + 1L)
        syncTrigger?.requestImmediateSync()
        return committed
    }

    /**
     * Persists pinned monthly settlement metrics to `monthly_metric_rollups` so settled month totals
     * survive the 95-day local eviction window.
     */
    suspend fun settleMonth(
        monthKey: String,
        rolloverMinor: Long,
        bankedSavingsMinor: Long,
        netSpendMinor: Long,
        budgetMinor: Long,
    ) {
        val nowUtc = clockUtcMs()
        val summaryJson = JsonObject(
            mapOf(
                "rollover_minor" to JsonPrimitive(rolloverMinor),
                "banked_savings_minor" to JsonPrimitive(bankedSavingsMinor),
                "net_spend_minor" to JsonPrimitive(netSpendMinor),
                "budget_minor" to JsonPrimitive(budgetMinor),
                "settled_at_utc" to JsonPrimitive(nowUtc),
            ),
        ).toString()

        db.pinnedSyncDao().upsertMonthlyMetricRollups(
            listOf(
                MonthlyMetricRollupEntity(
                    monthKey = monthKey,
                    metricKey = ROLLUP_OPERATING_SPEND,
                    valueMinor = netSpendMinor,
                    valueJson = null,
                    updatedAtUtc = nowUtc,
                ),
                MonthlyMetricRollupEntity(
                    monthKey = monthKey,
                    metricKey = ROLLUP_BUDGET,
                    valueMinor = budgetMinor,
                    valueJson = null,
                    updatedAtUtc = nowUtc,
                ),
                MonthlyMetricRollupEntity(
                    monthKey = monthKey,
                    metricKey = ROLLUP_ROLLOVER,
                    valueMinor = rolloverMinor,
                    valueJson = null,
                    updatedAtUtc = nowUtc,
                ),
                MonthlyMetricRollupEntity(
                    monthKey = monthKey,
                    metricKey = ROLLUP_BANKED_SAVINGS,
                    valueMinor = bankedSavingsMinor,
                    valueJson = null,
                    updatedAtUtc = nowUtc,
                ),
                MonthlyMetricRollupEntity(
                    monthKey = monthKey,
                    metricKey = ROLLUP_MONTH_SETTLED,
                    valueMinor = 1L,
                    valueJson = summaryJson,
                    updatedAtUtc = nowUtc,
                ),
            ),
        )
    }

    // --- Pending Inbox Operations (server-first when online, offline-graceful fallback) ---

    suspend fun refreshInbox(): Result<InboxResponseDto> {
        val apiClient = apiClientProvider()
            ?: return Result.failure(IllegalStateException("Tudu server endpoint is not configured"))

        return runCatching {
            val response = apiClient.fetchInbox()
            upsertRemoteTransactions(response.items)
            response
        }
    }

    suspend fun approveAll(): Result<Int> {
        val apiClient = apiClientProvider()
        if (apiClient != null) {
            val remote = runCatching { apiClient.approveAllInbox() }
            if (remote.isSuccess) {
                val resp = remote.getOrThrow()
                for (idStr in resp.approvedIds) {
                    if (!UuidV7.isValid(idStr)) continue
                    val idBytes = UuidV7.parseToBytes(idStr)
                    val existing = db.spendDao().getTransactionById(idBytes) ?: continue
                    if (db.syncOutboxDao().countUnackedForEntity(idBytes) == 0) {
                        db.spendDao().upsertTransaction(
                            existing.copy(
                                status = "APPROVED",
                                version = existing.version + 1,
                                syncState = "synced",
                            ),
                        )
                    }
                }
                syncTrigger?.requestImmediateSync()
                return Result.success(resp.approvedCount)
            }
        }

        // Offline fallback: approve all local pending inbox transactions via outbox
        val localPending = db.spendDao().observePendingInboxTransactions().first()
        val nowUtc = clockUtcMs()
        for ((idx, tx) in localPending.withIndex()) {
            localStore.commitTransactionWithOutbox(
                tx = tx.copy(status = "APPROVED"),
                nowUtc = nowUtc + idx,
            )
        }
        if (localPending.isNotEmpty()) {
            syncTrigger?.requestImmediateSync()
        }
        return Result.success(localPending.size)
    }

    suspend fun approveTransaction(
        txIdBytes: ByteArray,
        category: String? = null,
        isExcludedLarge: Boolean? = null,
        saveMerchantRule: Boolean = false,
        splits: List<Pair<String, Long>>? = null,
    ): Result<TransactionEntity?> {
        val existing = db.spendDao().getTransactionById(txIdBytes)
        if (splits != null && splits.isNotEmpty() && existing != null) {
            val expectedMinor = abs(existing.homeAmountMinor)
            val actualMinor = splits.sumOf { it.second }
            if (splits.any { it.first.isBlank() || it.second <= 0L } || actualMinor != expectedMinor) {
                return Result.failure(
                    IllegalArgumentException(
                        "Split amounts ($actualMinor) must equal transaction amount ($expectedMinor)",
                    ),
                )
            }
        }

        val nowUtc = clockUtcMs()
        val txIdStr = UuidV7.formatBytes(txIdBytes)
        val cleanCategory = category?.trim()?.takeIf { it.isNotEmpty() }

        val apiClient = apiClientProvider()
        if (apiClient != null) {
            val splitDtos = splits?.mapIndexed { idx, (cat, amt) ->
                SplitItemInputDto(
                    id = UuidV7.generate(nowUtc + idx),
                    categoryId = cat.trim(),
                    amountMinor = amt,
                )
            }
            val remote = runCatching {
                apiClient.approveInboxTransaction(
                    transactionId = txIdStr,
                    request = ApproveInboxTransactionRequestDto(
                        category = cleanCategory,
                        isExcludedLarge = isExcludedLarge,
                        saveMerchantRule = saveMerchantRule,
                        splits = splitDtos,
                    ),
                )
            }
            if (remote.isSuccess) {
                val serverTx = remote.getOrNull()?.transaction
                val savedEntity = if (serverTx != null) {
                    val entity = serverTx.toEntity(syncState = "synced")
                    db.spendDao().upsertTransaction(entity)
                    entity
                } else {
                    existing?.copy(
                        status = "APPROVED",
                        isExcludedLarge = isExcludedLarge?.let { if (it) 1 else 0 } ?: existing.isExcludedLarge,
                        syncState = "synced",
                    )?.also { db.spendDao().upsertTransaction(it) }
                }

                if (splits != null && savedEntity != null) {
                    val localSplitRows = splits.mapIndexed { idx, (cat, amt) ->
                        TransactionSplitEntity(
                            id = splitDtos?.getOrNull(idx)?.id?.let { UuidV7.parseToBytes(it) }
                                ?: UuidV7.generateBytes(nowUtc + idx),
                            transactionId = savedEntity.id,
                            categoryId = cat.trim(),
                            amountMinor = amt,
                            logicalDate = savedEntity.logicalDate,
                            serverSeq = savedEntity.serverSeq,
                            syncState = "synced",
                        )
                    }
                    localStore.replaceTransactionSplitsLocal(savedEntity.id, localSplitRows)
                }

                if (saveMerchantRule && savedEntity != null && cleanCategory != null) {
                    val norm = resolveNormalizedMerchant(savedEntity)
                    if (!norm.isNullOrBlank()) {
                        // Server already persisted the merchant rule in approveInboxTransaction;
                        // cache locally without enqueueing a duplicate second sync_outbox mutation.
                        val existingRule = db.pinnedSyncDao().listMerchantRules()
                            .firstOrNull { it.normalizedMerchant.equals(norm, ignoreCase = true) }
                        db.pinnedSyncDao().upsertMerchantRule(
                            UserMerchantRuleEntity(
                                id = existingRule?.id ?: UuidV7.generateBytes(nowUtc),
                                normalizedMerchant = norm,
                                instrumentId = existingRule?.instrumentId,
                                amountBucket = existingRule?.amountBucket,
                                coreCategory = cleanCategory,
                                subcategory = existingRule?.subcategory,
                                updatedAtUtc = nowUtc,
                            ),
                        )
                    }
                }

                syncTrigger?.requestImmediateSync()
                return Result.success(savedEntity)
            }
        }

        // Offline fallback
        if (existing == null) {
            return Result.failure(IllegalStateException("Transaction not found locally while offline"))
        }

        val parsedMeta = TransactionMetadata.parse(existing.metadataJson)
        val updatedMeta = parsedMeta.copy(category = cleanCategory ?: parsedMeta.category)
        val committed = localStore.commitTransactionWithOutbox(
            tx = existing.copy(
                status = "APPROVED",
                isExcludedLarge = isExcludedLarge?.let { if (it) 1 else 0 } ?: existing.isExcludedLarge,
                metadataJson = updatedMeta.encode(),
            ),
            nowUtc = nowUtc,
        )

        if (splits != null) {
            val localSplitRows = splits.mapIndexed { idx, (cat, amt) ->
                TransactionSplitEntity(
                    id = UuidV7.generateBytes(nowUtc + idx + 1L),
                    transactionId = committed.id,
                    categoryId = cat.trim(),
                    amountMinor = amt,
                    logicalDate = committed.logicalDate,
                    serverSeq = committed.serverSeq,
                    syncState = "pending",
                )
            }
            localStore.replaceTransactionSplitsLocal(committed.id, localSplitRows)
        }

        if (saveMerchantRule && !updatedMeta.category.isNullOrBlank()) {
            val norm = resolveNormalizedMerchant(committed)
            if (!norm.isNullOrBlank()) {
                upsertLocalMerchantRule(norm, updatedMeta.category, nowUtc)
            }
        }

        syncTrigger?.requestImmediateSync()
        return Result.success(committed)
    }

    suspend fun dismissTransaction(
        txIdBytes: ByteArray,
        reason: String? = null,
    ): Result<TransactionEntity?> {
        val existing = db.spendDao().getTransactionById(txIdBytes)
        val txIdStr = UuidV7.formatBytes(txIdBytes)
        val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }

        val apiClient = apiClientProvider()
        if (apiClient != null) {
            val remote = runCatching { apiClient.dismissInboxTransaction(txIdStr, cleanReason) }
            if (remote.isSuccess) {
                val serverTx = remote.getOrNull()?.transaction
                val savedEntity = if (serverTx != null) {
                    val entity = serverTx.toEntity(syncState = "synced")
                    db.spendDao().upsertTransaction(entity)
                    entity
                } else {
                    existing?.copy(status = "DISMISSED", syncState = "synced")
                        ?.also { db.spendDao().upsertTransaction(it) }
                }
                syncTrigger?.requestImmediateSync()
                return Result.success(savedEntity)
            }
        }

        if (existing == null) {
            return Result.failure(IllegalStateException("Transaction not found locally while offline"))
        }

        val nowUtc = clockUtcMs()
        val nextNotes = if (cleanReason != null) {
            if (existing.notes.isNullOrBlank()) cleanReason else "${existing.notes}\n$cleanReason"
        } else {
            existing.notes
        }
        val committed = localStore.commitTransactionWithOutbox(
            tx = existing.copy(status = "DISMISSED", notes = nextNotes),
            nowUtc = nowUtc,
        )
        syncTrigger?.requestImmediateSync()
        return Result.success(committed)
    }

    suspend fun resolvePair(
        pairId: String,
        pairAction: String,
    ): Result<InboxPairResolutionResponseDto> {
        val apiClient = apiClientProvider()
            ?: return Result.failure(IllegalStateException("Server connection required to resolve duplicate pairs"))

        return runCatching {
            val resp = apiClient.resolveInboxPair(pairId, pairAction)
            if (UuidV7.isValid(resp.secondaryTxId)) {
                val secBytes = UuidV7.parseToBytes(resp.secondaryTxId)
                val sec = db.spendDao().getTransactionById(secBytes)
                if (sec != null) {
                    val nextStatus = when (pairAction) {
                        "merge" -> "MERGED_SECONDARY"
                        "dismiss" -> "DISMISSED"
                        else -> sec.status
                    }
                    if (nextStatus != sec.status) {
                        db.spendDao().upsertTransaction(
                            sec.copy(status = nextStatus, version = sec.version + 1, syncState = "synced"),
                        )
                    }
                }
            }
            refreshInbox().fold(onSuccess = {}, onFailure = {})
            syncTrigger?.requestImmediateSync()
            resp
        }
    }

    suspend fun unmergeTransaction(
        txIdOrPairId: String,
    ): Result<InboxPairResolutionResponseDto> {
        val apiClient = apiClientProvider()
            ?: return Result.failure(IllegalStateException("Server connection required to unmerge transactions"))

        return runCatching {
            val resp = apiClient.unmergeInboxTransaction(txIdOrPairId)
            for (txIdStr in listOf(resp.primaryTxId, resp.secondaryTxId)) {
                if (!UuidV7.isValid(txIdStr)) continue
                val bytes = UuidV7.parseToBytes(txIdStr)
                val local = db.spendDao().getTransactionById(bytes) ?: continue
                db.spendDao().upsertTransaction(
                    local.copy(status = "PENDING_INBOX", version = local.version + 1, syncState = "synced"),
                )
            }
            refreshInbox().fold(onSuccess = {}, onFailure = {})
            syncTrigger?.requestImmediateSync()
            resp
        }
    }

    // --- Stats, Raw Log, and CSV Import ---

    suspend fun loadMonthlyStats(
        monthKey: String,
        includeExcluded: Boolean = false,
        defaultMonthlyBudgetMinor: Long = 0L,
        defaultActiveDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
        budgetLocked: Boolean = false,
        largePurchaseThresholdMinor: Long = 15_000L,
        rolloverEnabled: Boolean = true,
        rolloverCeilingMinor: Long? = null,
        overspendHandling: OverspendHandling = OverspendHandling.DEDUCT_NEXT_DAY,
    ): SpendStatsResult {
        val apiClient = apiClientProvider()
        if (apiClient != null) {
            val remote = runCatching {
                apiClient.fetchMonthlyStats(month = monthKey, includeExcluded = includeExcluded).toDomain()
            }.getOrNull()
            if (remote != null) {
                return if (budgetLocked && !remote.hero.budgetLocked) {
                    remote.copy(hero = remote.hero.copy(budgetLocked = true))
                } else {
                    remote
                }
            }
        }

        return computeLocalMonthlyStats(
            monthKey = monthKey,
            includeExcluded = includeExcluded,
            defaultMonthlyBudgetMinor = defaultMonthlyBudgetMinor,
            defaultActiveDaysMask = defaultActiveDaysMask,
            budgetLocked = budgetLocked,
            largePurchaseThresholdMinor = largePurchaseThresholdMinor,
            rolloverEnabled = rolloverEnabled,
            rolloverCeilingMinor = rolloverCeilingMinor,
            overspendHandling = overspendHandling,
        )
    }

    suspend fun listAllTransactionsForExport(): List<TransactionEntity> =
        db.spendDao().listAllActiveTransactions()

    suspend fun saveMerchantRule(merchantName: String, category: String) {
        val norm = normalizeMerchantKey(merchantName)
        val cleanCategory = category.trim().ifEmpty { "Other" }
        if (norm.isEmpty()) return
        upsertLocalMerchantRule(
            normalizedMerchant = norm,
            coreCategory = cleanCategory,
            nowUtc = clockUtcMs(),
        )
        syncTrigger?.requestImmediateSync()
    }

    suspend fun deleteMerchantRule(idBytes: ByteArray) {
        localStore.deleteMerchantRuleWithOutbox(
            idBytes = idBytes,
            nowUtc = clockUtcMs(),
        )
        syncTrigger?.requestImmediateSync()
    }

    /**
     * Clears local Spend transactions, splits, balance checkpoints, and spend rollups strictly
     * on-device without enqueueing any deletions to `sync_outbox`.
     */
    suspend fun clearLocalSpendLedger() {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                db.spendDao().clearAllSplitsLocal()
                db.spendDao().clearAllTransactionsLocal()
                db.pinnedSyncDao().clearAllBalanceCheckpointsLocal()
                db.pinnedSyncDao().clearSpendMetricRollupsLocal()
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    /**
     * Calls `POST /api/v1/spend/reset` on labserver and clears local Spend tables on success.
     */
    suspend fun resetSpendLedgerRemote(): Result<SpendResetResult> {
        val apiClient = apiClientProvider()
            ?: return Result.failure(IllegalStateException("Server connection required to reset spend ledger on labserver"))
        val remote = apiClient.resetSpendLedger()
        if (remote.isSuccess) {
            clearLocalSpendLedger()
        }
        return remote
    }

    suspend fun loadRawNotificationLog(limit: Int = 100): List<RawCaptureLogEntry> {
        val localRows = db.rawNotificationOutboxDao().listRecent(limit)
        val localBySha = localRows.associateBy { it.payloadSha256 }

        val serverEvents = apiClientProvider()?.let { client ->
            runCatching { client.fetchRawNotificationLog(limit = limit).events }.getOrNull()
        }.orEmpty()

        val merged = LinkedHashMap<String, RawCaptureLogEntry>()

        for (ev in serverEvents) {
            val local = localBySha[ev.payloadSha256]
            merged[ev.payloadSha256] = RawCaptureLogEntry(
                id = ev.id,
                payloadSha256 = ev.payloadSha256,
                source = ev.source,
                packageName = ev.packageName,
                channelId = ev.channelId,
                title = ev.rawTitle,
                body = ev.rawBody,
                postedAtUtc = ev.postedAtUtc,
                status = ev.filterStatus,
                isLocalOnly = false,
                attemptCount = local?.attemptCount ?: 0,
                lastError = local?.lastError,
                linkedTransactionId = ev.linkedTransactionId,
            )
        }

        for (local in localRows) {
            if (local.payloadSha256 in merged) continue
            merged[local.payloadSha256] = RawCaptureLogEntry(
                id = local.payloadSha256,
                payloadSha256 = local.payloadSha256,
                source = inferSourceFromPackage(local.packageName),
                packageName = local.packageName,
                channelId = local.channelId,
                title = local.title,
                body = local.body,
                postedAtUtc = local.postedAtUtc,
                status = "local_${local.status}",
                isLocalOnly = true,
                attemptCount = local.attemptCount,
                lastError = local.lastError,
                linkedTransactionId = null,
            )
        }

        return merged.values
            .sortedByDescending { it.postedAtUtc }
            .take(limit)
    }

    suspend fun importCibcCsv(
        csvText: String,
        tzIana: String = Temporal.DEFAULT_TZ_IANA,
    ): Result<CibcCsvImportResponseDto> {
        val apiClient = apiClientProvider()
            ?: return Result.failure(IllegalStateException("Server connection required to import CIBC CSV"))

        return runCatching {
            val resp = apiClient.importCibcCsv(csv = csvText, tzIana = tzIana)
            refreshInbox().fold(onSuccess = {}, onFailure = {})
            syncTrigger?.requestImmediateSync()
            resp
        }
    }

    // --- Internal Helpers ---

    private suspend fun computeLocalMonthlyStats(
        monthKey: String,
        includeExcluded: Boolean,
        defaultMonthlyBudgetMinor: Long,
        defaultActiveDaysMask: Int,
        budgetLocked: Boolean,
        largePurchaseThresholdMinor: Long,
        rolloverEnabled: Boolean = true,
        rolloverCeilingMinor: Long? = null,
        overspendHandling: OverspendHandling = OverspendHandling.DEDUCT_NEXT_DAY,
    ): SpendStatsResult {
        val monthAllocs = db.spendDao().getBudgetAllocationsForMonth(monthKey)
        val initialAssigned = if (monthAllocs.isNotEmpty()) {
            monthAllocs.sumOf { it.initialAssignedMinor }
        } else {
            defaultMonthlyBudgetMinor
        }
        val currentAssigned = if (monthAllocs.isNotEmpty()) {
            monthAllocs.sumOf { it.currentAssignedMinor }
        } else {
            defaultMonthlyBudgetMinor
        }
        val activeMask = monthAllocs.firstOrNull()?.activeDaysMask ?: defaultActiveDaysMask

        val monthTxEntities = db.spendDao().listActiveTransactionsForMonth(monthKey)
        val monthSplitsByTx = db.spendDao().listSplitsForMonth(monthKey)
            .groupBy { UuidV7.formatBytes(it.transactionId) }
        val monthInputs = monthTxEntities.map { it.toBudgetInput(monthSplitsByTx) }

        val sixMonths = Temporal.previousMonths(monthKey, 6)
        val rollupsByMonth = db.pinnedSyncDao().listMonthlyMetricRollups().groupBy { it.monthKey }

        val sixMonthBudgets = LinkedHashMap<String, Long>(6)
        val sixMonthInputs = mutableListOf<BudgetTransactionInput>()
        val txCountByMonth = HashMap<String, Int>()

        for (mk in sixMonths) {
            val allocs = db.spendDao().getBudgetAllocationsForMonth(mk)
            val rollupBudget = rollupsByMonth[mk]?.firstOrNull { it.metricKey == ROLLUP_BUDGET }?.valueMinor
            sixMonthBudgets[mk] = when {
                allocs.isNotEmpty() -> allocs.sumOf { it.currentAssignedMinor }
                rollupBudget != null -> rollupBudget
                mk == monthKey -> currentAssigned
                else -> 0L
            }
            val txs = if (mk == monthKey) monthTxEntities else db.spendDao().listActiveTransactionsForMonth(mk)
            txCountByMonth[mk] = txs.size
            for (tx in txs) {
                sixMonthInputs.add(tx.toBudgetInput(emptyMap()))
            }
        }

        val computed = BudgetEngine.computeMonthlyStats(
            monthKey = monthKey,
            budget = MonthlyBudgetConfig(
                monthKey = monthKey,
                initialAssignedMinor = initialAssigned,
                currentAssignedMinor = currentAssigned,
                activeDaysMask = activeMask,
                budgetLocked = budgetLocked,
                largePurchaseThresholdMinor = largePurchaseThresholdMinor,
                rolloverEnabled = rolloverEnabled,
                rolloverCeilingMinor = rolloverCeilingMinor,
                overspendHandling = overspendHandling,
            ),
            monthTransactions = monthInputs,
            sixMonthBudgets = sixMonthBudgets,
            sixMonthTransactions = sixMonthInputs,
            includeExcluded = includeExcluded,
        )

        // Backfill evicted historical months (>95d old) from pinned monthly_metric_rollups
        val patchedSixMonth = computed.sixMonthComparison.map { col ->
            val hasLocalTxs = (txCountByMonth[col.monthKey] ?: 0) > 0
            if (hasLocalTxs) {
                col
            } else {
                val monthRollups = rollupsByMonth[col.monthKey].orEmpty()
                val opRollup = monthRollups.firstOrNull { it.metricKey == ROLLUP_OPERATING_SPEND }?.valueMinor
                val exclRollup = monthRollups.firstOrNull { it.metricKey == ROLLUP_EXCLUDED_SPEND }?.valueMinor ?: 0L
                val budgetRollup = monthRollups.firstOrNull { it.metricKey == ROLLUP_BUDGET }?.valueMinor
                if (opRollup != null || budgetRollup != null) {
                    val op = opRollup ?: col.operatingSpendMinor
                    val displayed = if (includeExcluded) op + exclRollup else op
                    SixMonthColumnItem(
                        monthKey = col.monthKey,
                        budgetMinor = budgetRollup ?: col.budgetMinor,
                        operatingSpendMinor = op,
                        excludedSpendMinor = exclRollup,
                        displayedSpendMinor = displayed,
                    )
                } else {
                    col
                }
            }
        }

        return computed.copy(sixMonthComparison = patchedSixMonth)
    }

    private suspend fun ensureOperatingEnvelope(modeWire: String, nowUtc: Long): EnvelopeEntity {
        val active = db.spendDao().listActiveEnvelopes()
        val existing = active.firstOrNull { it.envelopeKind == "operating" } ?: active.firstOrNull()
        if (existing != null) return existing

        val rolloverPolicy = if (modeWire.equals("WEEKLY", ignoreCase = true)) {
            "weekly_rollover"
        } else {
            "carry_forward"
        }
        val created = EnvelopeEntity(
            id = UuidV7.generateBytes(nowUtc),
            name = DEFAULT_ENVELOPE_NAME,
            envelopeKind = "operating",
            rolloverPolicy = rolloverPolicy,
            defaultDiscretionary = 1,
            archivedAtUtc = null,
            version = 1,
            serverSeq = 0L,
            syncState = "pending",
            deletedAtUtc = null,
        )
        return localStore.commitEnvelopeWithOutbox(created, nowUtc = nowUtc)
    }

    private suspend fun upsertRemoteTransactions(items: List<SpendTransactionDto>) {
        for (dto in items) {
            if (!UuidV7.isValid(dto.id)) continue
            val idBytes = UuidV7.parseToBytes(dto.id)
            if (db.syncOutboxDao().countUnackedForEntity(idBytes) > 0) continue
            val existing = db.spendDao().getTransactionById(idBytes)
            if (existing != null && existing.version > dto.version) continue
            db.spendDao().upsertTransaction(dto.toEntity(syncState = "synced"))
        }
    }

    private suspend fun upsertLocalMerchantRule(
        normalizedMerchant: String,
        coreCategory: String,
        nowUtc: Long,
    ) {
        val cleanMerchant = normalizedMerchant.trim()
        if (cleanMerchant.isEmpty()) return
        val existingRule = db.pinnedSyncDao().listMerchantRules()
            .firstOrNull { it.normalizedMerchant.equals(cleanMerchant, ignoreCase = true) }
        localStore.commitMerchantRuleWithOutbox(
            rule = UserMerchantRuleEntity(
                id = existingRule?.id ?: UuidV7.generateBytes(nowUtc + 2L),
                normalizedMerchant = cleanMerchant,
                instrumentId = existingRule?.instrumentId,
                amountBucket = existingRule?.amountBucket,
                coreCategory = coreCategory,
                subcategory = existingRule?.subcategory,
                updatedAtUtc = nowUtc,
            ),
            nowUtc = nowUtc,
        )
    }

    private fun resolveNormalizedMerchant(entity: TransactionEntity): String? {
        val meta = TransactionMetadata.parse(entity.metadataJson)
        val extraNorm = (meta.extraFields["normalized_merchant"] as? JsonPrimitive)?.contentOrNull
        return extraNorm?.takeIf { it.isNotBlank() }
            ?: entity.merchantId?.takeIf { it.isNotBlank() }
            ?: meta.merchantName?.let { normalizeMerchantKey(it) }?.takeIf { it.isNotBlank() }
    }

    private fun TransactionEntity.toBudgetInput(
        splitsByTx: Map<String, List<TransactionSplitEntity>>,
    ): BudgetTransactionInput {
        val idStr = UuidV7.formatBytes(id)
        val meta = TransactionMetadata.parse(metadataJson)
        val txSplits = splitsByTx[idStr].orEmpty().map { s ->
            BudgetCategorySplitInput(categoryId = s.categoryId, amountMinor = s.amountMinor)
        }
        return BudgetTransactionInput(
            id = idStr,
            logicalDate = logicalDate,
            homeAmountMinor = homeAmountMinor,
            entryType = entryType,
            isExcludedLarge = isExcludedLarge == 1,
            status = status,
            category = meta.category ?: "UNCATEGORIZED",
            merchantName = meta.merchantName ?: merchantId ?: "Unknown",
            splits = txSplits,
        )
    }

    private fun SpendTransactionDto.toEntity(syncState: String): TransactionEntity = TransactionEntity(
        id = UuidV7.parseToBytes(id),
        envelopeId = envelopeId?.takeIf { UuidV7.isValid(it) }?.let { UuidV7.parseToBytes(it) },
        merchantId = merchantId,
        entryType = entryType,
        txKind = txKind,
        amountMinor = amountMinor,
        currencyCode = currencyCode,
        homeAmountMinor = homeAmountMinor,
        isDiscretionary = isDiscretionary,
        isExcludedLarge = isExcludedLarge,
        status = status,
        fxStatus = fxStatus,
        occurredAtUtc = occurredAtUtc,
        tzIana = tzIana,
        logicalDate = logicalDate,
        notes = notes,
        metadataJson = metadataJson,
        version = version,
        serverSeq = serverSeq,
        syncState = syncState,
        deletedAtUtc = deletedAtUtc,
    )

    private fun normalizeMerchantKey(raw: String): String =
        raw.trim().uppercase().replace(Regex("\\s+"), " ")

    private fun inferSourceFromPackage(packageName: String): String = when {
        packageName.contains("cibc", ignoreCase = true) -> "CIBC"
        packageName.contains("walletnfcrel", ignoreCase = true) ||
            packageName.contains("gms", ignoreCase = true) ||
            packageName.contains("wallet", ignoreCase = true) -> "WALLET"
        else -> "UNKNOWN"
    }

    companion object {
        const val DEFAULT_ENVELOPE_NAME = "Operating Budget"
        const val ROLLUP_OPERATING_SPEND = "spend_operating_minor"
        const val ROLLUP_EXCLUDED_SPEND = "spend_excluded_minor"
        const val ROLLUP_BUDGET = "spend_budget_minor"
        const val ROLLUP_ROLLOVER = "spend_rollover_minor"
        const val ROLLUP_BANKED_SAVINGS = "spend_banked_savings_minor"
        const val ROLLUP_MONTH_SETTLED = "month_settled"
    }
}
