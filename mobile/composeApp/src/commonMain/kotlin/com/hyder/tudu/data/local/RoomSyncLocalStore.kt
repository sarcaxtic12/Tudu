package com.hyder.tudu.data.local

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import com.hyder.tudu.shared.ReminderPreset
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UserSettingsDocument
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.AppliedMutationResultDto
import com.hyder.tudu.shared.sync.ChangelogRowDto
import com.hyder.tudu.shared.sync.PendingOutboxMutation
import com.hyder.tudu.shared.sync.SyncBootstrapResponseDto
import com.hyder.tudu.shared.sync.SyncCursorState
import com.hyder.tudu.shared.sync.SyncLocalStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

data class EvictionSummary(
    val cutoffDate: String,
    val pausesDeleted: Int,
    val segmentsDeleted: Int,
    val splitsDeleted: Int,
    val transactionsDeleted: Int,
    val tasksDeleted: Int,
) {
    val totalDeleted: Int
        get() = pausesDeleted + segmentsDeleted + splitsDeleted + transactionsDeleted + tasksDeleted
}

/**
 * Room 3 implementation of [SyncLocalStore] providing:
 * - Atomic local write + sync_outbox enqueue in a single immediate write transaction.
 * - Gapless pull application and 410 Gone bootstrap recovery (updating pinned checkpoints & rollups).
 * - Nightly 95-day leaf-to-parent local eviction bypassing sync_outbox + incremental vacuum.
 */
