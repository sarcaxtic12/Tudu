package com.hyder.tudu.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Upsert
    suspend fun upsert(task: TaskEntity)

    @Upsert
    suspend fun upsertAll(tasks: List<TaskEntity>)

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: ByteArray): TaskEntity?

    @Query("SELECT * FROM tasks WHERE deleted_at_utc IS NULL ORDER BY priority ASC, created_logical_date DESC, id DESC")
    fun observeActiveTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deleted_at_utc IS NULL ORDER BY priority ASC, created_logical_date DESC, id DESC")
    suspend fun listAllNonDeleted(): List<TaskEntity>

    @Query("SELECT COUNT(*) FROM tasks")
    suspend fun countAll(): Int

    @Query("UPDATE tasks SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markSynced(id: ByteArray, serverSeq: Long)
}

@Dao
interface FocusDao {
    @Upsert
    suspend fun upsertSegment(segment: FocusSegmentEntity)

    @Upsert
    suspend fun upsertSegments(segments: List<FocusSegmentEntity>)

    @Upsert
    suspend fun upsertPause(pause: FocusPauseEntity)

    @Upsert
    suspend fun upsertPauses(pauses: List<FocusPauseEntity>)

    @Query("SELECT * FROM focus_segments WHERE id = :id LIMIT 1")
    suspend fun getSegmentById(id: ByteArray): FocusSegmentEntity?

    @Query("SELECT * FROM focus_segments WHERE deleted_at_utc IS NULL AND logical_date = :logicalDate ORDER BY started_at_utc ASC")
    fun observeSegmentsForLogicalDate(logicalDate: String): Flow<List<FocusSegmentEntity>>

    @Query("SELECT * FROM focus_segments WHERE deleted_at_utc IS NULL AND segment_kind = 'work' AND task_id IS NOT NULL")
    fun observeAllWorkSegmentsWithTask(): Flow<List<FocusSegmentEntity>>

    @Query("SELECT * FROM focus_segments WHERE deleted_at_utc IS NULL AND task_id = :taskId")
    suspend fun getSegmentsForTask(taskId: ByteArray): List<FocusSegmentEntity>

    @Query("SELECT * FROM focus_pauses WHERE deleted_at_utc IS NULL AND logical_date = :logicalDate ORDER BY paused_at_utc ASC")
    suspend fun getPausesForLogicalDate(logicalDate: String): List<FocusPauseEntity>

    @Query("SELECT COUNT(*) FROM focus_segments")
    suspend fun countSegments(): Int

    @Query("SELECT COUNT(*) FROM focus_pauses")
    suspend fun countPauses(): Int

