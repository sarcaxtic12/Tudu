package com.hyder.tudu.data.local

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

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
        RawNotificationOutboxEntity::class,
    ],
    version = 2,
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
    abstract fun rawNotificationOutboxDao(): RawNotificationOutboxDao
}

val TUDU_MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `raw_notification_outbox` (`payload_sha256` TEXT NOT NULL, `package_name` TEXT NOT NULL, `channel_id` TEXT, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `posted_at_utc` INTEGER NOT NULL, `tz_iana` TEXT NOT NULL, `status` TEXT NOT NULL, `attempt_count` INTEGER NOT NULL, `last_error` TEXT, `created_at_utc` INTEGER NOT NULL, PRIMARY KEY(`payload_sha256`))
            """.trimIndent(),
        )
    }
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object TuduDatabaseConstructor : RoomDatabaseConstructor<TuduDatabase> {
    override fun initialize(): TuduDatabase
}
