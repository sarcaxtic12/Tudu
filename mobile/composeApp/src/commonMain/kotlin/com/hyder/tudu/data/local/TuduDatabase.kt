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
        UserSettingsEntity::class,
    ],
    version = 3,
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
    abstract fun userSettingsDao(): UserSettingsDao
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

val TUDU_MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `tasks` ADD COLUMN `due_time_local` TEXT")
        connection.execSQL("ALTER TABLE `tasks` ADD COLUMN `reminder_preset` TEXT NOT NULL DEFAULT 'off'")
        connection.execSQL("ALTER TABLE `tasks` ADD COLUMN `reminder_custom_value` INTEGER")
        connection.execSQL("ALTER TABLE `tasks` ADD COLUMN `reminder_custom_unit` TEXT")
        connection.execSQL("UPDATE `tasks` SET `priority` = 3 WHERE `priority` = 4")
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `user_settings` (`id` TEXT NOT NULL, `profile_json` TEXT NOT NULL, `preferences_json` TEXT NOT NULL, `spend_settings_json` TEXT NOT NULL, `app_settings_json` TEXT NOT NULL, `base_tags_json` TEXT NOT NULL, `custom_tags_json` TEXT NOT NULL, `avatar_data_uri` TEXT, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `updated_at_utc` INTEGER NOT NULL, `deleted_at_utc` INTEGER, `sync_state` TEXT NOT NULL, PRIMARY KEY(`id`))
            """.trimIndent(),
        )
    }
}

val MIGRATION_2_3: Migration = TUDU_MIGRATION_2_3

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object TuduDatabaseConstructor : RoomDatabaseConstructor<TuduDatabase> {
    override fun initialize(): TuduDatabase
}