    @Query("UPDATE focus_segments SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markSegmentSynced(id: ByteArray, serverSeq: Long)

    @Query("UPDATE focus_pauses SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markPauseSynced(id: ByteArray, serverSeq: Long)
}

@Dao
interface SpendDao {
    @Upsert
    suspend fun upsertEnvelope(envelope: EnvelopeEntity)

    @Upsert
    suspend fun upsertEnvelopes(envelopes: List<EnvelopeEntity>)

    @Upsert
    suspend fun upsertBudgetAllocation(allocation: BudgetAllocationEntity)

    @Upsert
    suspend fun upsertBudgetAllocations(allocations: List<BudgetAllocationEntity>)

    @Upsert
    suspend fun upsertTransaction(transaction: TransactionEntity)

    @Upsert
    suspend fun upsertTransactions(transactions: List<TransactionEntity>)

    @Upsert
    suspend fun upsertSplits(splits: List<TransactionSplitEntity>)

    @Query("DELETE FROM transaction_splits WHERE transaction_id = :txId")
    suspend fun deleteSplitsForTransaction(txId: ByteArray)

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun countTransactions(): Int

    @Query("SELECT COUNT(*) FROM transaction_splits")
    suspend fun countSplits(): Int

    @Query("SELECT COUNT(*) FROM envelopes")
    suspend fun countEnvelopes(): Int

    @Query("SELECT COUNT(*) FROM budget_allocations")
    suspend fun countBudgetAllocations(): Int

    @Query("UPDATE transactions SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markTransactionSynced(id: ByteArray, serverSeq: Long)

    @Query("UPDATE envelopes SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markEnvelopeSynced(id: ByteArray, serverSeq: Long)

    @Query("UPDATE budget_allocations SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markBudgetAllocationSynced(id: ByteArray, serverSeq: Long)
}

@Dao
interface PinnedSyncDao {
    @Upsert
    suspend fun upsertMerchantRules(rules: List<UserMerchantRuleEntity>)

    @Upsert
    suspend fun upsertBalanceCheckpoints(checkpoints: List<BalanceCheckpointEntity>)

    @Upsert
    suspend fun upsertMonthlyMetricRollups(rollups: List<MonthlyMetricRollupEntity>)

    @Query("SELECT * FROM balance_checkpoints")
    suspend fun listBalanceCheckpoints(): List<BalanceCheckpointEntity>

    @Query("SELECT * FROM monthly_metric_rollups")
    suspend fun listMonthlyMetricRollups(): List<MonthlyMetricRollupEntity>

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    suspend fun getSyncState(): SyncStateEntity?

    @Upsert
    suspend fun upsertSyncState(state: SyncStateEntity)
}

@Dao
interface SyncOutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(mutation: SyncOutboxEntity)

    @Query("SELECT * FROM sync_outbox WHERE status = 'pending' ORDER BY created_at_utc ASC LIMIT :limit")
    suspend fun getPendingBatch(limit: Int): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'pending'")
    suspend fun countPending(): Int

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE entity_id = :entityId AND status != 'acked'")
    suspend fun countUnackedForEntity(entityId: ByteArray): Int

    @Query("UPDATE sync_outbox SET status = 'acked', last_error = NULL WHERE mutation_id = :mutationId")
    suspend fun markAcked(mutationId: ByteArray)

    @Query("UPDATE sync_outbox SET attempt_count = attempt_count + 1, last_error = :error WHERE mutation_id = :mutationId")
    suspend fun markFailed(mutationId: ByteArray, error: String)

    @Query("DELETE FROM sync_outbox WHERE status = 'acked' AND created_at_utc < :beforeUtc")
    suspend fun pruneAckedBefore(beforeUtc: Long): Int
}

/**
 * 5-Check Nightly 95-Day Local Eviction Gate.
 * Every DELETE executes strictly leaf-to-parent and NEVER writes to sync_outbox:
 *   1. logical_date < :cutoffDate (local_today - 95 days)
 *   2. sync_state = 'synced'
 *   3. NOT EXISTS unacked sync_outbox row for that entity_id
 *   4. server_seq <= :lastConfirmedPullSeq
 *   5. Operates strictly on windowed operational tables (NEVER pinned tables or open tasks).
 */
@Dao
interface EvictionDao {
    @Query(
        """
        DELETE FROM focus_pauses
        WHERE logical_date < :cutoffDate
          AND sync_state = 'synced'
          AND server_seq <= :lastConfirmedPullSeq
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = focus_pauses.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun evictFocusPauses(cutoffDate: String, lastConfirmedPullSeq: Long): Int

    @Query(
        """
        DELETE FROM focus_segments
        WHERE logical_date < :cutoffDate
          AND sync_state = 'synced'
          AND server_seq <= :lastConfirmedPullSeq
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = focus_segments.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun evictFocusSegments(cutoffDate: String, lastConfirmedPullSeq: Long): Int

    @Query(
        """
        DELETE FROM transaction_splits
        WHERE logical_date < :cutoffDate
          AND sync_state = 'synced'
          AND server_seq <= :lastConfirmedPullSeq
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = transaction_splits.transaction_id AND o.status != 'acked'
          )
        """,
    )
    suspend fun evictTransactionSplits(cutoffDate: String, lastConfirmedPullSeq: Long): Int

    @Query(
        """
        DELETE FROM transactions
        WHERE logical_date < :cutoffDate
          AND sync_state = 'synced'
          AND server_seq <= :lastConfirmedPullSeq
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = transactions.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun evictTransactions(cutoffDate: String, lastConfirmedPullSeq: Long): Int

    @Query(
        """
        DELETE FROM tasks
        WHERE status != 'open'
          AND COALESCE(completed_logical_date, created_logical_date) < :cutoffDate
          AND sync_state = 'synced'
          AND server_seq <= :lastConfirmedPullSeq
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = tasks.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun evictArchivedTasks(cutoffDate: String, lastConfirmedPullSeq: Long): Int
}
