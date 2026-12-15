package com.hyder.tudu.data.local

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.AppliedMutationResultDto
import com.hyder.tudu.shared.sync.ChangelogRowDto
import com.hyder.tudu.shared.sync.PendingOutboxMutation
import com.hyder.tudu.shared.sync.SyncBootstrapResponseDto
import com.hyder.tudu.shared.sync.SyncCursorState
import com.hyder.tudu.shared.sync.SyncLocalStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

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
     * Atomically commits a local Task upsert AND appends its UUIDv7 mutation to sync_outbox.
     */
    suspend fun commitTaskWithOutbox(
        task: TaskEntity,
        nowUtc: Long,
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ) {
        val payload = JsonObject(
            buildMap {
                put("title", JsonPrimitive(task.title))
                put("priority", JsonPrimitive(task.priority))
                put("status", JsonPrimitive(task.status))
                task.estimatedSec?.let { put("estimated_sec", JsonPrimitive(it)) }
                task.initialDueLocalDate?.let { put("initial_due_local_date", JsonPrimitive(it)) }
                task.dueLocalDate?.let { put("due_local_date", JsonPrimitive(it)) }
                put("reschedule_count", JsonPrimitive(task.rescheduleCount))
                task.notes?.let { put("notes", JsonPrimitive(it)) }
                put("created_at_utc", JsonPrimitive(task.createdAtUtc))
                put("created_tz_iana", JsonPrimitive(task.createdTzIana))
                put("created_logical_date", JsonPrimitive(task.createdLogicalDate))
                task.completedAtUtc?.let { put("completed_at_utc", JsonPrimitive(it)) }
                task.completedLogicalDate?.let { put("completed_logical_date", JsonPrimitive(it)) }
            },
        )
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                db.taskDao().upsert(task.copy(syncState = "pending"))
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = "task",
                        entityId = task.id,
                        op = "upsert",
                        occurredAtUtc = nowUtc,
                        logicalDate = task.createdLogicalDate,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
            }
        }
    }

    /**
     * Atomically commits a local Transaction upsert AND appends its UUIDv7 mutation to sync_outbox.
     */
    suspend fun commitTransactionWithOutbox(
        tx: TransactionEntity,
        nowUtc: Long,
        mutationId: ByteArray = UuidV7.generateBytes(nowUtc),
    ) {
        val payload = JsonObject(
            buildMap {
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
            },
        )
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                db.spendDao().upsertTransaction(tx.copy(syncState = "pending"))
                db.syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        mutationId = mutationId,
                        entityType = "transaction",
                        entityId = tx.id,
                        op = "upsert",
                        occurredAtUtc = nowUtc,
                        logicalDate = tx.logicalDate,
                        payloadJson = payload.toString(),
                        status = "pending",
                        createdAtUtc = nowUtc,
                    ),
                )
            }
        }
    }

    override suspend fun getPendingOutboxBatch(limit: Int): List<PendingOutboxMutation> =
        db.syncOutboxDao().getPendingBatch(limit).map { row ->
            PendingOutboxMutation(
                mutationId = UuidV7.formatBytes(row.mutationId),
                entityType = row.entityType,
                entityId = UuidV7.formatBytes(row.entityId),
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
                    val entityBytes = UuidV7.parseToBytes(r.entityId)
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
    }

    override suspend fun markOutboxFailed(mutationIds: List<String>, errorMessage: String) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for (id in mutationIds) {
                    db.syncOutboxDao().markFailed(UuidV7.parseToBytes(id), errorMessage.take(240))
                }
            }
        }
    }

    override suspend fun applyPulledChanges(changes: List<ChangelogRowDto>, newCursor: Long) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for (change in changes) {
                    val obj = change.payload as? JsonObject ?: continue
                    applySingleEntity(change.entityType, obj, change.serverSeq)
                }
                val prev = db.pinnedSyncDao().getSyncState()
                    ?: SyncStateEntity(id = 1, clientId = defaultClientId)
                db.pinnedSyncDao().upsertSyncState(
                    prev.copy(lastConfirmedPullSeq = maxOf(prev.lastConfirmedPullSeq, newCursor)),
                )
            }
        }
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

                db.pinnedSyncDao().upsertMerchantRules(
                    snapshot.userMerchantRules.map { r ->
                        UserMerchantRuleEntity(
                            id = UuidV7.parseToBytes(r.id),
                            normalizedMerchant = r.normalizedMerchant,
                            instrumentId = r.instrumentId,
                            amountBucket = r.amountBucket,
                            coreCategory = r.coreCategory,
                            subcategory = r.subcategory,
                            updatedAtUtc = r.updatedAtUtc,
                        )
                    },
                )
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

    private suspend fun applySingleEntity(entityType: String, obj: JsonObject, fallbackSeq: Long) {
        val idStr = obj.str("id") ?: return
        if (!UuidV7.isValid(idStr)) return
        val idBytes = UuidV7.parseToBytes(idStr)
        val seq = obj.lng("server_seq") ?: fallbackSeq

        when (entityType) {
            "task" -> db.taskDao().upsert(
                TaskEntity(
                    id = idBytes,
                    recurrenceRuleId = obj.str("recurrence_rule_id"),
                    title = obj.str("title") ?: "Untitled",
                    priority = obj.int("priority") ?: 3,
                    status = obj.str("status") ?: "open",
                    estimatedSec = obj.int("estimated_sec"),
                    initialDueLocalDate = obj.str("initial_due_local_date"),
                    dueLocalDate = obj.str("due_local_date"),
                    rescheduleCount = obj.int("reschedule_count") ?: 0,
                    reminderAtUtc = obj.lng("reminder_at_utc"),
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
}
