package com.hyder.tudu.data

import com.hyder.tudu.data.local.FocusPauseEntity
import com.hyder.tudu.data.local.FocusSegmentEntity
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.shared.FocusPauseEntry
import com.hyder.tudu.shared.ScheduledBlock
import com.hyder.tudu.shared.SegmentKind
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.TerminationReason
import com.hyder.tudu.shared.UuidV7
import kotlinx.coroutines.flow.Flow

data class DailySessionSummary(
    val logicalDate: String,
    val totalActiveFocusSec: Long,
    val totalOvertimeSec: Long,
    val totalPlannedFocusSec: Long,
    val breaksCompleted: Int,
    val breaksSkipped: Int,
    val workBlocksCompleted: Int,
    val totalPausedSec: Long,
) {
    val estimatedVsActualDeltaSec: Long
        get() = totalActiveFocusSec - totalPlannedFocusSec

    val hasData: Boolean
        get() = workBlocksCompleted > 0 || breaksCompleted > 0 || totalActiveFocusSec > 0L
}

class FocusRepository(
    private val db: TuduDatabase,
    private val localStore: RoomSyncLocalStore,
    private val syncTrigger: SyncTrigger? = null,
) {
    fun observeSegmentsForLogicalDate(logicalDate: String): Flow<List<FocusSegmentEntity>> =
        db.focusDao().observeSegmentsForLogicalDate(logicalDate)

    /**
     * Atomically persists a finished/skipped/abandoned Focus block and all associated
     * [FocusPauseEntry] intervals to Room 3 + sync_outbox using RFC 9562 UUIDv7 IDs.
     */
    suspend fun persistBlock(
        block: ScheduledBlock,
        pausesForBlock: List<FocusPauseEntry>,
        startedAtUtc: Long,
        endedAtUtc: Long,
        tzIana: String,
        cutoffHour: Int,
        overrideReason: TerminationReason? = null,
    ): FocusSegmentEntity {
        val logicalDate = Temporal.computeLogicalDate(startedAtUtc, tzIana, cutoffHour)
        val segIdBytes = UuidV7.generateBytes(startedAtUtc)
        val taskIdBytes = block.taskId?.takeIf { UuidV7.isValid(it) }?.let { UuidV7.parseToBytes(it) }
        val kindWire = if (block.kind == SegmentKind.WORK) "work" else "break"
        val termination = (overrideReason ?: block.terminationReason ?: TerminationReason.COMPLETED_ON_TIME).wireValue

        val segEntity = FocusSegmentEntity(
            id = segIdBytes,
            taskId = taskIdBytes,
            segmentKind = kindWire,
            plannedSec = block.plannedSec.toInt().coerceAtLeast(0),
            actualActiveSec = block.actualActiveSec.toInt().coerceAtLeast(0),
            overtimeSec = block.overtimeSec.toInt().coerceAtLeast(0),
            pausedTotalSec = block.pausedTotalSec.toInt().coerceAtLeast(0),
            pauseCount = block.pauseCount,
            terminationReason = termination,
            startedAtUtc = startedAtUtc,
            endedAtUtc = endedAtUtc,
            tzIana = tzIana,
            logicalDate = logicalDate,
            version = 1,
            serverSeq = 0L,
            syncState = "pending",
            deletedAtUtc = null,
        )

        val pauseEntities = pausesForBlock.mapIndexed { idx, p ->
            val pauseIdBytes = if (UuidV7.isValid(p.id)) {
                UuidV7.parseToBytes(p.id)
            } else {
                UuidV7.generateBytes(p.pausedAtUtc + idx)
            }
            FocusPauseEntity(
                id = pauseIdBytes,
                segmentId = segIdBytes,
                pausedAtUtc = p.pausedAtUtc,
                resumedAtUtc = p.resumedAtUtc ?: endedAtUtc,
                reasonTag = p.reasonTag,
                logicalDate = logicalDate,
                version = 1,
                serverSeq = 0L,
                syncState = "pending",
                deletedAtUtc = null,
            )
        }

        localStore.commitFocusSegmentAndPausesWithOutbox(
            segment = segEntity,
            pauses = pauseEntities,
            nowUtc = endedAtUtc,
        )
        syncTrigger?.requestImmediateSync()
        return segEntity
    }

    companion object {
        fun computeDailySummary(
            logicalDate: String,
            segments: List<FocusSegmentEntity>,
        ): DailySessionSummary {
            val work = segments.filter { it.segmentKind == "work" }
            val breaks = segments.filter { it.segmentKind == "break" }
            return DailySessionSummary(
                logicalDate = logicalDate,
                totalActiveFocusSec = work.sumOf { it.actualActiveSec.toLong() },
                totalOvertimeSec = work.sumOf { it.overtimeSec.toLong() },
                totalPlannedFocusSec = work.sumOf { it.plannedSec.toLong() },
                breaksCompleted = breaks.count { it.terminationReason != TerminationReason.SKIPPED.wireValue },
                breaksSkipped = breaks.count { it.terminationReason == TerminationReason.SKIPPED.wireValue },
                workBlocksCompleted = work.count {
                    it.terminationReason != TerminationReason.SKIPPED.wireValue &&
                        it.terminationReason != TerminationReason.ABANDONED.wireValue
                },
                totalPausedSec = segments.sumOf { it.pausedTotalSec.toLong() },
            )
        }
    }
}
