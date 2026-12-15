package com.hyder.tudu.data.local

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor

@Database(
    entities = [
        TaskEntity::class,
        FocusSegmentEntity::class,
        FocusPauseEntity::class,
        EnvelopeEntity::class,
        BudgetAllocationEntity::class,
        TransactionEntity::class,
        TransactionSplitEntity::class,
        UserMerchantRuleEntity::class,
        BalanceCheckpointEntity::class,
        MonthlyMetricRollupEntity::class,
        SyncOutboxEntity::class,
        SyncStateEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ConstructedBy(TuduDatabaseConstructor::class)
abstract class TuduDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun focusDao(): FocusDao
    abstract fun spendDao(): SpendDao
    abstract fun pinnedSyncDao(): PinnedSyncDao
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun evictionDao(): EvictionDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object TuduDatabaseConstructor : RoomDatabaseConstructor<TuduDatabase> {
    override fun initialize(): TuduDatabase
}
