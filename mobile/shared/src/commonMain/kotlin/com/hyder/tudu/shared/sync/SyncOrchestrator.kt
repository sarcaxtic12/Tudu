package com.hyder.tudu.shared.sync

import com.hyder.tudu.shared.Temporal
import kotlinx.serialization.json.JsonObject

data class PendingOutboxMutation(
    val mutationId: String,
    val entityType: String,
    val entityId: String,
    val op: String,
    val occurredAtUtc: Long,
    val logicalDate: String?,
    val payload: JsonObject,
)

data class SyncCursorState(
    val clientId: String,
    val lastConfirmedPullSeq: Long,
    val lastBootstrapAtUtc: Long?,
)

/**
 * Local persistence contract implemented by Room 3 in :composeApp (and in-memory fakes in :shared tests).
 */
interface SyncLocalStore {
    suspend fun getCursorState(): SyncCursorState
    suspend fun getPendingOutboxBatch(limit: Int = 200): List<PendingOutboxMutation>
    suspend fun markOutboxAcked(results: List<AppliedMutationResultDto>)
    suspend fun markOutboxFailed(mutationIds: List<String>, errorMessage: String)
    suspend fun applyPulledChanges(changes: List<ChangelogRowDto>, newCursor: Long)
    suspend fun applyBootstrapSnapshot(snapshot: SyncBootstrapResponseDto, nowUtc: Long)
}

data class SyncRunSummary(
    val pushedCount: Int,
    val pulledCount: Int,
    val didBootstrap: Boolean,
    val headSeq: Long,
)

/**
 * Offline-first transactional outbox sync orchestrator:
 * 1. Idempotently pushes pending local outbox batches (UUIDv7 mutation_id).
 * 2. Pulls gapless monotonic deltas with retention floor (local_today - 90d).
 * 3. Recovers transparently from 410 Gone via /api/v1/sync/bootstrap without losing unacked outbox rows.
 */
class SyncOrchestrator(
    private val api: TuduSyncApiClient,
    private val store: SyncLocalStore,
    private val retentionDays: Int = 90,
) {
    suspend fun syncNow(
        todayLogicalDate: String,
        nowUtc: Long,
        pushBatchSize: Int = 200,
        pullPageSize: Int = 200,
    ): SyncRunSummary {
        val floorDate = Temporal.addDays(todayLogicalDate, -retentionDays)
        var cursorState = store.getCursorState()

        // 1. Drain local sync_outbox in idempotent batches
        var totalPushed = 0
        while (true) {
            val batch = store.getPendingOutboxBatch(limit = pushBatchSize)
            if (batch.isEmpty()) break
            val request = SyncPushRequestDto(
                clientId = cursorState.clientId,
                floorDate = floorDate,
                mutations = batch.map { m ->
                    SyncMutationDto(
                        mutationId = m.mutationId,
                        entityType = m.entityType,
                        entityId = m.entityId,
                        op = m.op,
                        occurredAtUtc = m.occurredAtUtc,
                        logicalDate = m.logicalDate,
                        payload = m.payload,
                    )
                },
            )
            try {
                val pushRes = api.push(request)
                store.markOutboxAcked(pushRes.results)
                totalPushed += pushRes.results.size
            } catch (e: Exception) {
                store.markOutboxFailed(batch.map { it.mutationId }, e.message ?: "Push failed")
                throw e
            }
            if (batch.size < pushBatchSize) break
        }

        // 2. First launch (cursor == 0 & never bootstrapped) -> bootstrap directly
        if (cursorState.lastConfirmedPullSeq == 0L && cursorState.lastBootstrapAtUtc == null) {
            val snapshot = api.bootstrap(clientId = cursorState.clientId, floorDate = floorDate)
            store.applyBootstrapSnapshot(snapshot, nowUtc)
            return SyncRunSummary(
                pushedCount = totalPushed,
                pulledCount = snapshot.tasks.size + snapshot.focusSegments.size + snapshot.transactions.size +
                    if (snapshot.userSettings != null) 1 else 0,
                didBootstrap = true,
                headSeq = snapshot.serverHeadSeq,
            )
        }

        // 3. Gapless delta pull loop with automatic 410 Gone bootstrap recovery
        var totalPulled = 0
        var currentCursor = cursorState.lastConfirmedPullSeq
        var latestHeadSeq = currentCursor
        var didBootstrap = false

        try {
            while (true) {
                val page = api.pull(cursor = currentCursor, floorDate = floorDate, limit = pullPageSize)
                store.applyPulledChanges(page.changes, page.nextCursor)
                totalPulled += page.changes.size
                currentCursor = page.nextCursor
                latestHeadSeq = page.serverHeadSeq
                if (!page.hasMore) break
            }
        } catch (_: SyncCursorExpiredException) {
            val snapshot = api.bootstrap(clientId = cursorState.clientId, floorDate = floorDate)
            store.applyBootstrapSnapshot(snapshot, nowUtc)
            didBootstrap = true
            latestHeadSeq = snapshot.serverHeadSeq
            totalPulled = snapshot.tasks.size + snapshot.focusSegments.size + snapshot.transactions.size +
                if (snapshot.userSettings != null) 1 else 0
        }

        return SyncRunSummary(
            pushedCount = totalPushed,
            pulledCount = totalPulled,
            didBootstrap = didBootstrap,
            headSeq = latestHeadSeq,
        )
    }
}