class RoomSyncLocalStore(
    private val db: TuduDatabase,
    private val defaultClientId: String,
) : SyncLocalStore {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun getCursorState(): SyncCursorState {
        val state = db.pinnedSyncDao().getSyncState()
        if (state != null) {
            return SyncCursorState(
                clientId = state.clientId,
                lastConfirmedPullSeq = state.lastConfirmedPullSeq,
                lastBootstrapAtUtc = state.lastBootstrapAtUtc,
            )
        }
        val created = SyncStateEntity(id = 1, clientId = defaultClientId, lastConfirmedPullSeq = 0L)
        db.pinnedSyncDao().upsertSyncState(created)
        return SyncCursorState(clientId = defaultClientId, lastConfirmedPullSeq = 0L, lastBootstrapAtUtc = null)
    }

    /**
     * Atomically commits a local Task upsert/delete AND appends its UUIDv7 mutation to sync_outbox,
     * preserving immutable `initial_due_local_date` and `first_started_at_utc` and incrementing
     * `reschedule_count` when `due_local_date` changes on an existing task.
     */
    suspend fun commitTaskWithOutbox(
        task: TaskEntity,
        nowUtc: Long,
        op: String = "upsert",
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ): TaskEntity {
        return db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = db.taskDao().getById(task.id)
                val effectiveInitialDue = existing?.initialDueLocalDate
                    ?: task.initialDueLocalDate
                    ?: task.dueLocalDate
                val effectiveFirstStarted = existing?.firstStartedAtUtc ?: task.firstStartedAtUtc
                val autoRescheduled = existing != null &&
                    existing.dueLocalDate != null &&
                    task.dueLocalDate != null &&
                    existing.dueLocalDate != task.dueLocalDate &&
                    task.rescheduleCount == existing.rescheduleCount
                val effectiveRescheduleCount = if (autoRescheduled) {
                    existing.rescheduleCount + 1
                } else {
                    maxOf(existing?.rescheduleCount ?: 0, task.rescheduleCount)
                }
                val nextVersion = if (existing != null) existing.version + 1 else task.version.coerceAtLeast(1)

                val persisted = task.copy(
                    initialDueLocalDate = effectiveInitialDue,
                    firstStartedAtUtc = effectiveFirstStarted,
                    rescheduleCount = effectiveRescheduleCount,
                    version = nextVersion,
                    syncState = "pending",
                )

                val payload = buildTaskOutboxPayload(persisted)
                db.taskDao().upsert(persisted)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = "task",
                        entityId = persisted.id,
                        op = op,
                        occurredAtUtc = nowUtc,
                        logicalDate = persisted.createdLogicalDate,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
                persisted
            }
        }.also { db.invalidationTracker.refreshAsync() }
    }

    /**
     * Atomically commits a completed/ended FocusSegment + its FocusPauses to Room + sync_outbox,
     * and sets `tasks.first_started_at_utc` on the linked task if not yet recorded.
     */
    suspend fun commitFocusSegmentAndPausesWithOutbox(
        segment: FocusSegmentEntity,
        pauses: List<FocusPauseEntity>,
        nowUtc: Long,
        segmentMutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ) {
        val segPayload = JsonObject(
            buildMap {
                segment.taskId?.let { put("task_id", JsonPrimitive(UuidV7.formatBytes(it))) }
                put("segment_kind", JsonPrimitive(segment.segmentKind))
                put("planned_sec", JsonPrimitive(segment.plannedSec))
                put("actual_active_sec", JsonPrimitive(segment.actualActiveSec))
                put("overtime_sec", JsonPrimitive(segment.overtimeSec))
                put("paused_total_sec", JsonPrimitive(segment.pausedTotalSec))
                put("pause_count", JsonPrimitive(segment.pauseCount))
                segment.terminationReason?.let { put("termination_reason", JsonPrimitive(it)) }
                put("started_at_utc", JsonPrimitive(segment.startedAtUtc))
                segment.endedAtUtc?.let { put("ended_at_utc", JsonPrimitive(it)) }
                put("tz_iana", JsonPrimitive(segment.tzIana))
                put("logical_date", JsonPrimitive(segment.logicalDate))
                segment.deletedAtUtc?.let { put("deleted_at_utc", JsonPrimitive(it)) }
            },
        )

        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val persistedSeg = segment.copy(syncState = "pending")
                db.focusDao().upsertSegment(persistedSeg)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = segmentMutationId,
                        entityType = "focus_segment",
                        entityId = persistedSeg.id,
                        op = "upsert",
                        occurredAtUtc = nowUtc,
                        logicalDate = persistedSeg.logicalDate,
                        payloadJson = segPayload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )

                for ((index, pause) in pauses.withIndex()) {
                    val persistedPause = pause.copy(syncState = "pending")
                    val pausePayload = JsonObject(
                        buildMap {
                            put("segment_id", JsonPrimitive(UuidV7.formatBytes(persistedPause.segmentId)))
                            put("paused_at_utc", JsonPrimitive(persistedPause.pausedAtUtc))
                            persistedPause.resumedAtUtc?.let { put("resumed_at_utc", JsonPrimitive(it)) }
                            persistedPause.reasonTag?.let { put("reason_tag", JsonPrimitive(it)) }
                            persistedPause.deletedAtUtc?.let { put("deleted_at_utc", JsonPrimitive(it)) }
                        },
                    )
                    db.focusDao().upsertPause(persistedPause)
                    db.syncOutboxDao().enqueue(
                        SyncOutboxEntity(
                            mutationId = UuidV7.generateBytes(nowUtc + index + 1L),
                            entityType = "focus_pause",
                            entityId = persistedPause.id,
                            op = "upsert",
                            occurredAtUtc = nowUtc,
                            logicalDate = persistedPause.logicalDate,
                            payloadJson = pausePayload.toString(),
                            status = "pending",
                            createdAtUtc = nowUtc,
                        ),
                    )
                }

                val linkedTaskId = persistedSeg.taskId
                if (linkedTaskId != null) {
                    val linkedTask = db.taskDao().getById(linkedTaskId)
                    if (linkedTask != null && linkedTask.firstStartedAtUtc == null) {
                        val updatedTask = linkedTask.copy(
                            firstStartedAtUtc = persistedSeg.startedAtUtc,
                            version = linkedTask.version + 1,
                            syncState = "pending",
                        )
                        db.taskDao().upsert(updatedTask)
                        db.syncOutboxDao().enqueue(
                            SyncOutboxEntity(
                                mutationId = UuidV7.generateBytes(nowUtc + pauses.size + 2L),
                                entityType = "task",
                                entityId = updatedTask.id,
                                op = "upsert",
                                occurredAtUtc = nowUtc,
                                logicalDate = updatedTask.createdLogicalDate,
                                payloadJson = buildTaskOutboxPayload(updatedTask).toString(),
                                status = "pending",
                                createdAtUtc = nowUtc,
                            ),
                        )
                    }
                }
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    private fun buildTaskOutboxPayload(task: TaskEntity): JsonObject = JsonObject(
        buildMap {
            put("recurrence_rule_id", task.recurrenceRuleId?.let { JsonPrimitive(it) } ?: JsonNull)
            put("title", JsonPrimitive(task.title))
            put("priority", JsonPrimitive(task.priority))
            put("status", JsonPrimitive(task.status))
            put("estimated_sec", task.estimatedSec?.let { JsonPrimitive(it) } ?: JsonNull)
            task.initialDueLocalDate?.let { put("initial_due_local_date", JsonPrimitive(it)) }
            put("due_local_date", task.dueLocalDate?.let { JsonPrimitive(it) } ?: JsonNull)
            put("due_time_local", task.dueTimeLocal?.let { JsonPrimitive(it) } ?: JsonNull)
            put("reschedule_count", JsonPrimitive(task.rescheduleCount))
            put("reminder_at_utc", task.reminderAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
            put("reminder_preset", JsonPrimitive(task.reminderPreset))
            put("reminder_custom_value", task.reminderCustomValue?.let { JsonPrimitive(it) } ?: JsonNull)
            put("reminder_custom_unit", task.reminderCustomUnit?.let { JsonPrimitive(it) } ?: JsonNull)
            put("notes", task.notes?.let { JsonPrimitive(it) } ?: JsonNull)
            put("subtasks_json", task.subtasksJson?.let { JsonPrimitive(it) } ?: JsonNull)
            put("tags_json", task.tagsJson?.let { JsonPrimitive(it) } ?: JsonNull)
            put("created_at_utc", JsonPrimitive(task.createdAtUtc))
            put("created_tz_iana", JsonPrimitive(task.createdTzIana))
            put("created_logical_date", JsonPrimitive(task.createdLogicalDate))
            task.firstStartedAtUtc?.let { put("first_started_at_utc", JsonPrimitive(it)) }
            put("completed_at_utc", task.completedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
            put("completed_logical_date", task.completedLogicalDate?.let { JsonPrimitive(it) } ?: JsonNull)
            put("deleted_at_utc", task.deletedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
        },
    )

    /**
     * Atomically commits the pinned `user_settings` singleton AND enqueues its UUIDv7 mutation to `sync_outbox`.
     */
    suspend fun commitUserSettingsWithOutbox(
        settings: UserSettingsEntity,
        nowUtc: Long,
        op: String = "upsert",
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ): UserSettingsEntity {
        return db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = db.userSettingsDao().getById(settings.id)
                val nextVersion = if (existing != null) existing.version + 1 else settings.version.coerceAtLeast(1)
                val persisted = settings.copy(
                    version = nextVersion,
                    updatedAtUtc = nowUtc,
                    syncState = "pending",
                )
                val payload = JsonObject(
                    buildMap {
                        put("id", JsonPrimitive(persisted.id))
                        put("profile_json", JsonPrimitive(persisted.profileJson))
                        put("preferences_json", JsonPrimitive(persisted.preferencesJson))
                        put("spend_settings_json", JsonPrimitive(persisted.spendSettingsJson))
                        put("app_settings_json", JsonPrimitive(persisted.appSettingsJson))
                        put("base_tags_json", JsonPrimitive(persisted.baseTagsJson))
                        put("custom_tags_json", JsonPrimitive(persisted.customTagsJson))
                        put("avatar_data_uri", persisted.avatarDataUri?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("version", JsonPrimitive(persisted.version))
                        put("updated_at_utc", JsonPrimitive(persisted.updatedAtUtc))
                        put("deleted_at_utc", persisted.deletedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
                    },
                )
                db.userSettingsDao().upsert(persisted)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = ENTITY_TYPE_USER_SETTINGS,
                        entityId = persisted.id.encodeToByteArray(),
                        op = op,
                        occurredAtUtc = nowUtc,
                        logicalDate = null,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
                persisted
            }
        }.also { db.invalidationTracker.refreshAsync() }
    }

    /**
     * Atomically commits a local UserMerchantRule upsert AND enqueues its UUIDv7 mutation to `sync_outbox`.
     */
    suspend fun commitMerchantRuleWithOutbox(
        rule: UserMerchantRuleEntity,
        nowUtc: Long,
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ): UserMerchantRuleEntity {
        return db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val persisted = rule.copy(
                    normalizedMerchant = rule.normalizedMerchant.trim(),
                    coreCategory = rule.coreCategory.trim().ifEmpty { "Other" },
                    updatedAtUtc = nowUtc,
                )
                val payload = JsonObject(
                    buildMap {
                        put("id", JsonPrimitive(UuidV7.formatBytes(persisted.id)))
                        put("normalized_merchant", JsonPrimitive(persisted.normalizedMerchant))
                        put("instrument_id", persisted.instrumentId?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("amount_bucket", persisted.amountBucket?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("core_category", JsonPrimitive(persisted.coreCategory))
                        put("subcategory", persisted.subcategory?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("updated_at_utc", JsonPrimitive(persisted.updatedAtUtc))
                    },
                )
                db.pinnedSyncDao().upsertMerchantRule(persisted)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = ENTITY_TYPE_USER_MERCHANT_RULE,
                        entityId = persisted.id,
                        op = "upsert",
                        occurredAtUtc = nowUtc,
                        logicalDate = null,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
                persisted
            }
        }.also { db.invalidationTracker.refreshAsync() }
    }

    /**
     * Atomically deletes a local UserMerchantRule AND enqueues its deletion to `sync_outbox`.
     */
    suspend fun deleteMerchantRuleWithOutbox(
        idBytes: ByteArray,
        nowUtc: Long,
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val payload = JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(UuidV7.formatBytes(idBytes)),
                        "deleted_at_utc" to JsonPrimitive(nowUtc),
                    ),
                )
                db.pinnedSyncDao().deleteMerchantRuleById(idBytes)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = ENTITY_TYPE_USER_MERCHANT_RULE,
                        entityId = idBytes,
                        op = "delete",
                        occurredAtUtc = nowUtc,
                        logicalDate = null,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    /**
     * Atomically commits a local Transaction upsert/delete AND appends its UUIDv7 mutation to sync_outbox,
     * bumping `version` on existing rows and serializing explicit `JsonNull` for cleared nullable fields.
     */
    suspend fun commitTransactionWithOutbox(
        tx: TransactionEntity,
        nowUtc: Long,
        op: String = "upsert",
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ): TransactionEntity {
        return db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = db.spendDao().getTransactionById(tx.id)
                val nextVersion = if (existing != null) existing.version + 1 else tx.version.coerceAtLeast(1)
                val persisted = tx.copy(
                    version = nextVersion,
                    syncState = "pending",
                )
                val payload = JsonObject(
                    buildMap {
                        put("envelope_id", persisted.envelopeId?.let { JsonPrimitive(UuidV7.formatBytes(it)) } ?: JsonNull)
                        put("merchant_id", persisted.merchantId?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("entry_type", JsonPrimitive(persisted.entryType))
                        put("tx_kind", JsonPrimitive(persisted.txKind))
                        put("amount_minor", JsonPrimitive(persisted.amountMinor))
                        put("currency_code", JsonPrimitive(persisted.currencyCode))
                        put("home_amount_minor", JsonPrimitive(persisted.homeAmountMinor))
                        put("is_discretionary", JsonPrimitive(persisted.isDiscretionary))
                        put("is_excluded_large", JsonPrimitive(persisted.isExcludedLarge))
                        put("status", JsonPrimitive(persisted.status))
                        put("fx_status", JsonPrimitive(persisted.fxStatus))
                        put("occurred_at_utc", JsonPrimitive(persisted.occurredAtUtc))
                        put("tz_iana", JsonPrimitive(persisted.tzIana))
                        put("logical_date", JsonPrimitive(persisted.logicalDate))
                        put("notes", persisted.notes?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("metadata_json", persisted.metadataJson?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("deleted_at_utc", persisted.deletedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
                    },
                )
                db.spendDao().upsertTransaction(persisted)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = "transaction",
                        entityId = persisted.id,
                        op = op,
                        occurredAtUtc = nowUtc,
                        logicalDate = persisted.logicalDate,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
                persisted
            }
        }.also { db.invalidationTracker.refreshAsync() }
    }

    /**
     * Atomically commits a local Envelope upsert/delete AND appends its UUIDv7 mutation to sync_outbox.
     */
    suspend fun commitEnvelopeWithOutbox(
        envelope: EnvelopeEntity,
        nowUtc: Long,
        op: String = "upsert",
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ): EnvelopeEntity {
        return db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = db.spendDao().getEnvelopeById(envelope.id)
                val nextVersion = if (existing != null) existing.version + 1 else envelope.version.coerceAtLeast(1)
                val persisted = envelope.copy(
                    version = nextVersion,
                    syncState = "pending",
                )
                val payload = JsonObject(
                    buildMap {
                        put("name", JsonPrimitive(persisted.name))
                        put("envelope_kind", JsonPrimitive(persisted.envelopeKind))
                        put("rollover_policy", JsonPrimitive(persisted.rolloverPolicy))
                        put("default_discretionary", JsonPrimitive(persisted.defaultDiscretionary))
                        put("archived_at_utc", persisted.archivedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("deleted_at_utc", persisted.deletedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
                    },
                )
                db.spendDao().upsertEnvelope(persisted)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = "envelope",
                        entityId = persisted.id,
                        op = op,
                        occurredAtUtc = nowUtc,
                        logicalDate = null,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
                persisted
            }
        }.also { db.invalidationTracker.refreshAsync() }
    }

    /**
     * Atomically commits a local BudgetAllocation upsert/delete AND appends its UUIDv7 mutation to sync_outbox.
     */
    suspend fun commitBudgetAllocationWithOutbox(
        allocation: BudgetAllocationEntity,
        nowUtc: Long,
        op: String = "upsert",
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ): BudgetAllocationEntity {
        return db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = db.spendDao().getBudgetAllocationById(allocation.id)
                val nextVersion = if (existing != null) existing.version + 1 else allocation.version.coerceAtLeast(1)
                val persisted = allocation.copy(
                    version = nextVersion,
                    syncState = "pending",
                )
                val payload = JsonObject(
                    buildMap {
                        put("envelope_id", JsonPrimitive(UuidV7.formatBytes(persisted.envelopeId)))
                        put("month_key", JsonPrimitive(persisted.monthKey))
                        put("start_date", JsonPrimitive(persisted.startDate))
                        put("end_date", JsonPrimitive(persisted.endDate))
                        put("currency_code", JsonPrimitive(persisted.currencyCode))
                        put("initial_assigned_minor", JsonPrimitive(persisted.initialAssignedMinor))
                        put("current_assigned_minor", JsonPrimitive(persisted.currentAssignedMinor))
                        put("active_days_mask", JsonPrimitive(persisted.activeDaysMask))
                        put("deleted_at_utc", persisted.deletedAtUtc?.let { JsonPrimitive(it) } ?: JsonNull)
                    },
                )
                db.spendDao().upsertBudgetAllocation(persisted)
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = "budget_allocation",
                        entityId = persisted.id,
                        op = op,
                        occurredAtUtc = nowUtc,
                        logicalDate = persisted.startDate,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
                persisted
            }
        }.also { db.invalidationTracker.refreshAsync() }
    }

    /**
     * Atomically replaces all local split rows for a transaction without touching sync_outbox.
     */
    suspend fun replaceTransactionSplitsLocal(
        txId: ByteArray,
        splits: List<TransactionSplitEntity>,
    ) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                db.spendDao().deleteSplitsForTransaction(txId)
                if (splits.isNotEmpty()) {
                    db.spendDao().upsertSplits(splits)
                }
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    override suspend fun getPendingOutboxBatch(limit: Int): List<PendingOutboxMutation> =
        db.syncOutboxDao().getPendingBatch(limit).map { row ->
            val entityIdStr = if (row.entityType == ENTITY_TYPE_USER_SETTINGS || row.entityId.size != 16) {
                row.entityId.decodeToString()
            } else {
                UuidV7.formatBytes(row.entityId)
            }
            PendingOutboxMutation(
                mutationId = UuidV7.formatBytes(row.mutationId),
                entityType = row.entityType,
                entityId = entityIdStr,
                op = row.op,
                occurredAtUtc = row.occurredAtUtc,
                logicalDate = row.logicalDate,
                payload = json.parseToJsonElement(row.payloadJson).jsonObject,
            )
        }

    override suspend fun markOutboxAcked(results: List<AppliedMutationResultDto>) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for (r in results) {
                    db.syncOutboxDao().markAcked(UuidV7.parseToBytes(r.mutationId))
                    if (r.entityType == ENTITY_TYPE_USER_SETTINGS) {
                        val keyBytes = r.entityId.encodeToByteArray()
                        if (db.syncOutboxDao().countUnackedForEntity(keyBytes) > 0) continue
                        db.userSettingsDao().markSynced(r.entityId, r.serverSeq)
                        continue
                    }
                    val entityBytes = UuidV7.parseToBytes(r.entityId)
                    // Guard: do NOT mark synced if a newer local mutation for this entity is still pending
                    if (db.syncOutboxDao().countUnackedForEntity(entityBytes) > 0) continue
                    when (r.entityType) {
                        "task" -> db.taskDao().markSynced(entityBytes, r.serverSeq)
                        "focus_segment" -> db.focusDao().markSegmentSynced(entityBytes, r.serverSeq)
                        "focus_pause" -> db.focusDao().markPauseSynced(entityBytes, r.serverSeq)
                        "envelope" -> db.spendDao().markEnvelopeSynced(entityBytes, r.serverSeq)
                        "budget_allocation" -> db.spendDao().markBudgetAllocationSynced(entityBytes, r.serverSeq)
                        "transaction" -> db.spendDao().markTransactionSynced(entityBytes, r.serverSeq)
                    }
                }
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    override suspend fun markOutboxFailed(mutationIds: List<String>, errorMessage: String) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for (id in mutationIds) {
                    db.syncOutboxDao().markFailed(UuidV7.parseToBytes(id), errorMessage.take(240))
                }
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    suspend fun resetDeadLetterOutbox(): Int =
        db.syncOutboxDao().resetDeadLetterLocal().also {
            if (it > 0) db.invalidationTracker.refreshAsync()
        }

    override suspend fun applyPulledChanges(changes: List<ChangelogRowDto>, newCursor: Long) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for (change in changes) {
                    val obj = change.payload as? JsonObject ?: continue
                    if (change.entityType == ENTITY_TYPE_USER_MERCHANT_RULE && change.op == "delete") {
                        val idStr = obj.str("id") ?: change.entityId
                        if (UuidV7.isValid(idStr)) {
                            val idBytes = UuidV7.parseToBytes(idStr)
                            if (db.syncOutboxDao().countUnackedForEntity(idBytes) == 0) {
                                db.pinnedSyncDao().deleteMerchantRuleById(idBytes)
                            }
                        }
                        continue
                    }
                    applySingleEntity(change.entityType, obj, change.serverSeq)
                }
                val prev = db.pinnedSyncDao().getSyncState()
                    ?: SyncStateEntity(id = 1, clientId = defaultClientId)
                db.pinnedSyncDao().upsertSyncState(
                    prev.copy(lastConfirmedPullSeq = maxOf(prev.lastConfirmedPullSeq, newCursor)),
                )
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    override suspend fun applyBootstrapSnapshot(snapshot: SyncBootstrapResponseDto, nowUtc: Long) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                snapshot.tasks.forEach { applySingleEntity("task", it, snapshot.serverHeadSeq) }
                snapshot.focusSegments.forEach { applySingleEntity("focus_segment", it, snapshot.serverHeadSeq) }
                snapshot.focusPauses.forEach { applySingleEntity("focus_pause", it, snapshot.serverHeadSeq) }
                snapshot.envelopes.forEach { applySingleEntity("envelope", it, snapshot.serverHeadSeq) }
                snapshot.budgetAllocations.forEach { applySingleEntity("budget_allocation", it, snapshot.serverHeadSeq) }
                snapshot.transactions.forEach { applySingleEntity("transaction", it, snapshot.serverHeadSeq) }

                snapshot.userSettings?.let { us ->
                    val keyBytes = us.id.encodeToByteArray()
                    if (db.syncOutboxDao().countUnackedForEntity(keyBytes) == 0) {
                        db.userSettingsDao().upsert(
                            UserSettingsEntity(
                                id = us.id,
                                profileJson = us.profileJson,
                                preferencesJson = us.preferencesJson,
                                spendSettingsJson = us.spendSettingsJson,
                                appSettingsJson = us.appSettingsJson,
                                baseTagsJson = us.baseTagsJson,
                                customTagsJson = us.customTagsJson,
                                avatarDataUri = us.avatarDataUri,
                                version = us.version,
                                serverSeq = if (us.serverSeq > 0L) us.serverSeq else snapshot.serverHeadSeq,
                                updatedAtUtc = us.updatedAtUtc,
                                deletedAtUtc = us.deletedAtUtc,
                                syncState = "synced",
                            ),
                        )
                    }
                }

                val guardedRules = buildList {
                    for (r in snapshot.userMerchantRules) {
                        val ruleIdBytes = UuidV7.parseToBytes(r.id)
                        if (db.syncOutboxDao().countUnackedForEntity(ruleIdBytes) > 0) continue
                        add(
                            UserMerchantRuleEntity(
                                id = ruleIdBytes,
                                normalizedMerchant = r.normalizedMerchant,
                                instrumentId = r.instrumentId,
                                amountBucket = r.amountBucket,
                                coreCategory = r.coreCategory,
                                subcategory = r.subcategory,
                                updatedAtUtc = r.updatedAtUtc,
                            ),
                        )
                    }
                }
                if (guardedRules.isNotEmpty()) {
                    db.pinnedSyncDao().upsertMerchantRules(guardedRules)
                }
                db.pinnedSyncDao().upsertBalanceCheckpoints(
                    snapshot.balanceCheckpoints.map { c ->
                        BalanceCheckpointEntity(
                            clientId = c.clientId,
                            envelopeId = UuidV7.parseToBytes(c.envelopeId),
                            asOfDate = c.asOfDate,
                            openingBalanceMinor = c.openingBalanceMinor,
                            asOfServerSeq = c.asOfServerSeq,
                        )
                    },
                )
                db.pinnedSyncDao().upsertMonthlyMetricRollups(
                    snapshot.monthlyMetricRollups.map { m ->
                        MonthlyMetricRollupEntity(
                            monthKey = m.monthKey,
                            metricKey = m.metricKey,
                            valueMinor = m.valueMinor,
                            valueJson = m.valueJson,
                            updatedAtUtc = m.updatedAtUtc,
                        )
                    },
                )
                val prev = db.pinnedSyncDao().getSyncState()
                    ?: SyncStateEntity(id = 1, clientId = defaultClientId)
                db.pinnedSyncDao().upsertSyncState(
                    prev.copy(
                        lastConfirmedPullSeq = snapshot.serverHeadSeq,
                        lastBootstrapAtUtc = nowUtc,
                        retentionFloorDate = snapshot.floorDate,
                    ),
                )
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    /**
     * Runs the 5-check nightly 95-day local eviction gate strictly leaf-to-parent,
     * completely bypassing sync_outbox, and reclaims freed SQLite pages via incremental_vacuum.
     */
    suspend fun runNightlyEviction(
        todayLogicalDate: String,
        retentionDays: Int = 95,
        vacuumPages: Int = 200,
    ): EvictionSummary {
        val cursor = getCursorState()
        val cutoffDate = Temporal.addDays(todayLogicalDate, -retentionDays)

        val summary = db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val evict = db.evictionDao()
                val pauses = evict.evictFocusPauses(cutoffDate, cursor.lastConfirmedPullSeq)
                val segments = evict.evictFocusSegments(cutoffDate, cursor.lastConfirmedPullSeq)
                val splits = evict.evictTransactionSplits(cutoffDate, cursor.lastConfirmedPullSeq)
                val txs = evict.evictTransactions(cutoffDate, cursor.lastConfirmedPullSeq)
                val tasks = evict.evictArchivedTasks(cutoffDate, cursor.lastConfirmedPullSeq)
                EvictionSummary(
                    cutoffDate = cutoffDate,
                    pausesDeleted = pauses,
                    segmentsDeleted = segments,
                    splitsDeleted = splits,
                    transactionsDeleted = txs,
                    tasksDeleted = tasks,
                )
            }
        }

        if (summary.totalDeleted > 0) {
            db.runIncrementalVacuum(vacuumPages)
        }
        return summary
    }

    /**
     * Safely clears already-synced local cache rows (`sync_state = 'synced'` with NO unacked
     * `sync_outbox` rows) strictly leaf-to-parent, bypassing `sync_outbox` completely so
     * `labserver` is NEVER sent delete tombstones, then runs `PRAGMA incremental_vacuum`.
     */
    suspend fun clearSyncedLocalCache(vacuumPages: Int = 200): Int {
        val deletedCount = db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val evict = db.evictionDao()
                val pauses = evict.clearSyncedFocusPauses()
                val segments = evict.clearSyncedFocusSegments()
                val splits = evict.clearSyncedTransactionSplits()
                val txs = evict.clearSyncedTransactions()
                val tasks = evict.clearSyncedArchivedTasks()
                val ackedOutbox = db.syncOutboxDao().clearAckedLocal()
                val sentRaw = db.rawNotificationOutboxDao().clearSentLocal()
                pauses + segments + splits + txs + tasks + ackedOutbox + sentRaw
            }
        }
        db.runIncrementalVacuum(vacuumPages)
        if (deletedCount > 0) {
            db.invalidationTracker.refreshAsync()
        }
        return deletedCount
    }

    /**
     * Clears completed and archived tasks.
     * - When [syncTombstonesToServer] is `false` (default): removes completed/archived rows locally
     *   without touching `sync_outbox`.
     * - When [syncTombstonesToServer] is `true`: marks them soft-deleted and enqueues tombstones
     *   in `sync_outbox` so `labserver` mirrors the cleanup.
     */
    suspend fun clearCompletedAndArchive(
        syncTombstonesToServer: Boolean,
        nowUtc: Long,
    ): Int {
        val count = if (!syncTombstonesToServer) {
            db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    db.taskDao().clearCompletedAndArchivedLocal()
                }
            }
        } else {
            val targets = db.taskDao().listCompletedAndArchivedNonDeleted()
            for ((index, task) in targets.withIndex()) {
                commitTaskWithOutbox(
                    task = task.copy(deletedAtUtc = nowUtc),
                    nowUtc = nowUtc + index,
                    op = "delete",
                )
            }
            targets.size
        }
        if (count > 0) {
            db.invalidationTracker.refreshAsync()
        }
        return count
    }

    /**
     * Strictly local workspace & profile reset: wipes local Room tables (leaf-to-parent)
     * without writing any delete tombstones to `sync_outbox` so `labserver` stays untouched.
     */
    suspend fun clearLocalWorkspaceCache() {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                db.focusDao().clearAllPausesLocal()
                db.focusDao().clearAllSegmentsLocal()
                db.spendDao().clearAllSplitsLocal()
                db.spendDao().clearAllTransactionsLocal()
                db.spendDao().clearAllBudgetAllocationsLocal()
                db.spendDao().clearAllEnvelopesLocal()
                db.taskDao().clearAllLocal()
                db.pinnedSyncDao().clearAllMerchantRulesLocal()
                db.pinnedSyncDao().clearAllBalanceCheckpointsLocal()
                db.pinnedSyncDao().clearAllMonthlyMetricRollupsLocal()
                db.pinnedSyncDao().clearSyncStateLocal()
                db.syncOutboxDao().clearAllLocal()
                db.rawNotificationOutboxDao().clearAllLocal()
                db.userSettingsDao().clearAllLocal()
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    /**
     * Resets the local pull cursor and bootstrap marker so the next sync performs a full
     * `/api/v1/sync/bootstrap` resync from `labserver`.
     */
    suspend fun resetSyncCursorForBootstrap() {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val prev = db.pinnedSyncDao().getSyncState()
                    ?: SyncStateEntity(id = 1, clientId = defaultClientId)
                db.pinnedSyncDao().upsertSyncState(
                    prev.copy(
                        lastConfirmedPullSeq = 0L,
                        lastBootstrapAtUtc = null,
                    ),
                )
            }
        }
    }

    /**
     * Builds a portable offline workspace JSON snapshot directly from local Room tables.
     */
    suspend fun exportLocalWorkspaceSnapshotJson(nowUtc: Long): String {
        val tasks = db.taskDao().listAllNonDeleted().map { t ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(UuidV7.formatBytes(t.id)))
                    putAll(buildTaskOutboxPayload(t))
                    put("version", JsonPrimitive(t.version))
                    put("server_seq", JsonPrimitive(t.serverSeq))
                },
            )
        }
        val segments = db.focusDao().listAllSegmentsNonDeleted().map { s ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(UuidV7.formatBytes(s.id)))
                    s.taskId?.let { put("task_id", JsonPrimitive(UuidV7.formatBytes(it))) }
                    put("segment_kind", JsonPrimitive(s.segmentKind))
                    put("planned_sec", JsonPrimitive(s.plannedSec))
                    put("actual_active_sec", JsonPrimitive(s.actualActiveSec))
                    put("overtime_sec", JsonPrimitive(s.overtimeSec))
                    put("paused_total_sec", JsonPrimitive(s.pausedTotalSec))
                    put("pause_count", JsonPrimitive(s.pauseCount))
                    s.terminationReason?.let { put("termination_reason", JsonPrimitive(it)) }
                    put("started_at_utc", JsonPrimitive(s.startedAtUtc))
                    s.endedAtUtc?.let { put("ended_at_utc", JsonPrimitive(it)) }
                    put("tz_iana", JsonPrimitive(s.tzIana))
                    put("logical_date", JsonPrimitive(s.logicalDate))
                    put("version", JsonPrimitive(s.version))
                    put("server_seq", JsonPrimitive(s.serverSeq))
                },
            )
        }
        val pauses = db.focusDao().listAllPausesNonDeleted().map { p ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(UuidV7.formatBytes(p.id)))
                    put("segment_id", JsonPrimitive(UuidV7.formatBytes(p.segmentId)))
                    put("paused_at_utc", JsonPrimitive(p.pausedAtUtc))
                    p.resumedAtUtc?.let { put("resumed_at_utc", JsonPrimitive(it)) }
                    p.reasonTag?.let { put("reason_tag", JsonPrimitive(it)) }
                    put("logical_date", JsonPrimitive(p.logicalDate))
                    put("version", JsonPrimitive(p.version))
                    put("server_seq", JsonPrimitive(p.serverSeq))
                },
            )
        }
        val envelopes = db.spendDao().listAllEnvelopesNonDeleted().map { e ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(UuidV7.formatBytes(e.id)))
                    put("name", JsonPrimitive(e.name))
                    put("envelope_kind", JsonPrimitive(e.envelopeKind))
                    put("rollover_policy", JsonPrimitive(e.rolloverPolicy))
                    put("default_discretionary", JsonPrimitive(e.defaultDiscretionary))
                    e.archivedAtUtc?.let { put("archived_at_utc", JsonPrimitive(it)) }
                    put("version", JsonPrimitive(e.version))
                    put("server_seq", JsonPrimitive(e.serverSeq))
                },
            )
        }
        val allocations = db.spendDao().listAllBudgetAllocationsNonDeleted().map { a ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(UuidV7.formatBytes(a.id)))
                    put("envelope_id", JsonPrimitive(UuidV7.formatBytes(a.envelopeId)))
                    put("month_key", JsonPrimitive(a.monthKey))
                    put("start_date", JsonPrimitive(a.startDate))
                    put("end_date", JsonPrimitive(a.endDate))
                    put("currency_code", JsonPrimitive(a.currencyCode))
                    put("initial_assigned_minor", JsonPrimitive(a.initialAssignedMinor))
                    put("current_assigned_minor", JsonPrimitive(a.currentAssignedMinor))
                    put("active_days_mask", JsonPrimitive(a.activeDaysMask))
                    put("version", JsonPrimitive(a.version))
                    put("server_seq", JsonPrimitive(a.serverSeq))
                },
            )
        }
        val transactions = db.spendDao().listAllActiveTransactions().map { tx ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(UuidV7.formatBytes(tx.id)))
                    tx.envelopeId?.let { put("envelope_id", JsonPrimitive(UuidV7.formatBytes(it))) }
                    tx.merchantId?.let { put("merchant_id", JsonPrimitive(it)) }
                    put("entry_type", JsonPrimitive(tx.entryType))
                    put("tx_kind", JsonPrimitive(tx.txKind))
                    put("amount_minor", JsonPrimitive(tx.amountMinor))
                    put("currency_code", JsonPrimitive(tx.currencyCode))
                    put("home_amount_minor", JsonPrimitive(tx.homeAmountMinor))
                    put("is_discretionary", JsonPrimitive(tx.isDiscretionary))
                    put("is_excluded_large", JsonPrimitive(tx.isExcludedLarge))
                    put("status", JsonPrimitive(tx.status))
                    put("fx_status", JsonPrimitive(tx.fxStatus))
                    put("occurred_at_utc", JsonPrimitive(tx.occurredAtUtc))
                    put("tz_iana", JsonPrimitive(tx.tzIana))
                    put("logical_date", JsonPrimitive(tx.logicalDate))
                    tx.notes?.let { put("notes", JsonPrimitive(it)) }
                    tx.metadataJson?.let { put("metadata_json", JsonPrimitive(it)) }
                    put("version", JsonPrimitive(tx.version))
                    put("server_seq", JsonPrimitive(tx.serverSeq))
                },
            )
        }
        val userSettings = db.userSettingsDao().getById(UserSettingsDocument.DEFAULT_ID)?.let { us ->
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(us.id))
                    put("profile_json", JsonPrimitive(us.profileJson))
                    put("preferences_json", JsonPrimitive(us.preferencesJson))
                    put("spend_settings_json", JsonPrimitive(us.spendSettingsJson))
                    put("app_settings_json", JsonPrimitive(us.appSettingsJson))
                    put("base_tags_json", JsonPrimitive(us.baseTagsJson))
                    put("custom_tags_json", JsonPrimitive(us.customTagsJson))
                    us.avatarDataUri?.let { put("avatar_data_uri", JsonPrimitive(it)) }
                    put("version", JsonPrimitive(us.version))
                    put("server_seq", JsonPrimitive(us.serverSeq))
                    put("updated_at_utc", JsonPrimitive(us.updatedAtUtc))
                },
            )
        }
        val root = JsonObject(
            buildMap {
                put("schema_version", JsonPrimitive(1))
                put("exported_at_utc", JsonPrimitive(nowUtc))
                put("tasks", JsonArray(tasks))
                put("focus_segments", JsonArray(segments))
                put("focus_pauses", JsonArray(pauses))
                put("envelopes", JsonArray(envelopes))
                put("budget_allocations", JsonArray(allocations))
                put("transactions", JsonArray(transactions))
                if (userSettings != null) {
                    put("user_settings", userSettings)
                }
            },
        )
        return root.toString()
    }

    /**
     * Safely imports a workspace JSON snapshot into local Room tables.
     * Supports both top-level arrays (`tasks`, `transactions`, ...) and server export envelopes
     * where entities are nested under `data` or `tables`.
     */
    suspend fun importLocalWorkspaceSnapshotJson(rawJson: String, nowUtc: Long): Int {
        val parsed = json.parseToJsonElement(rawJson).jsonObject
        val container = (parsed["data"] as? JsonObject)
            ?: (parsed["tables"] as? JsonObject)
            ?: parsed
        var imported = 0
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val arrayPairs = listOf(
                    "tasks" to "task",
                    "focus_segments" to "focus_segment",
                    "focus_pauses" to "focus_pause",
                    "envelopes" to "envelope",
                    "budget_allocations" to "budget_allocation",
                    "transactions" to "transaction",
                )
                for ((key, entityType) in arrayPairs) {
                    val arr = container[key] as? JsonArray ?: continue
                    for (elem in arr) {
                        val obj = elem as? JsonObject ?: continue
                        applySingleEntity(entityType, obj, 0L)
                        imported++
                    }
                }
                val usObj = (container["user_settings"] as? JsonObject)
                    ?: ((container["user_settings"] as? JsonArray)?.firstOrNull() as? JsonObject)
                if (usObj != null) {
                    applySingleEntity(ENTITY_TYPE_USER_SETTINGS, usObj, 0L)
                    imported++
                }
            }
        }
        if (imported > 0) {
            db.invalidationTracker.refreshAsync()
        }
        return imported
    }

    private suspend fun applySingleEntity(entityType: String, obj: JsonObject, fallbackSeq: Long) {
        if (entityType == ENTITY_TYPE_USER_SETTINGS) {
            val settingsId = obj.str("id")?.takeIf { it.isNotBlank() } ?: UserSettingsDocument.DEFAULT_ID
            val keyBytes = settingsId.encodeToByteArray()
            if (db.syncOutboxDao().countUnackedForEntity(keyBytes) > 0) return
            // Guard against sparse delete tombstones overwriting local settings with empty JSON.
            val hasPayloadFields = obj.str("profile_json") != null ||
                obj.str("preferences_json") != null ||
                obj.str("spend_settings_json") != null ||
                obj.str("app_settings_json") != null
            if (!hasPayloadFields && obj.epochMs("deleted_at_utc") != null) return
            val seq = maxOf(fallbackSeq, obj.lng("server_seq") ?: 0L)
            db.userSettingsDao().upsert(
                UserSettingsEntity(
                    id = settingsId,
                    profileJson = obj.str("profile_json") ?: "{}",
                    preferencesJson = obj.str("preferences_json") ?: "{}",
                    spendSettingsJson = obj.str("spend_settings_json") ?: "{}",
                    appSettingsJson = obj.str("app_settings_json") ?: "{}",
                    baseTagsJson = obj.str("base_tags_json") ?: "[]",
                    customTagsJson = obj.str("custom_tags_json") ?: "[]",
                    avatarDataUri = obj.str("avatar_data_uri"),
                    version = obj.int("version") ?: 1,
                    serverSeq = seq,
                    updatedAtUtc = obj.epochMs("updated_at_utc") ?: 0L,
                    deletedAtUtc = obj.epochMs("deleted_at_utc"),
                    syncState = "synced",
                ),
            )
            return
        }

        val idStr = obj.str("id") ?: return
        if (!UuidV7.isValid(idStr)) return
        val idBytes = UuidV7.parseToBytes(idStr)
        // Guard: preserve unpushed local-first mutations rather than clobbering them during a concurrent pull
        if (db.syncOutboxDao().countUnackedForEntity(idBytes) > 0) return
        val seq = maxOf(fallbackSeq, obj.lng("server_seq") ?: 0L)

        when (entityType) {
            ENTITY_TYPE_USER_MERCHANT_RULE -> {
                val normalized = obj.str("normalized_merchant")?.trim().orEmpty()
                if (normalized.isNotEmpty()) {
                    db.pinnedSyncDao().upsertMerchantRule(
                        UserMerchantRuleEntity(
                            id = idBytes,
                            normalizedMerchant = normalized,
                            instrumentId = obj.str("instrument_id"),
                            amountBucket = obj.str("amount_bucket"),
                            coreCategory = obj.str("core_category")?.trim()?.ifEmpty { "Other" } ?: "Other",
                            subcategory = obj.str("subcategory"),
                            updatedAtUtc = obj.lng("updated_at_utc") ?: 0L,
                        ),
                    )
                }
            }
            "task" -> db.taskDao().upsert(
                TaskEntity(
                    id = idBytes,
                    recurrenceRuleId = obj.str("recurrence_rule_id"),
                    title = obj.str("title") ?: "Untitled",
                    priority = TaskPriority.fromWire(obj.int("priority") ?: 3).value,
                    status = obj.str("status") ?: "open",
                    estimatedSec = obj.int("estimated_sec"),
                    initialDueLocalDate = obj.str("initial_due_local_date"),
                    dueLocalDate = obj.str("due_local_date"),
                    dueTimeLocal = obj.str("due_time_local"),
                    rescheduleCount = obj.int("reschedule_count") ?: 0,
                    reminderAtUtc = obj.lng("reminder_at_utc"),
                    reminderPreset = ReminderPreset.fromWire(obj.str("reminder_preset")).wireValue,
                    reminderCustomValue = obj.int("reminder_custom_value"),
                    reminderCustomUnit = obj.str("reminder_custom_unit"),
                    notes = obj.str("notes"),
                    subtasksJson = obj.str("subtasks_json"),
                    tagsJson = obj.str("tags_json"),
                    createdAtUtc = obj.lng("created_at_utc") ?: 0L,
                    createdTzIana = obj.str("created_tz_iana") ?: Temporal.DEFAULT_TZ_IANA,
                    createdLogicalDate = obj.str("created_logical_date") ?: "1970-01-01",
                    firstStartedAtUtc = obj.lng("first_started_at_utc"),
                    completedAtUtc = obj.lng("completed_at_utc"),
                    completedLogicalDate = obj.str("completed_logical_date"),
                    version = obj.int("version") ?: 1,
                    serverSeq = seq,
                    syncState = "synced",
                    deletedAtUtc = obj.lng("deleted_at_utc"),
                ),
            )
            "focus_segment" -> db.focusDao().upsertSegment(
                FocusSegmentEntity(
                    id = idBytes,
                    taskId = obj.str("task_id")?.takeIf { UuidV7.isValid(it) }?.let { UuidV7.parseToBytes(it) },
                    segmentKind = obj.str("segment_kind") ?: "work",
                    plannedSec = obj.int("planned_sec") ?: 1500,
                    actualActiveSec = obj.int("actual_active_sec") ?: 0,
                    overtimeSec = obj.int("overtime_sec") ?: 0,
                    pausedTotalSec = obj.int("paused_total_sec") ?: 0,
                    pauseCount = obj.int("pause_count") ?: 0,
                    terminationReason = obj.str("termination_reason"),
                    startedAtUtc = obj.lng("started_at_utc") ?: 0L,
                    endedAtUtc = obj.lng("ended_at_utc"),
                    tzIana = obj.str("tz_iana") ?: Temporal.DEFAULT_TZ_IANA,
                    logicalDate = obj.str("logical_date") ?: "1970-01-01",
                    version = obj.int("version") ?: 1,
                    serverSeq = seq,
                    syncState = "synced",
                    deletedAtUtc = obj.lng("deleted_at_utc"),
                ),
            )
            "focus_pause" -> {
                val segId = obj.str("segment_id")?.takeIf { UuidV7.isValid(it) } ?: return
                val segBytes = UuidV7.parseToBytes(segId)
                val pausedAtUtc = obj.lng("paused_at_utc") ?: 0L
                val parentSegment = db.focusDao().getSegmentById(segBytes)
                val resolvedLogicalDate = obj.str("logical_date")
                    ?: parentSegment?.logicalDate
                    ?: Temporal.computeLogicalDate(pausedAtUtc, parentSegment?.tzIana ?: Temporal.DEFAULT_TZ_IANA)
                db.focusDao().upsertPause(
                    FocusPauseEntity(
                        id = idBytes,
                        segmentId = segBytes,
                        pausedAtUtc = pausedAtUtc,
                        resumedAtUtc = obj.lng("resumed_at_utc"),
                        reasonTag = obj.str("reason_tag"),
                        logicalDate = resolvedLogicalDate,
                        version = obj.int("version") ?: 1,
                        serverSeq = seq,
                        syncState = "synced",
                        deletedAtUtc = obj.lng("deleted_at_utc"),
                    ),
                )
            }
            "envelope" -> db.spendDao().upsertEnvelope(
                EnvelopeEntity(
                    id = idBytes,
                    name = obj.str("name") ?: "Operating",
                    envelopeKind = obj.str("envelope_kind") ?: "operating",
                    rolloverPolicy = obj.str("rollover_policy") ?: "carry_forward",
                    defaultDiscretionary = obj.int("default_discretionary") ?: 1,
                    archivedAtUtc = obj.lng("archived_at_utc"),
                    version = obj.int("version") ?: 1,
                    serverSeq = seq,
                    syncState = "synced",
                    deletedAtUtc = obj.lng("deleted_at_utc"),
                ),
            )
            "budget_allocation" -> {
                val envId = obj.str("envelope_id")?.takeIf { UuidV7.isValid(it) } ?: return
                db.spendDao().upsertBudgetAllocation(
                    BudgetAllocationEntity(
                        id = idBytes,
                        envelopeId = UuidV7.parseToBytes(envId),
                        monthKey = obj.str("month_key") ?: "1970-01",
                        startDate = obj.str("start_date") ?: "1970-01-01",
                        endDate = obj.str("end_date") ?: "1970-01-31",
                        currencyCode = obj.str("currency_code") ?: "CAD",
                        initialAssignedMinor = obj.lng("initial_assigned_minor") ?: 0L,
                        currentAssignedMinor = obj.lng("current_assigned_minor") ?: 0L,
                        activeDaysMask = obj.int("active_days_mask") ?: Temporal.ACTIVE_DAYS_MON_FRI,
                        version = obj.int("version") ?: 1,
                        serverSeq = seq,
                        syncState = "synced",
                        deletedAtUtc = obj.lng("deleted_at_utc"),
                    ),
                )
            }
            "transaction" -> db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = idBytes,
                    envelopeId = obj.str("envelope_id")?.takeIf { UuidV7.isValid(it) }?.let { UuidV7.parseToBytes(it) },
                    merchantId = obj.str("merchant_id"),
                    entryType = obj.str("entry_type") ?: "PURCHASE",
                    txKind = obj.str("tx_kind") ?: "EXPENSE",
                    amountMinor = obj.lng("amount_minor") ?: 0L,
                    currencyCode = obj.str("currency_code") ?: "CAD",
                    homeAmountMinor = obj.lng("home_amount_minor") ?: (obj.lng("amount_minor") ?: 0L),
                    isDiscretionary = obj.int("is_discretionary") ?: 1,
                    isExcludedLarge = obj.int("is_excluded_large") ?: 0,
                    status = obj.str("status") ?: "PENDING_INBOX",
                    fxStatus = obj.str("fx_status") ?: "DOMESTIC",
                    occurredAtUtc = obj.lng("occurred_at_utc") ?: 0L,
                    tzIana = obj.str("tz_iana") ?: Temporal.DEFAULT_TZ_IANA,
                    logicalDate = obj.str("logical_date") ?: "1970-01-01",
                    notes = obj.str("notes"),
                    metadataJson = obj.str("metadata_json"),
                    version = obj.int("version") ?: 1,
                    serverSeq = seq,
                    syncState = "synced",
                    deletedAtUtc = obj.lng("deleted_at_utc"),
                ),
            )
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.lng(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    @OptIn(ExperimentalTime::class)
    private fun JsonObject.epochMs(key: String): Long? {
        val prim = this[key] as? JsonPrimitive ?: return null
        prim.longOrNull?.let { return it }
        val raw = prim.contentOrNull?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return it }
        return runCatching { Instant.parse(raw).toEpochMilliseconds() }.getOrNull()
    }

    companion object {
        const val ENTITY_TYPE_USER_SETTINGS = "user_settings"
const val ENTITY_TYPE_USER_MERCHANT_RULE = "user_merchant_rule"
    }
}
