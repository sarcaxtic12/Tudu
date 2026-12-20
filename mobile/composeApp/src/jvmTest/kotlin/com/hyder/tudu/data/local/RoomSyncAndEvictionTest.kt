package com.hyder.tudu.data.local

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.hyder.tudu.app.InMemoryPreferencesStore
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.MenuStyleWire
import com.hyder.tudu.shared.OverspendHandling
import com.hyder.tudu.shared.UserSettingsDocument
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.AppliedMutationResultDto
import com.hyder.tudu.shared.sync.ChangelogRowDto
import com.hyder.tudu.shared.sync.SyncBootstrapResponseDto
import com.hyder.tudu.shared.sync.UserSettingsSyncDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoomSyncAndEvictionTest {

    private fun openTempDatabase(): Pair<TuduDatabase, File> {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-room3-test-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_test.db")
        val db = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .addMigrations(TUDU_MIGRATION_1_2, TUDU_MIGRATION_2_3)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        return db to dir
    }

    @Test
    fun initializesIncrementalAutoVacuumAndCommitsTaskWithOutboxAtomically() = runTest {
        val (db, dir) = openTempDatabase()
        try {
            // PRAGMA auto_vacuum = 2 means INCREMENTAL
            assertEquals(2, db.readAutoVacuumMode())

            val store = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val taskId = UuidV7.generateBytes(1765740000000L)
            store.commitTaskWithOutbox(
                task = TaskEntity(
                    id = taskId,
                    title = "Verify Room 3 atomic outbox",
                    priority = 1,
                    status = "open",
                    createdAtUtc = 1765740000000L,
                    createdTzIana = "America/Toronto",
                    createdLogicalDate = "2026-12-14",
                ),
                nowUtc = 1765740000000L,
            )

            val saved = db.taskDao().getById(taskId)
            assertNotNull(saved)
            assertEquals("pending", saved.syncState)
            assertEquals(1, db.syncOutboxDao().countPending())
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun enforcesAllFiveEvictionSafetyChecksLeafToParentAndNeverWritesToOutbox() = runTest {
        val (db, dir) = openTempDatabase()
        try {
            val store = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            db.pinnedSyncDao().upsertSyncState(
                SyncStateEntity(
                    id = 1,
                    clientId = "jvm-test",
                    lastConfirmedPullSeq = 100L,
                    lastBootstrapAtUtc = 1765740000000L,
                ),
            )

            // Pinned rows (MUST NEVER be evicted)
            val envId = UuidV7.generateBytes(1700000000000L)
            db.spendDao().upsertEnvelope(
                EnvelopeEntity(id = envId, name = "Operating", serverSeq = 10L, syncState = "synced"),
            )
            db.userSettingsDao().upsert(
                UserSettingsEntity(
                    id = UserSettingsDocument.DEFAULT_ID,
                    profileJson = """{"display_name":"Pinned User"}""",
                    preferencesJson = "{}",
                    spendSettingsJson = """{"primary_currency":"CAD"}""",
                    appSettingsJson = "{}",
                    baseTagsJson = """["Work"]""",
                    customTagsJson = "[]",
                    version = 2,
                    serverSeq = 10L,
                    updatedAtUtc = 1700000000000L, // > 95 days old!
                    syncState = "synced",
                ),
            )
            db.pinnedSyncDao().upsertBalanceCheckpoints(
                listOf(
                    BalanceCheckpointEntity(
                        clientId = "jvm-test",
                        envelopeId = envId,
                        asOfDate = "2026-09-01",
                        openingBalanceMinor = 5000L,
                        asOfServerSeq = 10L,
                    ),
                ),
            )

            // 1. Eligible old synced rows (< 2026-09-10 when today = 2026-12-14, 95d cutoff) -> MUST EVICT
            val oldTaskId = UuidV7.generateBytes(1700000001000L)
            val oldSegId = UuidV7.generateBytes(1700000002000L)
            val oldPauseId = UuidV7.generateBytes(1700000003000L)
            val oldTxId = UuidV7.generateBytes(1700000004000L)
            val oldSplitId = UuidV7.generateBytes(1700000005000L)

            db.taskDao().upsert(
                TaskEntity(
                    id = oldTaskId,
                    title = "Old Archived Task",
                    status = "archived",
                    createdAtUtc = 1700000001000L,
                    createdTzIana = "America/Toronto",
                    createdLogicalDate = "2026-08-01",
                    completedLogicalDate = "2026-08-02",
                    serverSeq = 20L,
                    syncState = "synced",
                ),
            )
            db.focusDao().upsertSegment(
                FocusSegmentEntity(
                    id = oldSegId,
                    taskId = oldTaskId,
                    plannedSec = 1800,
                    startedAtUtc = 1700000002000L,
                    tzIana = "America/Toronto",
                    logicalDate = "2026-08-01",
                    serverSeq = 21L,
                    syncState = "synced",
                ),
            )
            db.focusDao().upsertPause(
                FocusPauseEntity(
                    id = oldPauseId,
                    segmentId = oldSegId,
                    pausedAtUtc = 1700000003000L,
                    logicalDate = "2026-08-01",
                    serverSeq = 22L,
                    syncState = "synced",
                ),
            )
            db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = oldTxId,
                    envelopeId = envId,
                    amountMinor = 1500L,
                    homeAmountMinor = 1500L,
                    occurredAtUtc = 1700000004000L,
                    tzIana = "America/Toronto",
                    logicalDate = "2026-08-01",
                    serverSeq = 23L,
                    syncState = "synced",
                ),
            )
            db.spendDao().upsertSplits(
                listOf(
                    TransactionSplitEntity(
                        id = oldSplitId,
                        transactionId = oldTxId,
                        categoryId = "DINING",
                        amountMinor = 1500L,
                        logicalDate = "2026-08-01",
                        serverSeq = 24L,
                        syncState = "synced",
                    ),
                ),
            )

            // 2. Protected rows that MUST NOT be evicted:
            // (a) Recent (< 95d)
            val recentTxId = UuidV7.generateBytes(1765740001000L)
            db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = recentTxId,
                    amountMinor = 500L,
                    homeAmountMinor = 500L,
                    occurredAtUtc = 1765740001000L,
                    tzIana = "America/Toronto",
                    logicalDate = "2026-12-01",
                    serverSeq = 30L,
                    syncState = "synced",
                ),
            )
            // (b) Old but sync_state = 'pending'
            val pendingOldTxId = UuidV7.generateBytes(1700000010000L)
            db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = pendingOldTxId,
                    amountMinor = 600L,
                    homeAmountMinor = 600L,
                    occurredAtUtc = 1700000010000L,
                    tzIana = "America/Toronto",
                    logicalDate = "2026-08-01",
                    serverSeq = 31L,
                    syncState = "pending",
                ),
            )
            // (c) Old & synced, but has unacked sync_outbox row
            val outboxProtectedTxId = UuidV7.generateBytes(1700000011000L)
            db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = outboxProtectedTxId,
                    amountMinor = 700L,
                    homeAmountMinor = 700L,
                    occurredAtUtc = 1700000011000L,
                    tzIana = "America/Toronto",
                    logicalDate = "2026-08-01",
                    serverSeq = 32L,
                    syncState = "synced",
                ),
            )
            db.syncOutboxDao().enqueue(
                SyncOutboxEntity(
                    mutationId = UuidV7.generateBytes(1765740002000L),
                    entityType = "transaction",
                    entityId = outboxProtectedTxId,
                    op = "upsert",
                    occurredAtUtc = 1765740002000L,
                    logicalDate = "2026-08-01",
                    payloadJson = "{}",
                    status = "pending",
                    createdAtUtc = 1765740002000L,
                ),
            )
            // (d) Old & synced, but server_seq > lastConfirmedPullSeq (100)
            val futureSeqTxId = UuidV7.generateBytes(1700000012000L)
            db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = futureSeqTxId,
                    amountMinor = 800L,
                    homeAmountMinor = 800L,
                    occurredAtUtc = 1700000012000L,
                    tzIana = "America/Toronto",
                    logicalDate = "2026-08-01",
                    serverSeq = 105L,
                    syncState = "synced",
                ),
            )
            // (e) Old & synced, but task is still open
            val openOldTaskId = UuidV7.generateBytes(1700000013000L)
            db.taskDao().upsert(
                TaskEntity(
                    id = openOldTaskId,
                    title = "Still open task",
                    status = "open",
                    createdAtUtc = 1700000013000L,
                    createdTzIana = "America/Toronto",
                    createdLogicalDate = "2026-08-01",
                    serverSeq = 33L,
                    syncState = "synced",
                ),
            )

            val outboxBefore = db.syncOutboxDao().countAll()
            val summary = store.runNightlyEviction(todayLogicalDate = "2026-12-14", retentionDays = 95)

            assertEquals(1, summary.pausesDeleted)
            assertEquals(1, summary.segmentsDeleted)
            assertEquals(1, summary.splitsDeleted)
            assertEquals(1, summary.transactionsDeleted)
            assertEquals(1, summary.tasksDeleted)

            // Eviction MUST NEVER write any row to sync_outbox
            assertEquals(outboxBefore, db.syncOutboxDao().countAll())

            // Verify protected rows & pinned tables remain intact
            assertNull(db.taskDao().getById(oldTaskId))
            assertNotNull(db.taskDao().getById(openOldTaskId))
            assertEquals(0, db.focusDao().countPauses())
            assertEquals(0, db.focusDao().countSegments())
            assertEquals(0, db.spendDao().countSplits())
            assertEquals(4, db.spendDao().countTransactions()) // recent + pending + outboxProtected + futureSeq
            assertEquals(1, db.spendDao().countEnvelopes())
            assertEquals(1, db.pinnedSyncDao().listBalanceCheckpoints().size)
            assertEquals(1, db.userSettingsDao().countAll())
            assertNotNull(db.userSettingsDao().getById(UserSettingsDocument.DEFAULT_ID))
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun roomMigration2To3AddsTaskReminderColumnsNormalizesPriority4AndCreatesUserSettings() = runTest {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-mig23-test-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_v2_to_v3.db")
        val legacyLowTaskId = UuidV7.generateBytes(1765740000000L)
        val highTaskId = UuidV7.generateBytes(1765740001000L)
        fun ByteArray.toHex(): String = joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }

        // 1. Seed a real SQLite database at exact Room schema v2 (from schemas/2.json)
        val rawConn = BundledSQLiteDriver().open(dbFile.absolutePath)
        try {
            val v2Statements = listOf(
                "CREATE TABLE IF NOT EXISTS `tasks` (`id` BLOB NOT NULL, `recurrence_rule_id` TEXT, `title` TEXT NOT NULL, `priority` INTEGER NOT NULL, `status` TEXT NOT NULL, `estimated_sec` INTEGER, `initial_due_local_date` TEXT, `due_local_date` TEXT, `reschedule_count` INTEGER NOT NULL, `reminder_at_utc` INTEGER, `notes` TEXT, `subtasks_json` TEXT, `tags_json` TEXT, `created_at_utc` INTEGER NOT NULL, `created_tz_iana` TEXT NOT NULL, `created_logical_date` TEXT NOT NULL, `first_started_at_utc` INTEGER, `completed_at_utc` INTEGER, `completed_logical_date` TEXT, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, `deleted_at_utc` INTEGER, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_tasks_created_logical_date_id` ON `tasks` (`created_logical_date`, `id`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_status_priority` ON `tasks` (`status`, `priority`)",
                "CREATE TABLE IF NOT EXISTS `focus_segments` (`id` BLOB NOT NULL, `task_id` BLOB, `segment_kind` TEXT NOT NULL, `planned_sec` INTEGER NOT NULL, `actual_active_sec` INTEGER NOT NULL, `overtime_sec` INTEGER NOT NULL, `paused_total_sec` INTEGER NOT NULL, `pause_count` INTEGER NOT NULL, `termination_reason` TEXT, `started_at_utc` INTEGER NOT NULL, `ended_at_utc` INTEGER, `tz_iana` TEXT NOT NULL, `logical_date` TEXT NOT NULL, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, `deleted_at_utc` INTEGER, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_focus_segments_logical_date_id` ON `focus_segments` (`logical_date`, `id`)",
                "CREATE INDEX IF NOT EXISTS `index_focus_segments_task_id` ON `focus_segments` (`task_id`)",
                "CREATE TABLE IF NOT EXISTS `focus_pauses` (`id` BLOB NOT NULL, `segment_id` BLOB NOT NULL, `paused_at_utc` INTEGER NOT NULL, `resumed_at_utc` INTEGER, `reason_tag` TEXT, `logical_date` TEXT NOT NULL, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, `deleted_at_utc` INTEGER, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_focus_pauses_segment_id` ON `focus_pauses` (`segment_id`)",
                "CREATE INDEX IF NOT EXISTS `index_focus_pauses_logical_date` ON `focus_pauses` (`logical_date`)",
                "CREATE TABLE IF NOT EXISTS `envelopes` (`id` BLOB NOT NULL, `name` TEXT NOT NULL, `envelope_kind` TEXT NOT NULL, `rollover_policy` TEXT NOT NULL, `default_discretionary` INTEGER NOT NULL, `archived_at_utc` INTEGER, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, `deleted_at_utc` INTEGER, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `budget_allocations` (`id` BLOB NOT NULL, `envelope_id` BLOB NOT NULL, `month_key` TEXT NOT NULL, `start_date` TEXT NOT NULL, `end_date` TEXT NOT NULL, `currency_code` TEXT NOT NULL, `initial_assigned_minor` INTEGER NOT NULL, `current_assigned_minor` INTEGER NOT NULL, `active_days_mask` INTEGER NOT NULL, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, `deleted_at_utc` INTEGER, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_budget_allocations_month_key_envelope_id` ON `budget_allocations` (`month_key`, `envelope_id`)",
                "CREATE TABLE IF NOT EXISTS `transactions` (`id` BLOB NOT NULL, `envelope_id` BLOB, `merchant_id` TEXT, `entry_type` TEXT NOT NULL, `tx_kind` TEXT NOT NULL, `amount_minor` INTEGER NOT NULL, `currency_code` TEXT NOT NULL, `home_amount_minor` INTEGER NOT NULL, `is_discretionary` INTEGER NOT NULL, `is_excluded_large` INTEGER NOT NULL, `status` TEXT NOT NULL, `fx_status` TEXT NOT NULL, `occurred_at_utc` INTEGER NOT NULL, `tz_iana` TEXT NOT NULL, `logical_date` TEXT NOT NULL, `notes` TEXT, `metadata_json` TEXT, `version` INTEGER NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, `deleted_at_utc` INTEGER, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_transactions_logical_date_id` ON `transactions` (`logical_date`, `id`)",
                "CREATE INDEX IF NOT EXISTS `index_transactions_status_occurred_at_utc` ON `transactions` (`status`, `occurred_at_utc`)",
                "CREATE INDEX IF NOT EXISTS `index_transactions_envelope_id` ON `transactions` (`envelope_id`)",
                "CREATE TABLE IF NOT EXISTS `transaction_splits` (`id` BLOB NOT NULL, `transaction_id` BLOB NOT NULL, `category_id` TEXT NOT NULL, `amount_minor` INTEGER NOT NULL, `logical_date` TEXT NOT NULL, `server_seq` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_transaction_splits_transaction_id` ON `transaction_splits` (`transaction_id`)",
                "CREATE INDEX IF NOT EXISTS `index_transaction_splits_logical_date` ON `transaction_splits` (`logical_date`)",
                "CREATE TABLE IF NOT EXISTS `user_merchant_rules` (`id` BLOB NOT NULL, `normalized_merchant` TEXT NOT NULL, `instrument_id` TEXT, `amount_bucket` TEXT, `core_category` TEXT NOT NULL, `subcategory` TEXT, `updated_at_utc` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_user_merchant_rules_normalized_merchant` ON `user_merchant_rules` (`normalized_merchant`)",
                "CREATE TABLE IF NOT EXISTS `balance_checkpoints` (`client_id` TEXT NOT NULL, `envelope_id` BLOB NOT NULL, `as_of_date` TEXT NOT NULL, `opening_balance_minor` INTEGER NOT NULL, `as_of_server_seq` INTEGER NOT NULL, PRIMARY KEY(`client_id`, `envelope_id`))",
                "CREATE TABLE IF NOT EXISTS `monthly_metric_rollups` (`month_key` TEXT NOT NULL, `metric_key` TEXT NOT NULL, `value_minor` INTEGER NOT NULL, `value_json` TEXT, `updated_at_utc` INTEGER NOT NULL, PRIMARY KEY(`month_key`, `metric_key`))",
                "CREATE TABLE IF NOT EXISTS `sync_outbox` (`mutation_id` BLOB NOT NULL, `entity_type` TEXT NOT NULL, `entity_id` BLOB NOT NULL, `op` TEXT NOT NULL, `occurred_at_utc` INTEGER NOT NULL, `logical_date` TEXT, `payload_json` TEXT NOT NULL, `status` TEXT NOT NULL, `attempt_count` INTEGER NOT NULL, `last_error` TEXT, `created_at_utc` INTEGER NOT NULL, PRIMARY KEY(`mutation_id`))",
                "CREATE INDEX IF NOT EXISTS `index_sync_outbox_status_created_at_utc` ON `sync_outbox` (`status`, `created_at_utc`)",
                "CREATE INDEX IF NOT EXISTS `index_sync_outbox_entity_id_status` ON `sync_outbox` (`entity_id`, `status`)",
                "CREATE TABLE IF NOT EXISTS `sync_state` (`id` INTEGER NOT NULL, `client_id` TEXT NOT NULL, `last_confirmed_pull_seq` INTEGER NOT NULL, `last_bootstrap_at_utc` INTEGER, `retention_floor_date` TEXT, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `raw_notification_outbox` (`payload_sha256` TEXT NOT NULL, `package_name` TEXT NOT NULL, `channel_id` TEXT, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `posted_at_utc` INTEGER NOT NULL, `tz_iana` TEXT NOT NULL, `status` TEXT NOT NULL, `attempt_count` INTEGER NOT NULL, `last_error` TEXT, `created_at_utc` INTEGER NOT NULL, PRIMARY KEY(`payload_sha256`))",
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '4bdc48eb8ed25489acdd5ed22100bf33')",
                "INSERT INTO `tasks` (`id`, `title`, `priority`, `status`, `reschedule_count`, `created_at_utc`, `created_tz_iana`, `created_logical_date`, `version`, `server_seq`, `sync_state`) VALUES (X'${legacyLowTaskId.toHex()}', 'Legacy Low Task', 4, 'open', 0, 1765740000000, 'America/Toronto', '2026-12-14', 1, 5, 'synced')",
                "INSERT INTO `tasks` (`id`, `title`, `priority`, `status`, `reschedule_count`, `created_at_utc`, `created_tz_iana`, `created_logical_date`, `version`, `server_seq`, `sync_state`) VALUES (X'${highTaskId.toHex()}', 'Pinned High Task', 1, 'open', 0, 1765740001000, 'America/Toronto', '2026-12-14', 1, 6, 'synced')",
                "PRAGMA user_version = 2",
            )
            for (sql in v2Statements) {
                rawConn.execSQL(sql)
            }
        } finally {
            rawConn.close()
        }

        // 2. Open with Room 3 using MIGRATION_2_3
        val migratedDb = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .addMigrations(TUDU_MIGRATION_1_2, MIGRATION_2_3)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        try {
            val migratedLow = migratedDb.taskDao().getById(legacyLowTaskId)
            assertNotNull(migratedLow)
            assertEquals(3, migratedLow.priority) // priority 4 normalized -> 3 (NONE)
            assertEquals("off", migratedLow.reminderPreset)
            assertNull(migratedLow.dueTimeLocal)
            assertNull(migratedLow.reminderCustomValue)
            assertNull(migratedLow.reminderCustomUnit)

            val migratedHigh = migratedDb.taskDao().getById(highTaskId)
            assertNotNull(migratedHigh)
            assertEquals(1, migratedHigh.priority)

            // user_settings table is ready immediately after migration
            assertEquals(0, migratedDb.userSettingsDao().countAll())
        } finally {
            migratedDb.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun userSettingsRepositorySyncsRoundTripBridgesPreferencesAndSurvivesEviction() = runTest {
        val (db, dir) = openTempDatabase()
        try {
            val store = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            val repo = UserSettingsRepository(db = db, localStore = store, preferencesStore = prefs)

            // 1. Local update writes user_settings + sync_outbox atomically & bridges to AppPreferencesStore
            val saved = repo.updateSettings(nowUtc = 1765740000000L) { doc ->
                doc.copy(
                    profile = doc.profile.copy(displayName = "Hyder", subtitle = "Ottawa"),
                    preferences = doc.preferences.copy(logicalDayCutoffHour = 3, defaultBreakMinutes = 15),
                    spendSettings = doc.spendSettings.copy(
                        primaryCurrency = CurrencyCode.EUR.code,
                        dailyAllowanceMinor = 4_500L,
                        monthlyCapMinor = 95_000L,
                        rolloverCeilingMinor = 10_000L,
                        overspendHandling = OverspendHandling.RESET_AT_CUTOFF.wireValue,
                        roundUpSpareChange = true,
                        allowanceThresholdPct = 85,
                        weeklySpendDigest = true,
                    ),
                    appSettings = doc.appSettings.copy(
                        themePolarityWire = "LIGHT",
                        menuStyle = MenuStyleWire.DRAWER.wireValue,
                    ),
                    customTags = listOf("Thesis", "Gym"),
                )
            }

            assertEquals("Hyder", saved.profile.displayName)
            assertEquals("EUR", saved.spendSettings.primaryCurrency)
            assertEquals(OverspendHandling.RESET_AT_CUTOFF, saved.spendSettings.overspendPolicy)
            assertEquals(MenuStyleWire.DRAWER, saved.appSettings.resolvedMenuStyle)

            // Preferences bridge updated synchronously
            val bridgedPrefs = prefs.load()
            assertEquals("LIGHT", bridgedPrefs.themePolarityWire)
            assertEquals(3, bridgedPrefs.logicalDayCutoffHour)
            assertEquals(15, bridgedPrefs.defaultBreakMinutes)

            // Outbox contains user_settings mutation with entity_id = "default" and all 14 spend_settings_json keys
            val batch = store.getPendingOutboxBatch()
            assertEquals(1, batch.size)
            val mutation = batch.single()
            assertEquals(RoomSyncLocalStore.ENTITY_TYPE_USER_SETTINGS, mutation.entityType)
            assertEquals(UserSettingsDocument.DEFAULT_ID, mutation.entityId)
            val spendJson = Json.parseToJsonElement(
                mutation.payload["spend_settings_json"]!!.jsonPrimitive.content,
            ).jsonObject
            assertEquals("EUR", spendJson["primary_currency"]?.jsonPrimitive?.content)
            assertEquals("4500", spendJson["daily_allowance_minor"]?.jsonPrimitive?.content)
            assertEquals("95000", spendJson["monthly_cap_minor"]?.jsonPrimitive?.content)
            assertEquals("10000", spendJson["rollover_ceiling_minor"]?.jsonPrimitive?.content)
            assertEquals("reset_at_cutoff", spendJson["overspend_handling"]?.jsonPrimitive?.content)
            assertEquals("true", spendJson["round_up_spare_change"]?.jsonPrimitive?.content)
            assertEquals("85", spendJson["allowance_threshold_pct"]?.jsonPrimitive?.content)
            assertEquals("true", spendJson["weekly_spend_digest"]?.jsonPrimitive?.content)

            // 2. Ack outbox -> marks user_settings synced
            store.markOutboxAcked(
                listOf(
                    AppliedMutationResultDto(
                        mutationId = mutation.mutationId,
                        status = "applied",
                        serverSeq = 42L,
                        entityType = RoomSyncLocalStore.ENTITY_TYPE_USER_SETTINGS,
                        entityId = UserSettingsDocument.DEFAULT_ID,
                    ),
                ),
            )
            val syncedRow = db.userSettingsDao().getById(UserSettingsDocument.DEFAULT_ID)
            assertNotNull(syncedRow)
            assertEquals("synced", syncedRow.syncState)
            assertEquals(42L, syncedRow.serverSeq)

            // 3. Pulled delta updates user_settings cleanly
            store.applyPulledChanges(
                changes = listOf(
                    ChangelogRowDto(
                        serverSeq = 45L,
                        entityType = RoomSyncLocalStore.ENTITY_TYPE_USER_SETTINGS,
                        entityId = UserSettingsDocument.DEFAULT_ID,
                        op = "upsert",
                        isPinnedEntity = 1,
                        version = 2,
                        payload = JsonObject(
                            mapOf(
                                "id" to JsonPrimitive("default"),
                                "profile_json" to JsonPrimitive("""{"display_name":"Pulled Name"}"""),
                                "preferences_json" to JsonPrimitive("""{"logical_day_cutoff_hour":4}"""),
                                "spend_settings_json" to JsonPrimitive("""{"primary_currency":"GBP"}"""),
                                "app_settings_json" to JsonPrimitive("""{"theme_polarity":"DARK"}"""),
                                "base_tags_json" to JsonPrimitive("""["Work"]"""),
                                "custom_tags_json" to JsonPrimitive("""["PulledTag"]"""),
                                "version" to JsonPrimitive(2),
                                "server_seq" to JsonPrimitive(45L),
                                "updated_at_utc" to JsonPrimitive(1700000000000L),
                            ),
                        ),
                    ),
                ),
                newCursor = 45L,
            )
            val afterPull = repo.observeSettings().first()
            assertEquals("Pulled Name", afterPull.profile.displayName)
            assertEquals(CurrencyCode.GBP, afterPull.spendSettings.currencyCode)
            assertTrue("PulledTag" in afterPull.allTags)

            // 4. Bootstrap snapshot updates user_settings
            store.applyBootstrapSnapshot(
                snapshot = SyncBootstrapResponseDto(
                    serverHeadSeq = 60L,
                    floorDate = "2026-09-15",
                    userSettings = UserSettingsSyncDto(
                        id = "default",
                        profileJson = """{"display_name":"Bootstrapped"}""",
                        preferencesJson = "{}",
                        spendSettingsJson = """{"primary_currency":"USD"}""",
                        appSettingsJson = "{}",
                        baseTagsJson = """["Work","School"]""",
                        customTagsJson = """["Travel"]""",
                        version = 3,
                        serverSeq = 60L,
                        updatedAtUtc = 1700000000000L, // > 95 days old
                    ),
                ),
                nowUtc = 1765740005000L,
            )
            val afterBootstrap = repo.getSettings()
            assertEquals("Bootstrapped", afterBootstrap.profile.displayName)
            assertEquals(CurrencyCode.USD, afterBootstrap.spendSettings.currencyCode)

            // 5. Nightly 95-day eviction MUST NEVER touch user_settings
            store.runNightlyEviction(todayLogicalDate = "2026-12-14", retentionDays = 95)
            val afterEviction = db.userSettingsDao().getById(UserSettingsDocument.DEFAULT_ID)
            assertNotNull(afterEviction)
            assertEquals(3, afterEviction.version)
            assertEquals(1, db.userSettingsDao().countAll())
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
