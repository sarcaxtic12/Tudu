package com.hyder.tudu.data.local

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room 3 local cache entities mirroring SPEC.md §6.
 * - Primary keys use 16-byte BLOB RFC 9562 UUIDv7 identifiers.
 * - Cross-table references across windowed operational tables are indexed soft UUID BLOBs
 *   (ZERO ON DELETE CASCADE) so leaf-to-parent 95-day eviction never triggers cascading deletes.
 */

@Entity(
    tableName = "tasks",
    indices = [
        Index(value = ["created_logical_date", "id"]),
        Index(value = ["status", "priority"]),
    ],
)
data class TaskEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "recurrence_rule_id") val recurrenceRuleId: String? = null,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "priority") val priority: Int = 3,
    @ColumnInfo(name = "status") val status: String = "open",
    @ColumnInfo(name = "estimated_sec") val estimatedSec: Int? = null,
    @ColumnInfo(name = "initial_due_local_date") val initialDueLocalDate: String? = null,
    @ColumnInfo(name = "due_local_date") val dueLocalDate: String? = null,
    @ColumnInfo(name = "due_time_local") val dueTimeLocal: String? = null,
    @ColumnInfo(name = "reschedule_count") val rescheduleCount: Int = 0,
    @ColumnInfo(name = "reminder_at_utc") val reminderAtUtc: Long? = null,
    @ColumnInfo(name = "reminder_preset") val reminderPreset: String = "off",
    @ColumnInfo(name = "reminder_custom_value") val reminderCustomValue: Int? = null,
    @ColumnInfo(name = "reminder_custom_unit") val reminderCustomUnit: String? = null,
    @ColumnInfo(name = "notes") val notes: String? = null,
    @ColumnInfo(name = "subtasks_json") val subtasksJson: String? = null,
    @ColumnInfo(name = "tags_json") val tagsJson: String? = null,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: Long,
    @ColumnInfo(name = "created_tz_iana") val createdTzIana: String,
    @ColumnInfo(name = "created_logical_date") val createdLogicalDate: String,
    @ColumnInfo(name = "first_started_at_utc") val firstStartedAtUtc: Long? = null,
    @ColumnInfo(name = "completed_at_utc") val completedAtUtc: Long? = null,
    @ColumnInfo(name = "completed_logical_date") val completedLogicalDate: String? = null,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "pending",
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is TaskEntity &&
                id.contentEquals(other.id) &&
                recurrenceRuleId == other.recurrenceRuleId &&
                title == other.title &&
                priority == other.priority &&
                status == other.status &&
                estimatedSec == other.estimatedSec &&
                initialDueLocalDate == other.initialDueLocalDate &&
                dueLocalDate == other.dueLocalDate &&
                dueTimeLocal == other.dueTimeLocal &&
                rescheduleCount == other.rescheduleCount &&
                reminderAtUtc == other.reminderAtUtc &&
                reminderPreset == other.reminderPreset &&
                reminderCustomValue == other.reminderCustomValue &&
                reminderCustomUnit == other.reminderCustomUnit &&
                notes == other.notes &&
                subtasksJson == other.subtasksJson &&
                tagsJson == other.tagsJson &&
                createdAtUtc == other.createdAtUtc &&
                createdTzIana == other.createdTzIana &&
                createdLogicalDate == other.createdLogicalDate &&
                firstStartedAtUtc == other.firstStartedAtUtc &&
                completedAtUtc == other.completedAtUtc &&
                completedLogicalDate == other.completedLogicalDate &&
                version == other.version &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState &&
                deletedAtUtc == other.deletedAtUtc
            )

    override fun hashCode(): Int = id.contentHashCode() * 31 + version
}

