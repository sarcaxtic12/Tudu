package com.hyder.tudu.data.local

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.hyder.tudu.shared.UuidV7
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RoomSyncAndEvictionTest {

    private fun openTempDatabase(): Pair<TuduDatabase, File> {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-room3-test-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_test.db")
        val db = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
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
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
