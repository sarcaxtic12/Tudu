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

    @Query("SELECT * FROM tasks WHERE deleted_at_utc IS NULL AND status IN ('completed', 'archived')")
    suspend fun listCompletedAndArchivedNonDeleted(): List<TaskEntity>

    @Query("DELETE FROM tasks WHERE status IN ('completed', 'archived')")
    suspend fun clearCompletedAndArchivedLocal(): Int

    @Query("DELETE FROM tasks")
    suspend fun clearAllLocal()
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

    @Query("SELECT * FROM focus_segments WHERE deleted_at_utc IS NULL ORDER BY started_at_utc ASC")
    suspend fun listAllSegmentsNonDeleted(): List<FocusSegmentEntity>

    @Query("SELECT * FROM focus_pauses WHERE deleted_at_utc IS NULL ORDER BY paused_at_utc ASC")
    suspend fun listAllPausesNonDeleted(): List<FocusPauseEntity>

    @Query("DELETE FROM focus_pauses")
    suspend fun clearAllPausesLocal()

    @Query("DELETE FROM focus_segments")
    suspend fun clearAllSegmentsLocal()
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

    @Query("SELECT * FROM transactions WHERE deleted_at_utc IS NULL ORDER BY logical_date DESC, occurred_at_utc DESC")
    fun observeActiveTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deleted_at_utc IS NULL AND status = 'PENDING_INBOX' ORDER BY occurred_at_utc DESC")
    fun observePendingInboxTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: ByteArray): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE deleted_at_utc IS NULL AND logical_date LIKE :monthPrefix || '%' ORDER BY logical_date DESC, occurred_at_utc DESC")
    suspend fun listActiveTransactionsForMonth(monthPrefix: String): List<TransactionEntity>

    @Query("SELECT * FROM transaction_splits WHERE transaction_id = :txId ORDER BY id ASC")
    fun observeSplitsForTransaction(txId: ByteArray): Flow<List<TransactionSplitEntity>>

    @Query("SELECT * FROM transaction_splits WHERE transaction_id = :txId ORDER BY id ASC")
    suspend fun getSplitsForTransaction(txId: ByteArray): List<TransactionSplitEntity>

    @Query("SELECT * FROM transaction_splits ORDER BY id ASC")
    fun observeAllSplits(): Flow<List<TransactionSplitEntity>>

    @Query("SELECT * FROM transaction_splits WHERE logical_date LIKE :monthPrefix || '%' ORDER BY id ASC")
    suspend fun listSplitsForMonth(monthPrefix: String): List<TransactionSplitEntity>

    @Query("SELECT * FROM envelopes WHERE deleted_at_utc IS NULL AND archived_at_utc IS NULL ORDER BY name ASC")
    fun observeActiveEnvelopes(): Flow<List<EnvelopeEntity>>

    @Query("SELECT * FROM envelopes WHERE deleted_at_utc IS NULL AND archived_at_utc IS NULL ORDER BY name ASC")
    suspend fun listActiveEnvelopes(): List<EnvelopeEntity>

    @Query("SELECT * FROM envelopes WHERE id = :id LIMIT 1")
    suspend fun getEnvelopeById(id: ByteArray): EnvelopeEntity?

    @Query("SELECT * FROM budget_allocations WHERE deleted_at_utc IS NULL AND month_key = :monthKey")
    fun observeBudgetAllocationsForMonth(monthKey: String): Flow<List<BudgetAllocationEntity>>

    @Query("SELECT * FROM budget_allocations WHERE deleted_at_utc IS NULL")
    fun observeAllActiveBudgetAllocations(): Flow<List<BudgetAllocationEntity>>

    @Query("SELECT * FROM budget_allocations WHERE id = :id LIMIT 1")
    suspend fun getBudgetAllocationById(id: ByteArray): BudgetAllocationEntity?

    @Query("SELECT * FROM budget_allocations WHERE deleted_at_utc IS NULL AND month_key = :monthKey")
    suspend fun getBudgetAllocationsForMonth(monthKey: String): List<BudgetAllocationEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun countTransactions(): Int

    @Query("SELECT COUNT(*) FROM transaction_splits")
    suspend fun countSplits(): Int

    @Query("SELECT COUNT(*) FROM envelopes")
    suspend fun countEnvelopes(): Int

    @Query("SELECT COUNT(*) FROM budget_allocations")
    suspend fun countBudgetAllocations(): Int

    @Query("SELECT * FROM transactions WHERE deleted_at_utc IS NULL ORDER BY logical_date DESC, occurred_at_utc DESC")
    suspend fun listAllActiveTransactions(): List<TransactionEntity>

    @Query("DELETE FROM transaction_splits")
    suspend fun clearAllSplitsLocal()

    @Query("DELETE FROM transactions")
    suspend fun clearAllTransactionsLocal()

    @Query("UPDATE transactions SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markTransactionSynced(id: ByteArray, serverSeq: Long)

    @Query("UPDATE envelopes SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markEnvelopeSynced(id: ByteArray, serverSeq: Long)

    @Query("UPDATE budget_allocations SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markBudgetAllocationSynced(id: ByteArray, serverSeq: Long)

    @Query("SELECT * FROM envelopes WHERE deleted_at_utc IS NULL")
    suspend fun listAllEnvelopesNonDeleted(): List<EnvelopeEntity>

    @Query("SELECT * FROM budget_allocations WHERE deleted_at_utc IS NULL")
    suspend fun listAllBudgetAllocationsNonDeleted(): List<BudgetAllocationEntity>

    @Query("DELETE FROM budget_allocations")
    suspend fun clearAllBudgetAllocationsLocal()

    @Query("DELETE FROM envelopes")
    suspend fun clearAllEnvelopesLocal()
}

@Dao
interface PinnedSyncDao {
    @Upsert
    suspend fun upsertMerchantRule(rule: UserMerchantRuleEntity)

    @Upsert
    suspend fun upsertMerchantRules(rules: List<UserMerchantRuleEntity>)

    @Query("SELECT * FROM user_merchant_rules ORDER BY updated_at_utc DESC")
    fun observeMerchantRules(): Flow<List<UserMerchantRuleEntity>>

    @Query("SELECT * FROM user_merchant_rules ORDER BY updated_at_utc DESC")
    suspend fun listMerchantRules(): List<UserMerchantRuleEntity>

    @Query("DELETE FROM user_merchant_rules WHERE id = :id")
    suspend fun deleteMerchantRuleById(id: ByteArray)

    @Query("DELETE FROM balance_checkpoints")
    suspend fun clearAllBalanceCheckpointsLocal()

    @Query("DELETE FROM monthly_metric_rollups WHERE metric_key LIKE 'spend_%' OR metric_key = 'month_settled'")
    suspend fun clearSpendMetricRollupsLocal()

    @Upsert
    suspend fun upsertBalanceCheckpoints(checkpoints: List<BalanceCheckpointEntity>)

    @Upsert
    suspend fun upsertMonthlyMetricRollup(rollup: MonthlyMetricRollupEntity)

    @Upsert
    suspend fun upsertMonthlyMetricRollups(rollups: List<MonthlyMetricRollupEntity>)

    @Query("SELECT * FROM balance_checkpoints")
    suspend fun listBalanceCheckpoints(): List<BalanceCheckpointEntity>

    @Query("SELECT * FROM monthly_metric_rollups ORDER BY month_key DESC, metric_key ASC")
    fun observeMonthlyMetricRollups(): Flow<List<MonthlyMetricRollupEntity>>

    @Query("SELECT * FROM monthly_metric_rollups")
    suspend fun listMonthlyMetricRollups(): List<MonthlyMetricRollupEntity>

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    suspend fun getSyncState(): SyncStateEntity?

    @Upsert
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM user_merchant_rules")
    suspend fun clearAllMerchantRulesLocal()

    @Query("DELETE FROM monthly_metric_rollups")
    suspend fun clearAllMonthlyMetricRollupsLocal()

    @Query("DELETE FROM sync_state")
    suspend fun clearSyncStateLocal()
}

@Dao
interface RawNotificationOutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: RawNotificationOutboxEntity): Long

    @Query(
        "SELECT * FROM raw_notification_outbox WHERE status IN ('pending', 'failed') AND attempt_count < :maxAttempts ORDER BY posted_at_utc ASC LIMIT :limit",
    )
    suspend fun getPendingBatch(limit: Int = 50, maxAttempts: Int = 8): List<RawNotificationOutboxEntity>

    @Query("SELECT * FROM raw_notification_outbox ORDER BY posted_at_utc DESC LIMIT :limit")
    suspend fun listRecent(limit: Int = 100): List<RawNotificationOutboxEntity>

    @Query("SELECT * FROM raw_notification_outbox ORDER BY posted_at_utc DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<RawNotificationOutboxEntity>>

    @Query("UPDATE raw_notification_outbox SET status = 'sent', last_error = NULL WHERE payload_sha256 = :sha256")
    suspend fun markSent(sha256: String)

    @Query(
        "UPDATE raw_notification_outbox SET status = 'failed', attempt_count = attempt_count + 1, last_error = :error WHERE payload_sha256 = :sha256",
    )
    suspend fun markFailed(sha256: String, error: String)

    @Query("DELETE FROM raw_notification_outbox WHERE status = 'sent' AND created_at_utc < :beforeUtc")
    suspend fun pruneSentBefore(beforeUtc: Long): Int

    @Query("DELETE FROM raw_notification_outbox WHERE status = 'sent'")
    suspend fun clearSentLocal(): Int

    @Query("DELETE FROM raw_notification_outbox")
    suspend fun clearAllLocal()
}

/** Pinned user_settings DAO (strictly excluded from EvictionDao 95-day cleanup). */
@Dao
interface UserSettingsDao {
    @Upsert
    suspend fun upsert(settings: UserSettingsEntity)

    @Query("SELECT * FROM user_settings WHERE id = :id LIMIT 1")
    suspend fun getById(id: String = "default"): UserSettingsEntity?

    @Query("SELECT * FROM user_settings WHERE id = :id LIMIT 1")
    fun observeById(id: String = "default"): Flow<UserSettingsEntity?>

    @Query("UPDATE user_settings SET sync_state = 'synced', server_seq = :serverSeq WHERE id = :id")
    suspend fun markSynced(id: String, serverSeq: Long)

    @Query("SELECT COUNT(*) FROM user_settings")
    suspend fun countAll(): Int

    @Query("DELETE FROM user_settings")
    suspend fun clearAllLocal()
}

@Dao
interface SyncOutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(mutation: SyncOutboxEntity)

    @Query("SELECT * FROM sync_outbox WHERE status = 'pending' ORDER BY created_at_utc ASC LIMIT :limit")
    suspend fun getPendingBatch(limit: Int): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'pending'")
    suspend fun countPending(): Int

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'pending'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun countAll(): Int

    @Query("DELETE FROM sync_outbox")
    suspend fun clearAllLocal()

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE entity_id = :entityId AND status != 'acked'")
    suspend fun countUnackedForEntity(entityId: ByteArray): Int

    @Query("UPDATE sync_outbox SET status = 'acked', last_error = NULL WHERE mutation_id = :mutationId")
    suspend fun markAcked(mutationId: ByteArray)

    @Query(
        """
        UPDATE sync_outbox
        SET attempt_count = attempt_count + 1,
            last_error = :error,
            status = CASE WHEN attempt_count + 1 >= :maxAttempts THEN 'dead_letter' ELSE 'pending' END
        WHERE mutation_id = :mutationId
        """,
    )
    suspend fun markFailed(mutationId: ByteArray, error: String, maxAttempts: Int = 5)

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'dead_letter'")
    suspend fun countDeadLetter(): Int

    @Query("UPDATE sync_outbox SET status = 'pending', attempt_count = 0, last_error = NULL WHERE status = 'dead_letter'")
    suspend fun resetDeadLetterLocal(): Int

    @Query("DELETE FROM sync_outbox WHERE status = 'acked'")
    suspend fun clearAckedLocal(): Int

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

    // --- Safe Manual Local Cache Clear (strictly synced rows with zero unacked outbox entries) ---

    @Query(
        """
        DELETE FROM focus_pauses
        WHERE sync_state = 'synced'
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = focus_pauses.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun clearSyncedFocusPauses(): Int

    @Query(
        """
        DELETE FROM focus_segments
        WHERE sync_state = 'synced'
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = focus_segments.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun clearSyncedFocusSegments(): Int

    @Query(
        """
        DELETE FROM transaction_splits
        WHERE sync_state = 'synced'
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = transaction_splits.transaction_id AND o.status != 'acked'
          )
        """,
    )
    suspend fun clearSyncedTransactionSplits(): Int

    @Query(
        """
        DELETE FROM transactions
        WHERE sync_state = 'synced'
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = transactions.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun clearSyncedTransactions(): Int

    @Query(
        """
        DELETE FROM tasks
        WHERE status != 'open'
          AND sync_state = 'synced'
          AND NOT EXISTS (
            SELECT 1 FROM sync_outbox o
            WHERE o.entity_id = tasks.id AND o.status != 'acked'
          )
        """,
    )
    suspend fun clearSyncedArchivedTasks(): Int
}