@Entity(
    tableName = "focus_segments",
    indices = [
        Index(value = ["logical_date", "id"]),
        Index(value = ["task_id"]),
    ],
)
data class FocusSegmentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "task_id", typeAffinity = ColumnInfo.BLOB)
    val taskId: ByteArray? = null,
    @ColumnInfo(name = "segment_kind") val segmentKind: String = "work",
    @ColumnInfo(name = "planned_sec") val plannedSec: Int,
    @ColumnInfo(name = "actual_active_sec") val actualActiveSec: Int = 0,
    @ColumnInfo(name = "overtime_sec") val overtimeSec: Int = 0,
    @ColumnInfo(name = "paused_total_sec") val pausedTotalSec: Int = 0,
    @ColumnInfo(name = "pause_count") val pauseCount: Int = 0,
    @ColumnInfo(name = "termination_reason") val terminationReason: String? = null,
    @ColumnInfo(name = "started_at_utc") val startedAtUtc: Long,
    @ColumnInfo(name = "ended_at_utc") val endedAtUtc: Long? = null,
    @ColumnInfo(name = "tz_iana") val tzIana: String,
    @ColumnInfo(name = "logical_date") val logicalDate: String,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "pending",
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is FocusSegmentEntity &&
                id.contentEquals(other.id) &&
                ((taskId == null && other.taskId == null) || (taskId != null && other.taskId != null && taskId.contentEquals(other.taskId))) &&
                segmentKind == other.segmentKind &&
                plannedSec == other.plannedSec &&
                actualActiveSec == other.actualActiveSec &&
                overtimeSec == other.overtimeSec &&
                pausedTotalSec == other.pausedTotalSec &&
                pauseCount == other.pauseCount &&
                terminationReason == other.terminationReason &&
                startedAtUtc == other.startedAtUtc &&
                endedAtUtc == other.endedAtUtc &&
                tzIana == other.tzIana &&
                logicalDate == other.logicalDate &&
                version == other.version &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState &&
                deletedAtUtc == other.deletedAtUtc
            )

    override fun hashCode(): Int = id.contentHashCode() * 31 + version
}

@Entity(
    tableName = "focus_pauses",
    indices = [
        Index(value = ["segment_id"]),
        Index(value = ["logical_date"]),
    ],
)
data class FocusPauseEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "segment_id", typeAffinity = ColumnInfo.BLOB)
    val segmentId: ByteArray,
    @ColumnInfo(name = "paused_at_utc") val pausedAtUtc: Long,
    @ColumnInfo(name = "resumed_at_utc") val resumedAtUtc: Long? = null,
    @ColumnInfo(name = "reason_tag") val reasonTag: String? = null,
    @ColumnInfo(name = "logical_date") val logicalDate: String,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "pending",
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is FocusPauseEntity &&
                id.contentEquals(other.id) &&
                segmentId.contentEquals(other.segmentId) &&
                pausedAtUtc == other.pausedAtUtc &&
                resumedAtUtc == other.resumedAtUtc &&
                reasonTag == other.reasonTag &&
                logicalDate == other.logicalDate &&
                version == other.version &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState &&
                deletedAtUtc == other.deletedAtUtc
            )

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + segmentId.contentHashCode()
        result = 31 * result + pausedAtUtc.hashCode()
        result = 31 * result + (resumedAtUtc?.hashCode() ?: 0)
        result = 31 * result + (reasonTag?.hashCode() ?: 0)
        result = 31 * result + logicalDate.hashCode()
        result = 31 * result + version
        result = 31 * result + serverSeq.hashCode()
        result = 31 * result + syncState.hashCode()
        result = 31 * result + (deletedAtUtc?.hashCode() ?: 0)
        return result
    }
}

/** Pinned table: NEVER evicted locally. */
@Entity(tableName = "envelopes")
data class EnvelopeEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "envelope_kind") val envelopeKind: String = "operating",
    @ColumnInfo(name = "rollover_policy") val rolloverPolicy: String = "carry_forward",
    @ColumnInfo(name = "default_discretionary") val defaultDiscretionary: Int = 1,
    @ColumnInfo(name = "archived_at_utc") val archivedAtUtc: Long? = null,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "synced",
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is EnvelopeEntity &&
                id.contentEquals(other.id) &&
                name == other.name &&
                envelopeKind == other.envelopeKind &&
                rolloverPolicy == other.rolloverPolicy &&
                defaultDiscretionary == other.defaultDiscretionary &&
                archivedAtUtc == other.archivedAtUtc &&
                version == other.version &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState &&
                deletedAtUtc == other.deletedAtUtc
            )

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + envelopeKind.hashCode()
        result = 31 * result + rolloverPolicy.hashCode()
        result = 31 * result + defaultDiscretionary
        result = 31 * result + (archivedAtUtc?.hashCode() ?: 0)
        result = 31 * result + version
        result = 31 * result + serverSeq.hashCode()
        result = 31 * result + syncState.hashCode()
        result = 31 * result + (deletedAtUtc?.hashCode() ?: 0)
        return result
    }
}

