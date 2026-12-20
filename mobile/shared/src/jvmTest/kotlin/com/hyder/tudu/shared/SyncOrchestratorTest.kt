package com.hyder.tudu.shared

import com.hyder.tudu.shared.sync.AppliedMutationResultDto
import com.hyder.tudu.shared.sync.ArchiveDomain
import com.hyder.tudu.shared.sync.ArchivePager
import com.hyder.tudu.shared.sync.ChangelogRowDto
import com.hyder.tudu.shared.sync.PendingOutboxMutation
import com.hyder.tudu.shared.sync.ServerEndpointProvider
import com.hyder.tudu.shared.sync.SyncBootstrapResponseDto
import com.hyder.tudu.shared.sync.SyncCursorState
import com.hyder.tudu.shared.sync.SyncLocalStore
import com.hyder.tudu.shared.sync.SyncOrchestrator
import com.hyder.tudu.shared.sync.TaskSyncDto
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncOrchestratorTest {

    private class FakeTokenStore(private var token: String? = "test-bearer-token") : SecureTokenStore {
        override fun getApiToken(): String? = token
        override fun setApiToken(token: String) {
            this.token = token
        }
        override fun clearApiToken() {
            token = null
        }
    }

    private class InMemorySyncLocalStore(
        initialSeq: Long = 0L,
        initialBootstrapAt: Long? = null,
    ) : SyncLocalStore {
        var cursorState = SyncCursorState("pixel-9", initialSeq, initialBootstrapAt)
        val outbox = mutableListOf<PendingOutboxMutation>()
        val ackedIds = mutableSetOf<String>()
        val appliedChanges = mutableListOf<ChangelogRowDto>()
        var lastBootstrap: SyncBootstrapResponseDto? = null

        override suspend fun getCursorState(): SyncCursorState = cursorState
        override suspend fun getPendingOutboxBatch(limit: Int): List<PendingOutboxMutation> =
            outbox.filter { it.mutationId !in ackedIds }.take(limit)

        override suspend fun markOutboxAcked(results: List<AppliedMutationResultDto>) {
            results.forEach { ackedIds.add(it.mutationId) }
        }

        override suspend fun markOutboxFailed(mutationIds: List<String>, errorMessage: String) = Unit

        override suspend fun applyPulledChanges(changes: List<ChangelogRowDto>, newCursor: Long) {
            appliedChanges.addAll(changes)
            cursorState = cursorState.copy(lastConfirmedPullSeq = newCursor)
        }

        override suspend fun applyBootstrapSnapshot(snapshot: SyncBootstrapResponseDto, nowUtc: Long) {
            lastBootstrap = snapshot
            cursorState = cursorState.copy(
                lastConfirmedPullSeq = snapshot.serverHeadSeq,
                lastBootstrapAtUtc = nowUtc,
            )
        }
    }

    @Test
    fun pushesOutboxIdempotentlyPullsDeltasAndRecoversFrom410GoneViaBootstrap() = runTest {
        var sawAuthHeader = false
        val engine = MockEngine { req ->
            sawAuthHeader = req.headers[HttpHeaders.Authorization] == "Bearer test-bearer-token"
            val path = req.url.encodedPath
            val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                path.endsWith("/api/v1/sync/push") -> respond(
                    content = """{"results":[{"mutation_id":"m1","status":"applied","server_seq":11,"entity_type":"task","entity_id":"t1"}],"server_head_seq":11}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                path.endsWith("/api/v1/sync/pull") -> respond(
                    content = """{"error":"Sync cursor expired","min_available_seq":10}""",
                    status = HttpStatusCode.Gone,
                    headers = jsonHeaders,
                )
                path.endsWith("/api/v1/sync/bootstrap") -> respond(
                    content = """{
                        "server_head_seq": 15,
                        "floor_date": "2026-09-15",
                        "tasks": [{"id":"t1","title":"Ship Phase 2"}],
                        "balance_checkpoints": [{"client_id":"pixel-9","envelope_id":"e1","as_of_date":"2026-09-15","opening_balance_minor":4200,"as_of_server_seq":15}],
                        "monthly_metric_rollups": [{"month_key":"2026-12","metric_key":"operating_spend_minor","value_minor":12500,"updated_at_utc":1765740000000}],
                        "user_settings": {
                            "id": "default",
                            "profile_json": "{\"display_name\":\"Hyder\"}",
                            "preferences_json": "{}",
                            "spend_settings_json": "{\"primary_currency\":\"CAD\"}",
                            "app_settings_json": "{}",
                            "base_tags_json": "[\"Work\"]",
                            "custom_tags_json": "[\"SideProject\"]",
                            "avatar_data_uri": null,
                            "version": 3,
                            "server_seq": 15,
                            "updated_at_utc": "2026-12-14T20:00:00.000Z",
                            "deleted_at_utc": null
                        }
                    }""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }

        val api = TuduSyncApiClient(
            endpointProvider = object : ServerEndpointProvider {
                override fun getBaseUrl(): String = "https://labserver.example.ts.net:10000"
            },
            tokenStore = FakeTokenStore(),
            engine = engine,
        )
        val store = InMemorySyncLocalStore(initialSeq = 2L, initialBootstrapAt = 1000L).apply {
            outbox.add(
                PendingOutboxMutation(
                    mutationId = "m1",
                    entityType = "task",
                    entityId = "t1",
                    op = "upsert",
                    occurredAtUtc = 1765740000000L,
                    logicalDate = "2026-12-14",
                    payload = JsonObject(mapOf("title" to JsonPrimitive("Ship Phase 2"))),
                ),
            )
        }

        val orchestrator = SyncOrchestrator(api, store)
        val summary = orchestrator.syncNow(todayLogicalDate = "2026-12-14", nowUtc = 1765740000000L)

        assertTrue(sawAuthHeader)
        assertEquals(1, summary.pushedCount)
        assertTrue(summary.didBootstrap)
        assertEquals(15L, summary.headSeq)
        assertEquals(15L, store.cursorState.lastConfirmedPullSeq)
        assertEquals(1, store.lastBootstrap?.balanceCheckpoints?.size)
        assertEquals(4200L, store.lastBootstrap?.balanceCheckpoints?.first()?.openingBalanceMinor)
        assertEquals("default", store.lastBootstrap?.userSettings?.id)
        assertEquals(3, store.lastBootstrap?.userSettings?.version)
        assertEquals(2, summary.pulledCount) // 1 task + 1 user_settings
        assertTrue("m1" in store.ackedIds)
        api.close()
    }

    @Test
    fun taskSyncDtoRoundTripsReminderAndDueTimeFields() {
        val wireJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val dto = TaskSyncDto(
            id = "01945c1e-8c00-7000-8000-000000000001",
            title = "Pay hydro bill",
            priority = 2,
            dueLocalDate = "2026-12-20",
            dueTimeLocal = "17:30",
            reminderPreset = ReminderPreset.CUSTOM.wireValue,
            reminderCustomValue = 45,
            reminderCustomUnit = ReminderOffsetUnit.MIN.wireValue,
            createdAtUtc = 1765740000000L,
            createdLogicalDate = "2026-12-14",
        )
        val encoded = wireJson.encodeToString(TaskSyncDto.serializer(), dto)
        val decoded = wireJson.decodeFromString(TaskSyncDto.serializer(), encoded)
        assertEquals("17:30", decoded.dueTimeLocal)
        assertEquals("custom", decoded.reminderPreset)
        assertEquals(45, decoded.reminderCustomValue)
        assertEquals("min", decoded.reminderCustomUnit)
    }

    @Test
    fun paginatesArchiveWithCompositeKeysetAndHandlesOfflineGracefully() = runTest {
        var callCount = 0
        val engine = MockEngine { req ->
            callCount += 1
            val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
            if (callCount == 1) {
                respond(
                    content = """{"domain":"transactions","items":[{"id":"tx-2","logical_date":"2026-05-02"}],"has_more":true,"next_cursor":{"logical_date":"2026-05-02","id":"tx-2"}}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
            } else {
                throw IllegalStateException("Network unreachable")
            }
        }

        val api = TuduSyncApiClient(
            endpointProvider = object : ServerEndpointProvider {
                override fun getBaseUrl(): String = "https://labserver.example.ts.net:10000"
            },
            tokenStore = FakeTokenStore(),
            engine = engine,
        )

        val pager = ArchivePager(api, ArchiveDomain.TRANSACTIONS, pageSize = 1)
        val p1 = pager.loadNextPage()
        assertEquals(1, p1.items.size)
        assertTrue(p1.hasMore)
        assertFalse(p1.isOffline)

        val p2 = pager.loadNextPage()
        assertEquals(1, p2.items.size)
        assertTrue(p2.isOffline)
        api.close()
    }
}
