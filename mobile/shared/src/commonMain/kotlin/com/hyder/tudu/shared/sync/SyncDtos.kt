package com.hyder.tudu.shared.sync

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