/** Pinned table: NEVER evicted locally. */
@Entity(
    tableName = "budget_allocations",
    indices = [Index(value = ["month_key", "envelope_id"])],
)
data class BudgetAllocationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "envelope_id", typeAffinity = ColumnInfo.BLOB)
    val envelopeId: ByteArray,
    @ColumnInfo(name = "month_key") val monthKey: String,
    @ColumnInfo(name = "start_date") val startDate: String,
    @ColumnInfo(name = "end_date") val endDate: String,
    @ColumnInfo(name = "currency_code") val currencyCode: String = "CAD",
    @ColumnInfo(name = "initial_assigned_minor") val initialAssignedMinor: Long,
    @ColumnInfo(name = "current_assigned_minor") val currentAssignedMinor: Long,
    @ColumnInfo(name = "active_days_mask") val activeDaysMask: Int = 62,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "synced",
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is BudgetAllocationEntity &&
                id.contentEquals(other.id) &&
                envelopeId.contentEquals(other.envelopeId) &&
                monthKey == other.monthKey &&
                startDate == other.startDate &&
                endDate == other.endDate &&
                currencyCode == other.currencyCode &&
                initialAssignedMinor == other.initialAssignedMinor &&
                currentAssignedMinor == other.currentAssignedMinor &&
                activeDaysMask == other.activeDaysMask &&
                version == other.version &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState &&
                deletedAtUtc == other.deletedAtUtc
            )

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + envelopeId.contentHashCode()
        result = 31 * result + monthKey.hashCode()
        result = 31 * result + currentAssignedMinor.hashCode()
        result = 31 * result + activeDaysMask
        result = 31 * result + version
        result = 31 * result + serverSeq.hashCode()
        result = 31 * result + syncState.hashCode()
        result = 31 * result + (deletedAtUtc?.hashCode() ?: 0)
        return result
    }
}

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["logical_date", "id"]),
        Index(value = ["status", "occurred_at_utc"]),
        Index(value = ["envelope_id"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "envelope_id", typeAffinity = ColumnInfo.BLOB)
    val envelopeId: ByteArray? = null,
    @ColumnInfo(name = "merchant_id") val merchantId: String? = null,
    @ColumnInfo(name = "entry_type") val entryType: String = "PURCHASE",
    @ColumnInfo(name = "tx_kind") val txKind: String = "EXPENSE",
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "currency_code") val currencyCode: String = "CAD",
    @ColumnInfo(name = "home_amount_minor") val homeAmountMinor: Long,
    @ColumnInfo(name = "is_discretionary") val isDiscretionary: Int = 1,
    @ColumnInfo(name = "is_excluded_large") val isExcludedLarge: Int = 0,
    @ColumnInfo(name = "status") val status: String = "PENDING_INBOX",
    @ColumnInfo(name = "fx_status") val fxStatus: String = "DOMESTIC",
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: Long,
    @ColumnInfo(name = "tz_iana") val tzIana: String,
    @ColumnInfo(name = "logical_date") val logicalDate: String,
    @ColumnInfo(name = "notes") val notes: String? = null,
    @ColumnInfo(name = "metadata_json") val metadataJson: String? = null,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "pending",
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is TransactionEntity &&
                id.contentEquals(other.id) &&
                ((envelopeId == null && other.envelopeId == null) ||
                    (envelopeId != null && other.envelopeId != null && envelopeId.contentEquals(other.envelopeId))) &&
                merchantId == other.merchantId &&
                entryType == other.entryType &&
                txKind == other.txKind &&
                amountMinor == other.amountMinor &&
                currencyCode == other.currencyCode &&
                homeAmountMinor == other.homeAmountMinor &&
                isDiscretionary == other.isDiscretionary &&
                isExcludedLarge == other.isExcludedLarge &&
                status == other.status &&
                fxStatus == other.fxStatus &&
                occurredAtUtc == other.occurredAtUtc &&
                tzIana == other.tzIana &&
                logicalDate == other.logicalDate &&
                notes == other.notes &&
                metadataJson == other.metadataJson &&
                version == other.version &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState &&
                deletedAtUtc == other.deletedAtUtc
            )

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + (merchantId?.hashCode() ?: 0)
        result = 31 * result + amountMinor.hashCode()
        result = 31 * result + status.hashCode()
        result = 31 * result + isExcludedLarge
        result = 31 * result + (notes?.hashCode() ?: 0)
        result = 31 * result + (metadataJson?.hashCode() ?: 0)
        result = 31 * result + version
        result = 31 * result + serverSeq.hashCode()
        result = 31 * result + (deletedAtUtc?.hashCode() ?: 0)
        return result
    }
}

