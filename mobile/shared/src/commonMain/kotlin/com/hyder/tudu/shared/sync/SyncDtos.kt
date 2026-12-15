package com.hyder.tudu.shared.sync

import com.hyder.tudu.shared.CategoryBreakdownItem
import com.hyder.tudu.shared.DailyBudgetRow
import com.hyder.tudu.shared.MerchantLeaderboardItem
import com.hyder.tudu.shared.SixMonthColumnItem
import com.hyder.tudu.shared.SpendStatsHero
import com.hyder.tudu.shared.SpendStatsResult
import com.hyder.tudu.shared.Temporal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class SyncMutationDto(
    @SerialName("mutation_id") val mutationId: String,
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_id") val entityId: String,
    @SerialName("op") val op: String,
    @SerialName("occurred_at_utc") val occurredAtUtc: Long,
    @SerialName("logical_date") val logicalDate: String? = null,
    @SerialName("payload") val payload: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class SyncPushRequestDto(
    @SerialName("client_id") val clientId: String,
    @SerialName("floor_date") val floorDate: String? = null,
    @SerialName("mutations") val mutations: List<SyncMutationDto>,
)

@Serializable
data class AppliedMutationResultDto(
    @SerialName("mutation_id") val mutationId: String,
    @SerialName("status") val status: String, // applied | duplicate
    @SerialName("server_seq") val serverSeq: Long,
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_id") val entityId: String,
)

@Serializable
data class SyncPushResponseDto(
    @SerialName("results") val results: List<AppliedMutationResultDto>,
    @SerialName("server_head_seq") val serverHeadSeq: Long,
)

@Serializable
data class ChangelogRowDto(
    @SerialName("server_seq") val serverSeq: Long,
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_id") val entityId: String,
    @SerialName("op") val op: String,
    @SerialName("is_pinned_entity") val isPinnedEntity: Int = 0,
    @SerialName("entity_logical_date") val entityLogicalDate: String? = null,
    @SerialName("version") val version: Int = 1,
    @SerialName("payload") val payload: JsonElement,
)

@Serializable
data class SyncPullResponseDto(
    @SerialName("changes") val changes: List<ChangelogRowDto>,
    @SerialName("next_cursor") val nextCursor: Long,
    @SerialName("has_more") val hasMore: Boolean,
    @SerialName("server_head_seq") val serverHeadSeq: Long,
)

@Serializable
data class BalanceCheckpointDto(
    @SerialName("client_id") val clientId: String,
    @SerialName("envelope_id") val envelopeId: String,
    @SerialName("as_of_date") val asOfDate: String,
    @SerialName("opening_balance_minor") val openingBalanceMinor: Long,
    @SerialName("as_of_server_seq") val asOfServerSeq: Long,
)

@Serializable
data class MonthlyMetricRollupDto(
    @SerialName("month_key") val monthKey: String,
    @SerialName("metric_key") val metricKey: String,
    @SerialName("value_minor") val valueMinor: Long,
    @SerialName("value_json") val valueJson: String? = null,
    @SerialName("updated_at_utc") val updatedAtUtc: Long,
)

@Serializable
data class UserMerchantRuleDto(
    @SerialName("id") val id: String,
    @SerialName("normalized_merchant") val normalizedMerchant: String,
    @SerialName("instrument_id") val instrumentId: String? = null,
    @SerialName("amount_bucket") val amountBucket: String? = null,
    @SerialName("core_category") val coreCategory: String,
    @SerialName("subcategory") val subcategory: String? = null,
    @SerialName("updated_at_utc") val updatedAtUtc: Long,
)

@Serializable
data class SyncBootstrapResponseDto(
    @SerialName("server_head_seq") val serverHeadSeq: Long,
    @SerialName("floor_date") val floorDate: String,
    @SerialName("tasks") val tasks: List<JsonObject> = emptyList(),
    @SerialName("focus_segments") val focusSegments: List<JsonObject> = emptyList(),
    @SerialName("focus_pauses") val focusPauses: List<JsonObject> = emptyList(),
    @SerialName("envelopes") val envelopes: List<JsonObject> = emptyList(),
    @SerialName("budget_allocations") val budgetAllocations: List<JsonObject> = emptyList(),
    @SerialName("transactions") val transactions: List<JsonObject> = emptyList(),
    @SerialName("user_merchant_rules") val userMerchantRules: List<UserMerchantRuleDto> = emptyList(),
    @SerialName("monthly_metric_rollups") val monthlyMetricRollups: List<MonthlyMetricRollupDto> = emptyList(),
    @SerialName("balance_checkpoints") val balanceCheckpoints: List<BalanceCheckpointDto> = emptyList(),
)

@Serializable
data class ArchiveCursorDto(
    @SerialName("logical_date") val logicalDate: String,
    @SerialName("id") val id: String,
)

@Serializable
data class ArchivePageResponseDto(
    @SerialName("domain") val domain: String,
    @SerialName("items") val items: List<JsonObject>,
    @SerialName("has_more") val hasMore: Boolean,
    @SerialName("next_cursor") val nextCursor: ArchiveCursorDto? = null,
)

@Serializable
data class HealthResponseDto(
    @SerialName("ok") val ok: Boolean,
    @SerialName("version") val version: String,
)

// --- Phase 4 Spend API DTOs (verified against server/src/routes/spendRoutes.ts) ---

@Serializable
data class IngestNotificationRequestDto(
    @SerialName("package_name") val packageName: String,
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("body") val body: String? = null,
    @SerialName("posted_at_utc") val postedAtUtc: Long? = null,
    @SerialName("tz_iana") val tzIana: String = Temporal.DEFAULT_TZ_IANA,
    @SerialName("fx_rate_to_cad") val fxRateToCad: Double? = null,
)

@Serializable
data class CategorizationResultDto(
    val tier: String,
    val canonicalMerchantName: String,
    val coreCategory: String,
    val subcategory: String? = null,
    val confidence: Double,
    val isAmbiguous: Boolean = false,
    val wroteToCache: Boolean = false,
)

@Serializable
data class DedupDecisionDto(
    val action: String,
    val matchedCandidateId: String? = null,
    val score: Double,
    val reason: String,
    val winningAmountMinor: Long,
)

@Serializable
data class IngestNotificationResponseDto(
    @SerialName("status") val status: String,
    @SerialName("raw_event_id") val rawEventId: String,
    @SerialName("filter_status") val filterStatus: String? = null,
    @SerialName("reason") val reason: String? = null,
    @SerialName("transaction_id") val transactionId: String? = null,
    @SerialName("secondary_transaction_id") val secondaryTransactionId: String? = null,
    @SerialName("pair_id") val pairId: String? = null,
    @SerialName("categorization") val categorization: CategorizationResultDto? = null,
    @SerialName("dedup") val dedup: DedupDecisionDto? = null,
)

@Serializable
data class RawNotificationEventDto(
    @SerialName("id") val id: String,
    @SerialName("source") val source: String,
    @SerialName("package_name") val packageName: String,
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("payload_sha256") val payloadSha256: String,
    @SerialName("raw_title") val rawTitle: String? = null,
    @SerialName("raw_body") val rawBody: String? = null,
    @SerialName("posted_at_utc") val postedAtUtc: Long,
    @SerialName("filter_status") val filterStatus: String,
    @SerialName("created_at_utc") val createdAtUtc: Long,
    @SerialName("linked_transaction_id") val linkedTransactionId: String? = null,
)

@Serializable
data class RawNotificationLogResponseDto(
    @SerialName("events") val events: List<RawNotificationEventDto> = emptyList(),
    @SerialName("has_more") val hasMore: Boolean = false,
    @SerialName("next_before_posted_at_utc") val nextBeforePostedAtUtc: Long? = null,
)

@Serializable
data class SpendTransactionDto(
    @SerialName("id") val id: String,
    @SerialName("envelope_id") val envelopeId: String? = null,
    @SerialName("merchant_id") val merchantId: String? = null,
    @SerialName("entry_type") val entryType: String = "PURCHASE",
    @SerialName("tx_kind") val txKind: String = "EXPENSE",
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("currency_code") val currencyCode: String = "CAD",
    @SerialName("home_amount_minor") val homeAmountMinor: Long,
    @SerialName("is_discretionary") val isDiscretionary: Int = 1,
    @SerialName("is_excluded_large") val isExcludedLarge: Int = 0,
    @SerialName("status") val status: String = "PENDING_INBOX",
    @SerialName("fx_status") val fxStatus: String = "DOMESTIC",
    @SerialName("occurred_at_utc") val occurredAtUtc: Long,
    @SerialName("tz_iana") val tzIana: String = Temporal.DEFAULT_TZ_IANA,
    @SerialName("logical_date") val logicalDate: String,
    @SerialName("notes") val notes: String? = null,
    @SerialName("metadata_json") val metadataJson: String? = null,
    @SerialName("version") val version: Int = 1,
    @SerialName("server_seq") val serverSeq: Long = 0L,
    @SerialName("deleted_at_utc") val deletedAtUtc: Long? = null,
)

@Serializable
data class InboxPairDto(
    @SerialName("id") val id: String,
    @SerialName("primary_tx_id") val primaryTxId: String,
    @SerialName("secondary_tx_id") val secondaryTxId: String,
    @SerialName("similarity_score") val similarityScore: Double,
    @SerialName("match_reason") val matchReason: String,
    @SerialName("status") val status: String,
    @SerialName("created_at_utc") val createdAtUtc: Long,
    @SerialName("resolved_at_utc") val resolvedAtUtc: Long? = null,
)

@Serializable
data class InboxResponseDto(
    @SerialName("items") val items: List<SpendTransactionDto> = emptyList(),
    @SerialName("review_pairs") val reviewPairs: List<InboxPairDto> = emptyList(),
)

@Serializable
data class ApproveAllInboxResponseDto(
    @SerialName("approved_count") val approvedCount: Int,
    @SerialName("approved_ids") val approvedIds: List<String> = emptyList(),
)

@Serializable
data class SplitItemInputDto(
    @SerialName("id") val id: String? = null,
    @SerialName("category_id") val categoryId: String,
    @SerialName("amount_minor") val amountMinor: Long,
)

@Serializable
data class ApproveInboxTransactionRequestDto(
    @SerialName("category") val category: String? = null,
    @SerialName("envelope_id") val envelopeId: String? = null,
    @SerialName("is_excluded_large") val isExcludedLarge: Boolean? = null,
    @SerialName("save_merchant_rule") val saveMerchantRule: Boolean? = null,
    @SerialName("splits") val splits: List<SplitItemInputDto>? = null,
)

@Serializable
data class DismissInboxTransactionRequestDto(
    @SerialName("reason") val reason: String? = null,
)

@Serializable
data class SingleTransactionResponseDto(
    @SerialName("transaction") val transaction: SpendTransactionDto? = null,
)

@Serializable
data class ResolveInboxPairRequestDto(
    @SerialName("pair_id") val pairId: String,
    @SerialName("pair_action") val pairAction: String, // "merge" | "keep_both" | "dismiss"
)

@Serializable
data class InboxPairResolutionResponseDto(
    @SerialName("pair_id") val pairId: String,
    @SerialName("status") val status: String,
    @SerialName("primary_tx_id") val primaryTxId: String,
    @SerialName("secondary_tx_id") val secondaryTxId: String,
)

@Serializable
data class TransactionSplitDto(
    @SerialName("id") val id: String,
    @SerialName("transaction_id") val transactionId: String,
    @SerialName("category_id") val categoryId: String,
    @SerialName("amount_minor") val amountMinor: Long,
)

@Serializable
data class PutTransactionSplitsRequestDto(
    @SerialName("splits") val splits: List<SplitItemInputDto>,
)

@Serializable
data class TransactionSplitsResponseDto(
    @SerialName("transaction_id") val transactionId: String,
    @SerialName("splits") val splits: List<TransactionSplitDto> = emptyList(),
)

@Serializable
data class CibcCsvImportRequestDto(
    @SerialName("csv") val csv: String,
    @SerialName("tz_iana") val tzIana: String = Temporal.DEFAULT_TZ_IANA,
)

@Serializable
data class CibcCsvImportResponseDto(
    @SerialName("matched_count") val matchedCount: Int,
    @SerialName("created_pending_count") val createdPendingCount: Int,
    @SerialName("refund_count") val refundCount: Int,
    @SerialName("skipped_rows") val skippedRows: Int,
    @SerialName("created_ids") val createdIds: List<String> = emptyList(),
)

// Note: GET /api/v1/stats returns camelCase fields from server/src/domain/budgetEngine.ts
@Serializable
data class SpendStatsHeroDto(
    val initialBudgetMinor: Long,
    val currentBudgetMinor: Long,
    val operatingSpendMinor: Long,
    val excludedSpendMinor: Long,
    val displayedSpendMinor: Long,
    val refundCreditMinor: Long,
    val netRolloverMinor: Long,
    val remainingPoolMinor: Long,
    val isOverrun: Boolean,
    val overrunMinor: Long,
    val recommendedBudgetMinor: Long,
    val budgetLocked: Boolean = false,
)

@Serializable
data class DailyBudgetRowDto(
    val date: String,
    val isActiveDay: Boolean,
    val baseAllowanceMinor: Long,
    val effectiveAllowanceMinor: Long,
    val operatingSpendMinor: Long,
    val offDaySpendMinor: Long,
    val excludedSpendMinor: Long,
    val endOfDayRolloverMinor: Long,
    val cumulativeOperatingSpendMinor: Long,
    val cumulativeIdealSpendMinor: Long,
)

@Serializable
data class CategoryBreakdownItemDto(
    val category: String,
    val totalMinor: Long,
    val txCount: Int,
    val basisPoints: Int,
)

@Serializable
data class MerchantLeaderboardItemDto(
    val merchant: String,
    val totalMinor: Long,
    val visitCount: Int,
)

@Serializable
data class SixMonthColumnItemDto(
    val monthKey: String,
    val budgetMinor: Long,
    val operatingSpendMinor: Long,
    val excludedSpendMinor: Long,
    val displayedSpendMinor: Long,
)

@Serializable
data class SpendStatsResponseDto(
    val monthKey: String,
    val includeExcluded: Boolean,
    val hero: SpendStatsHeroDto,
    val dailyPace: List<DailyBudgetRowDto> = emptyList(),
    val categoryBreakdown: List<CategoryBreakdownItemDto> = emptyList(),
    val topMerchants: List<MerchantLeaderboardItemDto> = emptyList(),
    val sixMonthComparison: List<SixMonthColumnItemDto> = emptyList(),
) {
    fun toDomain(): SpendStatsResult = SpendStatsResult(
        monthKey = monthKey,
        includeExcluded = includeExcluded,
        hero = SpendStatsHero(
            initialBudgetMinor = hero.initialBudgetMinor,
            currentBudgetMinor = hero.currentBudgetMinor,
            operatingSpendMinor = hero.operatingSpendMinor,
            excludedSpendMinor = hero.excludedSpendMinor,
            displayedSpendMinor = hero.displayedSpendMinor,
            refundCreditMinor = hero.refundCreditMinor,
            netRolloverMinor = hero.netRolloverMinor,
            remainingPoolMinor = hero.remainingPoolMinor,
            isOverrun = hero.isOverrun,
            overrunMinor = hero.overrunMinor,
            recommendedBudgetMinor = hero.recommendedBudgetMinor,
            budgetLocked = hero.budgetLocked,
        ),
        dailyPace = dailyPace.map { row ->
            DailyBudgetRow(
                date = row.date,
                isActiveDay = row.isActiveDay,
                baseAllowanceMinor = row.baseAllowanceMinor,
                effectiveAllowanceMinor = row.effectiveAllowanceMinor,
                operatingSpendMinor = row.operatingSpendMinor,
                offDaySpendMinor = row.offDaySpendMinor,
                excludedSpendMinor = row.excludedSpendMinor,
                endOfDayRolloverMinor = row.endOfDayRolloverMinor,
                cumulativeOperatingSpendMinor = row.cumulativeOperatingSpendMinor,
                cumulativeIdealSpendMinor = row.cumulativeIdealSpendMinor,
            )
        },
        categoryBreakdown = categoryBreakdown.map { item ->
            CategoryBreakdownItem(
                category = item.category,
                totalMinor = item.totalMinor,
                txCount = item.txCount,
                basisPoints = item.basisPoints,
            )
        },
        topMerchants = topMerchants.map { item ->
            MerchantLeaderboardItem(
                merchant = item.merchant,
                totalMinor = item.totalMinor,
                visitCount = item.visitCount,
            )
        },
        sixMonthComparison = sixMonthComparison.map { item ->
            SixMonthColumnItem(
                monthKey = item.monthKey,
                budgetMinor = item.budgetMinor,
                operatingSpendMinor = item.operatingSpendMinor,
                excludedSpendMinor = item.excludedSpendMinor,
                displayedSpendMinor = item.displayedSpendMinor,
            )
        },
    )
}
