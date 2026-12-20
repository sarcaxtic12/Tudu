package com.hyder.tudu.shared

import com.hyder.tudu.shared.sync.ApproveInboxTransactionRequestDto
import com.hyder.tudu.shared.sync.IngestNotificationRequestDto
import com.hyder.tudu.shared.sync.ServerEndpointProvider
import com.hyder.tudu.shared.sync.SplitItemInputDto
import com.hyder.tudu.shared.sync.SyncAuthException
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpendApiClientTest {

    private class FakeTokenStore(private var token: String? = "test-spend-token") : SecureTokenStore {
        override fun getApiToken(): String? = token
        override fun setApiToken(token: String) {
            this.token = token
        }
        override fun clearApiToken() {
            token = null
        }
    }

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    private fun createClient(
        engine: MockEngine,
        token: String? = "test-spend-token",
    ): TuduSyncApiClient = TuduSyncApiClient(
        endpointProvider = object : ServerEndpointProvider {
            override fun getBaseUrl(): String = "https://labserver.example.ts.net:10000"
        },
        tokenStore = FakeTokenStore(token),
        engine = engine,
    )

    @Test
    fun ingestNotificationSendsSnakeCasePayloadAndParsesCreatedAndDuplicateResponses() = runTest {
        var callIndex = 0
        var capturedBodyText = ""
        val engine = MockEngine { req ->
            callIndex += 1
            assertEquals(HttpMethod.Post, req.method)
            assertEquals("/api/v1/notifications/ingest", req.url.encodedPath)
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])
            capturedBodyText = (req.body as TextContent).text

            if (callIndex == 1) {
                respond(
                    content = """{
                        "status": "pending_inbox",
                        "raw_event_id": "raw-1",
                        "transaction_id": "tx-1",
                        "categorization": {
                            "tier": "TIER_2",
                            "canonicalMerchantName": "tim hortons",
                            "coreCategory": "COFFEE",
                            "subcategory": "cafe",
                            "confidence": 0.95,
                            "isAmbiguous": false,
                            "wroteToCache": false
                        },
                        "dedup": {
                            "action": "NEW",
                            "matchedCandidateId": null,
                            "score": 0,
                            "reason": "No matching cross-source candidate",
                            "winningAmountMinor": 475
                        }
                    }""",
                    status = HttpStatusCode.Created,
                    headers = jsonHeaders,
                )
            } else {
                respond(
                    content = """{
                        "status": "duplicate_payload",
                        "raw_event_id": "raw-1",
                        "filter_status": "PURCHASE"
                    }""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
            }
        }

        val api = createClient(engine)
        val reqDto = IngestNotificationRequestDto(
            packageName = NotificationFilter.PACKAGE_CIBC,
            channelId = "alerts",
            title = "CIBC Alert",
            body = "A purchase of $4.75 was made at TIM HORTONS",
            postedAtUtc = 1765740000000L,
            tzIana = "America/Toronto",
        )

        val first = api.ingestNotification(reqDto)
        val sentJson = Json.parseToJsonElement(capturedBodyText).jsonObject
        assertEquals(NotificationFilter.PACKAGE_CIBC, sentJson["package_name"]?.jsonPrimitive?.content)
        assertEquals("alerts", sentJson["channel_id"]?.jsonPrimitive?.content)
        assertEquals(1765740000000L, sentJson["posted_at_utc"]?.jsonPrimitive?.long)
        assertEquals("America/Toronto", sentJson["tz_iana"]?.jsonPrimitive?.content)

        assertEquals("pending_inbox", first.status)
        assertEquals("raw-1", first.rawEventId)
        assertEquals("tx-1", first.transactionId)
        assertEquals("COFFEE", first.categorization?.coreCategory)
        assertEquals(0.95, first.categorization?.confidence)
        assertEquals("NEW", first.dedup?.action)
        assertEquals(475L, first.dedup?.winningAmountMinor)

        val dup = api.ingestNotification(reqDto)
        assertEquals("duplicate_payload", dup.status)
        assertEquals("PURCHASE", dup.filterStatus)
        assertNull(dup.transactionId)
        api.close()
    }

    @Test
    fun fetchRawNotificationLogForwardsQueryFiltersAndParsesEvents() = runTest {
        val engine = MockEngine { req ->
            assertEquals(HttpMethod.Get, req.method)
            assertEquals("/api/v1/notifications/raw-log", req.url.encodedPath)
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])
            assertEquals("25", req.url.parameters["limit"])
            assertEquals("1765749999000", req.url.parameters["before_posted_at_utc"])
            assertEquals("DROPPED_OTP", req.url.parameters["filter_status"])
            assertEquals("CIBC", req.url.parameters["source"])

            respond(
                content = """{
                    "events": [
                        {
                            "id": "raw-99",
                            "source": "CIBC",
                            "package_name": "com.cibc.android.mobi",
                            "channel_id": "security",
                            "payload_sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                            "raw_title": "CIBC",
                            "raw_body": "Your one-time verification code is 123456",
                            "posted_at_utc": 1765745000000,
                            "filter_status": "DROPPED_OTP",
                            "created_at_utc": 1765745001000,
                            "linked_transaction_id": null
                        }
                    ],
                    "has_more": true,
                    "next_before_posted_at_utc": 1765745000000
                }""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val api = createClient(engine)
        val res = api.fetchRawNotificationLog(
            limit = 25,
            beforePostedAtUtc = 1765749999000L,
            filterStatus = "DROPPED_OTP",
            source = "CIBC",
        )
        assertEquals(1, res.events.size)
        assertEquals("raw-99", res.events.first().id)
        assertEquals("DROPPED_OTP", res.events.first().filterStatus)
        assertNull(res.events.first().linkedTransactionId)
        assertTrue(res.hasMore)
        assertEquals(1765745000000L, res.nextBeforePostedAtUtc)
        api.close()
    }

    @Test
    fun inboxFetchApproveAllApproveDismissUnmergeAndResolvePairWorkEndToEnd() = runTest {
        val seenRequests = mutableListOf<Pair<HttpMethod, String>>()
        val engine = MockEngine { req ->
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])
            val path = req.url.encodedPath
            seenRequests.add(req.method to path)

            when (path) {
                "/api/v1/inbox" -> respond(
                    content = """{
                        "items": [
                            {
                                "id": "tx-10",
                                "envelope_id": null,
                                "merchant_id": "tim hortons",
                                "entry_type": "PURCHASE",
                                "tx_kind": "EXPENSE",
                                "amount_minor": 650,
                                "currency_code": "CAD",
                                "home_amount_minor": 650,
                                "is_discretionary": 1,
                                "is_excluded_large": 0,
                                "status": "PENDING_INBOX",
                                "fx_status": "DOMESTIC",
                                "occurred_at_utc": 1765740000000,
                                "tz_iana": "America/Toronto",
                                "logical_date": "2026-12-14",
                                "notes": null,
                                "metadata_json": "{\"category\":\"COFFEE\"}",
                                "version": 1,
                                "server_seq": 42,
                                "deleted_at_utc": null
                            }
                        ],
                        "review_pairs": [
                            {
                                "id": "pair-1",
                                "primary_tx_id": "tx-10",
                                "secondary_tx_id": "tx-11",
                                "similarity_score": 0.78,
                                "match_reason": "Ambiguous CIBC/Wallet match (0.62-0.85)",
                                "status": "REVIEW",
                                "created_at_utc": 1765740005000,
                                "resolved_at_utc": null
                            }
                        ]
                    }""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/v1/inbox/approve-all" -> respond(
                    content = """{"approved_count": 2, "approved_ids": ["tx-10", "tx-12"]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/v1/inbox/tx-10/approve" -> {
                    val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
                    assertEquals("GROCERIES", body["category"]?.jsonPrimitive?.content)
                    assertEquals(true, body["save_merchant_rule"]?.jsonPrimitive?.boolean)
                    assertEquals(2, body["splits"]?.jsonArray?.size)
                    respond(
                        content = """{"transaction": {
                            "id": "tx-10",
                            "amount_minor": 650,
                            "home_amount_minor": 650,
                            "status": "APPROVED",
                            "occurred_at_utc": 1765740000000,
                            "logical_date": "2026-12-14",
                            "version": 2,
                            "server_seq": 43
                        }}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/inbox/tx-11/dismiss" -> {
                    val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
                    assertEquals("Duplicate receipt", body["reason"]?.jsonPrimitive?.content)
                    respond(
                        content = """{"transaction": {
                            "id": "tx-11",
                            "amount_minor": 650,
                            "home_amount_minor": 650,
                            "status": "DISMISSED",
                            "notes": "Duplicate receipt",
                            "occurred_at_utc": 1765740000000,
                            "logical_date": "2026-12-14",
                            "version": 2,
                            "server_seq": 44
                        }}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/inbox/pair-1/unmerge" -> respond(
                    content = """{
                        "pair_id": "pair-1",
                        "primary_tx_id": "tx-10",
                        "secondary_tx_id": "tx-11",
                        "status": "UNMERGED"
                    }""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/v1/spend/inbox/approve" -> {
                    val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
                    assertEquals("pair-1", body["pair_id"]?.jsonPrimitive?.content)
                    assertEquals("merge", body["pair_action"]?.jsonPrimitive?.content)
                    respond(
                        content = """{
                            "pair_id": "pair-1",
                            "status": "MERGED",
                            "primary_tx_id": "tx-10",
                            "secondary_tx_id": "tx-11"
                        }""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }

        val api = createClient(engine)

        val inbox = api.fetchInbox()
        assertEquals(1, inbox.items.size)
        assertEquals(650L, inbox.items.first().amountMinor)
        assertEquals(1, inbox.reviewPairs.size)
        assertEquals("pair-1", inbox.reviewPairs.first().id)

        val approveAll = api.approveAllInbox()
        assertEquals(2, approveAll.approvedCount)
        assertEquals(listOf("tx-10", "tx-12"), approveAll.approvedIds)

        val approved = api.approveInboxTransaction(
            transactionId = "tx-10",
            request = ApproveInboxTransactionRequestDto(
                category = "GROCERIES",
                saveMerchantRule = true,
                splits = listOf(
                    SplitItemInputDto(categoryId = "GROCERIES", amountMinor = 400L),
                    SplitItemInputDto(categoryId = "PERSONAL", amountMinor = 250L),
                ),
            ),
        )
        assertEquals("APPROVED", approved.transaction?.status)

        val dismissed = api.dismissInboxTransaction("tx-11", reason = "Duplicate receipt")
        assertEquals("DISMISSED", dismissed.transaction?.status)
        assertEquals("Duplicate receipt", dismissed.transaction?.notes)

        val unmerged = api.unmergeInboxTransaction("pair-1")
        assertEquals("UNMERGED", unmerged.status)
        assertEquals("tx-11", unmerged.secondaryTxId)

        val resolved = api.resolveInboxPair("pair-1", "merge")
        assertEquals("MERGED", resolved.status)
        assertEquals("pair-1", resolved.pairId)

        assertFailsWith<IllegalArgumentException> {
            api.resolveInboxPair("pair-1", "invalid_action")
        }

        assertEquals(6, seenRequests.size)
        api.close()
    }

    @Test
    fun splitsGetAndPutUseCorrectMethodsAndPayloads() = runTest {
        val engine = MockEngine { req ->
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])
            assertEquals("/api/v1/transactions/tx-50/splits", req.url.encodedPath)
            when (req.method) {
                HttpMethod.Get -> respond(
                    content = """{
                        "transaction_id": "tx-50",
                        "splits": [
                            {"id": "sp-1", "transaction_id": "tx-50", "category_id": "GROCERIES", "amount_minor": 3000},
                            {"id": "sp-2", "transaction_id": "tx-50", "category_id": "HEALTH", "amount_minor": 2000}
                        ]
                    }""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                HttpMethod.Put -> {
                    val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
                    val arr = body["splits"]?.jsonArray
                    assertNotNull(arr)
                    assertEquals(2, arr.size)
                    assertEquals("GROCERIES", arr[0].jsonObject["category_id"]?.jsonPrimitive?.content)
                    assertEquals(3500, arr[0].jsonObject["amount_minor"]?.jsonPrimitive?.int)
                    respond(
                        content = """{
                            "transaction_id": "tx-50",
                            "splits": [
                                {"id": "sp-3", "transaction_id": "tx-50", "category_id": "GROCERIES", "amount_minor": 3500},
                                {"id": "sp-4", "transaction_id": "tx-50", "category_id": "SHOPPING", "amount_minor": 1500}
                            ]
                        }""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("{}", HttpStatusCode.MethodNotAllowed, jsonHeaders)
            }
        }

        val api = createClient(engine)
        val fetched = api.getTransactionSplits("tx-50")
        assertEquals("tx-50", fetched.transactionId)
        assertEquals(2, fetched.splits.size)
        assertEquals(3000L, fetched.splits[0].amountMinor)

        val replaced = api.putTransactionSplits(
            transactionId = "tx-50",
            splits = listOf(
                SplitItemInputDto(categoryId = "GROCERIES", amountMinor = 3500L),
                SplitItemInputDto(categoryId = "SHOPPING", amountMinor = 1500L),
            ),
        )
        assertEquals(2, replaced.splits.size)
        assertEquals("SHOPPING", replaced.splits[1].categoryId)
        assertEquals(1500L, replaced.splits[1].amountMinor)
        api.close()
    }

    @Test
    fun importCibcCsvPostsJsonPayloadAndDeserializesSummary() = runTest {
        val sampleCsv = "2026-12-14,TIM HORTONS #1234,4.75,,4500********4321\n2026-12-14,AMAZON REFUND,,12.00,4500********4321"
        val engine = MockEngine { req ->
            assertEquals(HttpMethod.Post, req.method)
            assertEquals("/api/v1/spend/import/cibc-csv", req.url.encodedPath)
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])

            val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
            assertEquals(sampleCsv, body["csv"]?.jsonPrimitive?.content)
            assertEquals("America/Toronto", body["tz_iana"]?.jsonPrimitive?.content)

            respond(
                content = """{
                    "matched_count": 1,
                    "created_pending_count": 0,
                    "refund_count": 1,
                    "skipped_rows": 0,
                    "created_ids": ["tx-refund-1"]
                }""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val api = createClient(engine)
        val result = api.importCibcCsv(csv = sampleCsv, tzIana = "America/Toronto")
        assertEquals(1, result.matchedCount)
        assertEquals(0, result.createdPendingCount)
        assertEquals(1, result.refundCount)
        assertEquals(0, result.skippedRows)
        assertEquals(listOf("tx-refund-1"), result.createdIds)
        api.close()
    }

    @Test
    fun fetchMonthlyStatsDeserializesCamelCaseServerContractAndMapsToDomain() = runTest {
        val engine = MockEngine { req ->
            assertEquals(HttpMethod.Get, req.method)
            assertEquals("/api/v1/stats", req.url.encodedPath)
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])
            assertEquals("2026-12", req.url.parameters["month"])
            assertEquals("true", req.url.parameters["include_excluded"])

            respond(
                content = """{
                    "monthKey": "2026-12",
                    "includeExcluded": true,
                    "hero": {
                        "initialBudgetMinor": 100000,
                        "currentBudgetMinor": 100000,
                        "operatingSpendMinor": 45000,
                        "excludedSpendMinor": 25000,
                        "displayedSpendMinor": 70000,
                        "refundCreditMinor": 1200,
                        "netRolloverMinor": 55000,
                        "remainingPoolMinor": 55000,
                        "isOverrun": false,
                        "overrunMinor": 0,
                        "recommendedBudgetMinor": 100000,
                        "budgetLocked": false
                    },
                    "dailyPace": [
                        {
                            "date": "2026-12-01",
                            "isActiveDay": true,
                            "baseAllowanceMinor": 4348,
                            "effectiveAllowanceMinor": 4348,
                            "operatingSpendMinor": 1500,
                            "offDaySpendMinor": 0,
                            "excludedSpendMinor": 0,
                            "endOfDayRolloverMinor": 2848,
                            "cumulativeOperatingSpendMinor": 1500,
                            "cumulativeIdealSpendMinor": 4348
                        }
                    ],
                    "categoryBreakdown": [
                        {
                            "category": "GROCERIES",
                            "totalMinor": 45000,
                            "txCount": 8,
                            "basisPoints": 6429
                        },
                        {
                            "category": "TRAVEL",
                            "totalMinor": 25000,
                            "txCount": 1,
                            "basisPoints": 3571
                        }
                    ],
                    "topMerchants": [
                        {
                            "merchant": "Loblaws",
                            "totalMinor": 32000,
                            "visitCount": 5
                        }
                    ],
                    "sixMonthComparison": [
                        {
                            "monthKey": "2026-12",
                            "budgetMinor": 100000,
                            "operatingSpendMinor": 45000,
                            "excludedSpendMinor": 25000,
                            "displayedSpendMinor": 70000
                        }
                    ],
                    "virtual_round_up_minor": 345
                }""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val api = createClient(engine)
        val stats = api.fetchMonthlyStats(month = "2026-12", includeExcluded = true)
        assertEquals("2026-12", stats.monthKey)
        assertTrue(stats.includeExcluded)
        assertEquals(100_000L, stats.hero.initialBudgetMinor)
        assertEquals(70_000L, stats.hero.displayedSpendMinor)
        assertEquals(1_200L, stats.hero.refundCreditMinor)
        assertFalse(stats.hero.isOverrun)
        assertEquals(1, stats.dailyPace.size)
        assertEquals(2848L, stats.dailyPace.first().endOfDayRolloverMinor)
        assertEquals(2, stats.categoryBreakdown.size)
        assertEquals(6429, stats.categoryBreakdown.first().basisPoints)
        assertEquals("Loblaws", stats.topMerchants.first().merchant)
        assertEquals(1, stats.sixMonthComparison.size)
        assertEquals(70_000L, stats.sixMonthComparison.first().displayedSpendMinor)

        val domain = stats.toDomain()
        assertEquals(stats.monthKey, domain.monthKey)
        assertEquals(stats.hero.remainingPoolMinor, domain.hero.remainingPoolMinor)
        assertEquals(stats.categoryBreakdown.first().category, domain.categoryBreakdown.first().category)
        assertEquals(345L, stats.virtualRoundUpMinor)
        assertEquals(345L, domain.virtualRoundUpMinor)
        api.close()
    }

    @Test
    fun adminBackupWorkspaceSnapshotAndSpendResetEndpointsUseExactContracts() = runTest {
        val sampleSnapshot = """{"schema_version":1,"exported_at_utc":1765740000000,"tasks":[]}"""
        var sawResetConfirm = false
        var capturedImportBody = ""
        val engine = MockEngine { req ->
            assertEquals("Bearer test-spend-token", req.headers[HttpHeaders.Authorization])
            when (req.url.encodedPath) {
                "/api/v1/admin/backup" -> {
                    assertEquals(HttpMethod.Post, req.method)
                    respond(
                        content = """{"ok":true,"backup_path":"/var/backups/tudu-1.db","retained":5,"pruned_count":1}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/workspace/export" -> {
                    assertEquals(HttpMethod.Get, req.method)
                    respond(
                        content = sampleSnapshot,
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/workspace/import" -> {
                    assertEquals(HttpMethod.Post, req.method)
                    capturedImportBody = (req.body as TextContent).text
                    respond(
                        content = """{"ok":true,"imported_counts":{"tasks":4,"transactions":12},"server_head_seq":99}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/spend/reset" -> {
                    assertEquals(HttpMethod.Post, req.method)
                    val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
                    sawResetConfirm = body["confirm"]?.jsonPrimitive?.boolean == true
                    respond(
                        content = """{"ok":true,"cleared_transactions":18}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }

        val api = createClient(engine)

        val backup = api.triggerServerBackup().getOrThrow()
        assertTrue(backup.ok)
        assertEquals(5, backup.retained)
        assertEquals(1, backup.prunedCount)

        val exported = api.exportWorkspaceSnapshot().getOrThrow()
        assertEquals(sampleSnapshot, exported)

        val imported = api.importWorkspaceSnapshot(sampleSnapshot).getOrThrow()
        assertTrue(imported.ok)
        assertEquals(sampleSnapshot, capturedImportBody)
        assertEquals(4, imported.importedCounts["tasks"])
        assertEquals(99L, imported.serverHeadSeq)

        val reset = api.resetSpendLedger().getOrThrow()
        assertTrue(sawResetConfirm)
        assertTrue(reset.ok)
        assertEquals(18, reset.clearedTransactions)

        api.close()
    }

    @Test
    fun spendEndpointsFailClosedWhenTokenMissingOrRejected() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":"Unauthorized"}""",
                status = HttpStatusCode.Unauthorized,
                headers = jsonHeaders,
            )
        }

        val noTokenClient = createClient(engine, token = null)
        assertFailsWith<SyncAuthException> {
            noTokenClient.fetchInbox()
        }
        assertTrue(noTokenClient.triggerServerBackup().exceptionOrNull() is SyncAuthException)
        assertTrue(noTokenClient.exportWorkspaceSnapshot().exceptionOrNull() is SyncAuthException)
        assertTrue(noTokenClient.importWorkspaceSnapshot("{}").exceptionOrNull() is SyncAuthException)
        assertTrue(noTokenClient.resetSpendLedger().exceptionOrNull() is SyncAuthException)
        noTokenClient.close()

        val unauthorizedClient = createClient(engine, token = "bad-token")
        assertFailsWith<SyncAuthException> {
            unauthorizedClient.fetchMonthlyStats(month = "2026-12")
        }
        unauthorizedClient.close()
    }
}