@Entity(
    tableName = "transaction_splits",
    indices = [
        Index(value = ["transaction_id"]),
        Index(value = ["logical_date"]),
    ],
)
data class TransactionSplitEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "transaction_id", typeAffinity = ColumnInfo.BLOB)
    val transactionId: ByteArray,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "logical_date") val logicalDate: String,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "sync_state") val syncState: String = "synced",
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is TransactionSplitEntity &&
                id.contentEquals(other.id) &&
                transactionId.contentEquals(other.transactionId) &&
                categoryId == other.categoryId &&
                amountMinor == other.amountMinor &&
                logicalDate == other.logicalDate &&
                serverSeq == other.serverSeq &&
                syncState == other.syncState
            )

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + transactionId.contentHashCode()
        result = 31 * result + categoryId.hashCode()
        result = 31 * result + amountMinor.hashCode()
        result = 31 * result + logicalDate.hashCode()
        result = 31 * result + serverSeq.hashCode()
        result = 31 * result + syncState.hashCode()
        return result
    }
}

/** Pinned table: NEVER evicted locally. */
@Entity(
    tableName = "user_merchant_rules",
    indices = [Index(value = ["normalized_merchant"])],
)
data class UserMerchantRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "id", typeAffinity = ColumnInfo.BLOB)
    val id: ByteArray,
    @ColumnInfo(name = "normalized_merchant") val normalizedMerchant: String,
    @ColumnInfo(name = "instrument_id") val instrumentId: String? = null,
    @ColumnInfo(name = "amount_bucket") val amountBucket: String? = null,
    @ColumnInfo(name = "core_category") val coreCategory: String,
    @ColumnInfo(name = "subcategory") val subcategory: String? = null,
    @ColumnInfo(name = "updated_at_utc") val updatedAtUtc: Long,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is UserMerchantRuleEntity &&
                id.contentEquals(other.id) &&
                normalizedMerchant == other.normalizedMerchant &&
                instrumentId == other.instrumentId &&
                amountBucket == other.amountBucket &&
                coreCategory == other.coreCategory &&
                subcategory == other.subcategory &&
                updatedAtUtc == other.updatedAtUtc
            )

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + normalizedMerchant.hashCode()
        result = 31 * result + (instrumentId?.hashCode() ?: 0)
        result = 31 * result + (amountBucket?.hashCode() ?: 0)
        result = 31 * result + coreCategory.hashCode()
        result = 31 * result + (subcategory?.hashCode() ?: 0)
        result = 31 * result + updatedAtUtc.hashCode()
        return result
    }
}

/** Pinned table: NEVER evicted locally. Preserves exact opening balances across 90-day pruning. */
@Entity(
    tableName = "balance_checkpoints",
    primaryKeys = ["client_id", "envelope_id"],
)
data class BalanceCheckpointEntity(
    @ColumnInfo(name = "client_id") val clientId: String,
    @ColumnInfo(name = "envelope_id", typeAffinity = ColumnInfo.BLOB)
    val envelopeId: ByteArray,
    @ColumnInfo(name = "as_of_date") val asOfDate: String,
    @ColumnInfo(name = "opening_balance_minor") val openingBalanceMinor: Long,
    @ColumnInfo(name = "as_of_server_seq") val asOfServerSeq: Long,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is BalanceCheckpointEntity &&
                clientId == other.clientId &&
                envelopeId.contentEquals(other.envelopeId) &&
                asOfDate == other.asOfDate &&
                openingBalanceMinor == other.openingBalanceMinor &&
                asOfServerSeq == other.asOfServerSeq
            )

    override fun hashCode(): Int {
        var result = clientId.hashCode()
        result = 31 * result + envelopeId.contentHashCode()
        result = 31 * result + asOfDate.hashCode()
        result = 31 * result + openingBalanceMinor.hashCode()
        result = 31 * result + asOfServerSeq.hashCode()
        return result
    }
}

/** Pinned table: NEVER evicted locally. */
@Entity(
    tableName = "monthly_metric_rollups",
    primaryKeys = ["month_key", "metric_key"],
)
data class MonthlyMetricRollupEntity(
    @ColumnInfo(name = "month_key") val monthKey: String,
    @ColumnInfo(name = "metric_key") val metricKey: String,
    @ColumnInfo(name = "value_minor") val valueMinor: Long,
    @ColumnInfo(name = "value_json") val valueJson: String? = null,
    @ColumnInfo(name = "updated_at_utc") val updatedAtUtc: Long,
)

/** Local-only transactional outbox; eviction MUST strictly bypass this table. */
@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["status", "created_at_utc"]),
        Index(value = ["entity_id", "status"]),
    ],
)
data class SyncOutboxEntity(
    @PrimaryKey
    @ColumnInfo(name = "mutation_id", typeAffinity = ColumnInfo.BLOB)
    val mutationId: ByteArray,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id", typeAffinity = ColumnInfo.BLOB)
    val entityId: ByteArray,
    @ColumnInfo(name = "op") val op: String, // upsert | delete
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: Long,
    @ColumnInfo(name = "logical_date") val logicalDate: String? = null,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "status") val status: String = "pending", // pending | acked
    @ColumnInfo(name = "attempt_count") val attemptCount: Int = 0,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: Long,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is SyncOutboxEntity &&
                mutationId.contentEquals(other.mutationId) &&
                entityType == other.entityType &&
                entityId.contentEquals(other.entityId) &&
                op == other.op &&
                occurredAtUtc == other.occurredAtUtc &&
                logicalDate == other.logicalDate &&
                payloadJson == other.payloadJson &&
                status == other.status &&
                attemptCount == other.attemptCount &&
                lastError == other.lastError &&
                createdAtUtc == other.createdAtUtc
            )

    override fun hashCode(): Int {
        var result = mutationId.contentHashCode()
        result = 31 * result + entityType.hashCode()
        result = 31 * result + entityId.contentHashCode()
        result = 31 * result + status.hashCode()
        result = 31 * result + attemptCount
        result = 31 * result + (lastError?.hashCode() ?: 0)
        return result
    }
}

/** Local-only singleton sync cursor & retention metadata (NEVER evicted). */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: Int = 1,
    @ColumnInfo(name = "client_id") val clientId: String,
    @ColumnInfo(name = "last_confirmed_pull_seq") val lastConfirmedPullSeq: Long = 0L,
    @ColumnInfo(name = "last_bootstrap_at_utc") val lastBootstrapAtUtc: Long? = null,
    @ColumnInfo(name = "retention_floor_date") val retentionFloorDate: String? = null,
)

/** Local-only durable outbox for raw Android financial notifications (CIBC & Google Wallet). */
@Entity(tableName = "raw_notification_outbox")
data class RawNotificationOutboxEntity(
    @PrimaryKey
    @ColumnInfo(name = "payload_sha256")
    val payloadSha256: String,
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "channel_id")
    val channelId: String? = null,
    val title: String,
    val body: String,
    @ColumnInfo(name = "posted_at_utc")
    val postedAtUtc: Long,
    @ColumnInfo(name = "tz_iana")
    val tzIana: String = "America/Toronto",
    val status: String = "pending", // pending | sent | failed
    @ColumnInfo(name = "attempt_count")
    val attemptCount: Int = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "created_at_utc")
    val createdAtUtc: Long,
)

/**
 * Pinned synced user settings table (PK = "default"): NEVER evicted locally.
 */
@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String = "default",
    @ColumnInfo(name = "profile_json") val profileJson: String = "{}",
    @ColumnInfo(name = "preferences_json") val preferencesJson: String = "{}",
    @ColumnInfo(name = "spend_settings_json") val spendSettingsJson: String = "{}",
    @ColumnInfo(name = "app_settings_json") val appSettingsJson: String = "{}",
    @ColumnInfo(name = "base_tags_json") val baseTagsJson: String = "[]",
    @ColumnInfo(name = "custom_tags_json") val customTagsJson: String = "[]",
    @ColumnInfo(name = "avatar_data_uri") val avatarDataUri: String? = null,
    @ColumnInfo(name = "version") val version: Int = 1,
    @ColumnInfo(name = "server_seq") val serverSeq: Long = 0L,
    @ColumnInfo(name = "updated_at_utc") val updatedAtUtc: Long = 0L,
    @ColumnInfo(name = "deleted_at_utc") val deletedAtUtc: Long? = null,
    @ColumnInfo(name = "sync_state") val syncState: String = "pending",
)
