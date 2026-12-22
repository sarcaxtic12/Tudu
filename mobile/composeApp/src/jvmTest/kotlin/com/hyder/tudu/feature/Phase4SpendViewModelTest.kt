package com.hyder.tudu.feature

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.hyder.tudu.app.InMemoryPreferencesStore
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TransactionMetadata
import com.hyder.tudu.data.UserSettingsRepository
import com.hyder.tudu.data.local.IncrementalVacuumDriver
import com.hyder.tudu.data.local.MonthlyMetricRollupEntity
import com.hyder.tudu.data.local.RawNotificationOutboxEntity
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TUDU_MIGRATION_1_2
import com.hyder.tudu.data.local.TUDU_MIGRATION_2_3
import com.hyder.tudu.data.local.TaskEntity
import com.hyder.tudu.data.local.TransactionEntity
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.feature.settings.SettingsViewModel
import com.hyder.tudu.feature.spend.SpendComposerDraft
import com.hyder.tudu.feature.spend.SpendSubTab
import com.hyder.tudu.feature.spend.SpendTabMode
import com.hyder.tudu.feature.spend.SpendViewModel
import com.hyder.tudu.shared.CsvFilePickerBridge
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.OverspendHandling
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.SpendAlertsBridge
import com.hyder.tudu.shared.SpendSettingsConfig
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.WorkspaceSnapshotBridge
import com.hyder.tudu.shared.sync.InboxPairDto
import com.hyder.tudu.shared.sync.InboxResponseDto
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.SpendTransactionDto
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class SpendFakeCredentialStore(
    private var url: String? = "https://tudu.example.ts.net:10000",
    private var token: String? = "phase4-test-token",
) : SecureTokenStore, MutableServerEndpointProvider {
    override fun getApiToken(): String? = token
    override fun setApiToken(token: String) {
        this.token = token
    }

    override fun clearApiToken() {
        this.token = null
    }

    override fun getBaseUrl(): String? = url
    override fun setBaseUrl(url: String) {
        this.url = url
    }
}

private class FakeCsvFilePickerBridge(
    private val nextResult: Result<String>?,
) : CsvFilePickerBridge {
    var pickCount = 0
    override suspend fun pickCsvText(): Result<String>? {
        pickCount += 1
        return nextResult
    }
}

class Phase4SpendViewModelTest {

    // 2026-12-14 15:00 EST (Monday) = 2026-12-14T20:00:00Z
    private val baseNowUtc = 1797278400000L

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val wireJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private fun openTempDatabase(): Pair<TuduDatabase, File> {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-phase4-vm-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_phase4_test.db")
        val db = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        return db to dir
    }

    private fun createMockApiClient(engine: MockEngine): TuduSyncApiClient {
        val creds = SpendFakeCredentialStore()
        return TuduSyncApiClient(
            endpointProvider = creds,
            tokenStore = creds,
            engine = engine,
        )
    }

    private suspend fun awaitCondition(
        timeoutMs: Long = 10_000L,
        description: String = "condition",
        predicate: suspend () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(20L)
        }
        assertTrue(predicate(), "Timed out waiting for: $description")
    }

    @Test
    fun manualCadExpenseAutoExcludesLargePurchaseAndSupportsDrawerToggleAndOneTapRestore() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val repo = SpendRepository(db = db, localStore = localStore, clockUtcMs = { nowUtc })
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )

            // Seed $1,000.00 monthly budget for 2026-12 (Mon-Fri)
            vm.saveBudgetCustomization(
                budgetMinor = 100_000L,
                activeDaysMask = Temporal.ACTIVE_DAYS_MON_FRI,
                modeWire = "MONTHLY",
            )
            awaitCondition(description = "monthly budget saved") {
                vm.uiState.value.monthlyBudgetMinor == 100_000L
            }
            val safeBefore = vm.uiState.value.safeToSpendMinor
            assertTrue(safeBefore > 0L)

            // 1. Log normal $18.40 CAD expense -> appears in daily ledger group, reduces Safe-to-Spend
            nowUtc += 1_000L
            vm.logQuickExpense(
                merchantName = "Tim Hortons",
                amountMinor = 1_840L,
                category = "Dining & Coffee",
                notes = "Coffee & wrap",
            )
            awaitCondition(description = "normal expense appears in ledger") {
                vm.uiState.value.dailyGroups.any { g -> g.items.any { it.merchantName == "Tim Hortons" } }
            }
            assertEquals(1_840L, vm.uiState.value.monthOperatingSpentMinor)
            assertEquals(safeBefore - 1_840L, vm.uiState.value.safeToSpendMinor)
            assertTrue(vm.uiState.value.excludedLargeItems.isEmpty())

            // 2. Log $250.00 CAD expense (> $150.00 threshold) -> auto-flagged isExcludedLarge = true
            nowUtc += 1_000L
            vm.logQuickExpense(
                merchantName = "Best Buy Canada",
                amountMinor = 25_000L,
                category = "Shopping",
            )
            awaitCondition(description = "large purchase auto-excluded into drawer") {
                vm.uiState.value.excludedLargeItems.size == 1
            }
            val largeItem = vm.uiState.value.excludedLargeItems.first()
            assertEquals("Best Buy Canada", largeItem.merchantName)
            assertTrue(largeItem.isExcludedLarge)
            assertTrue(largeItem.largePurchaseFlagged)
            assertEquals(25_000L, vm.uiState.value.excludedLargeTotalMinor)
            // Operating burn remains strictly unaffected by excluded large purchase
            assertEquals(1_840L, vm.uiState.value.monthOperatingSpentMinor)
            assertEquals(safeBefore - 1_840L, vm.uiState.value.safeToSpendMinor)

            // 3. Toggle excluded drawer & 1-tap restore into operating budget burn
            assertFalse(vm.uiState.value.excludedDrawerExpanded)
            vm.toggleExcludedDrawer()
            assertTrue(vm.uiState.value.excludedDrawerExpanded)

            nowUtc += 1_000L
            vm.toggleExcludeTransaction(largeItem.idBytes, exclude = false)
            awaitCondition(description = "restored large purchase enters operating burn") {
                vm.uiState.value.excludedLargeItems.isEmpty() &&
                    vm.uiState.value.monthOperatingSpentMinor == 26_840L
            }
            assertEquals(safeBefore - 26_840L, vm.uiState.value.safeToSpendMinor)
            assertTrue(
                vm.uiState.value.dailyGroups.flatMap { it.items }.any { it.merchantName == "Best Buy Canada" && !it.isExcludedLarge },
            )
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun refundCreditRendersInLedgerMutedWithoutReducingOrDistortingOperatingBurn() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val repo = SpendRepository(db = db, localStore = localStore, clockUtcMs = { nowUtc })
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )

            vm.saveBudgetCustomization(100_000L, Temporal.ACTIVE_DAYS_MON_FRI, "MONTHLY")
            awaitCondition(description = "budget ready") { vm.uiState.value.monthlyBudgetMinor == 100_000L }

            // Log $40.00 operating purchase
            nowUtc += 1_000L
            vm.logQuickExpense("Shoppers Drug Mart", 4_000L, "Health & Pharmacy")
            awaitCondition(description = "purchase visible") { vm.uiState.value.monthOperatingSpentMinor == 4_000L }
            val safeBeforeRefund = vm.uiState.value.safeToSpendMinor

            // Insert REFUND_CREDIT of $25.00 into Room
            nowUtc += 1_000L
            val refundId = UuidV7.generateBytes(nowUtc)
            db.spendDao().upsertTransaction(
                TransactionEntity(
                    id = refundId,
                    merchantId = "AMAZON.CA",
                    entryType = "REFUND_CREDIT",
                    txKind = "CREDIT",
                    amountMinor = 2_500L,
                    currencyCode = "CAD",
                    homeAmountMinor = 2_500L,
                    isDiscretionary = 1,
                    isExcludedLarge = 0,
                    status = "APPROVED",
                    fxStatus = "DOMESTIC",
                    occurredAtUtc = nowUtc,
                    tzIana = Temporal.DEFAULT_TZ_IANA,
                    logicalDate = "2026-12-14",
                    metadataJson = TransactionMetadata(
                        merchantName = "Amazon.ca Refund",
                        category = "Shopping",
                        source = "CIBC",
                    ).encode(),
                    version = 1,
                    serverSeq = 10L,
                    syncState = "synced",
                ),
            )

            awaitCondition(description = "refund credit renders in daily ledger") {
                vm.uiState.value.dailyGroups.flatMap { it.items }.any { it.merchantName == "Amazon.ca Refund" }
            }

            val todayGroup = vm.uiState.value.dailyGroups.first { it.logicalDate == "2026-12-14" }
            val refundItem = todayGroup.items.first { it.merchantName == "Amazon.ca Refund" }
            assertTrue(refundItem.isRefundCredit)
            // Operating burn & Safe-to-Spend MUST NOT be reduced or distorted by refund credit
            assertEquals(4_000L, todayGroup.operatingTotalMinor)
            assertEquals(4_000L, vm.uiState.value.monthOperatingSpentMinor)
            assertEquals(safeBeforeRefund, vm.uiState.value.safeToSpendMinor)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun recategorizationWritesTier1MerchantRuleAndSplitsValidateAndPersistViaServer() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var putSplitsCallCount = 0
        var lastSplitsTxId: String? = null
        val engine = MockEngine { req ->
            when {
                req.method == HttpMethod.Get && req.url.encodedPath == "/api/v1/inbox" -> {
                    respond(
                        content = wireJson.encodeToString(InboxResponseDto()),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Put && req.url.encodedPath.matches(Regex("^/api/v1/transactions/[^/]+/splits$")) -> {
                    putSplitsCallCount += 1
                    val txId = req.url.encodedPath.removePrefix("/api/v1/transactions/").removeSuffix("/splits")
                    lastSplitsTxId = txId
                    val bodyText = (req.body as TextContent).text
                    val parsed = wireJson.parseToJsonElement(bodyText).jsonObject
                    val splitNodes = parsed["splits"]!!.jsonArray
                    val responseSplits = splitNodes.joinToString(",") { elem ->
                        val obj = elem.jsonObject
                        val sid = obj["id"]!!.jsonPrimitive.content
                        val cat = obj["category_id"]!!.jsonPrimitive.content
                        val amt = obj["amount_minor"]!!.jsonPrimitive.long
                        """{"id":"$sid","transaction_id":"$txId","category_id":"$cat","amount_minor":$amt}"""
                    }
                    respond(
                        content = """{"transaction_id":"$txId","splits":[$responseSplits]}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("""{"error":"unhandled ${req.url.encodedPath}"}""", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val apiClient = createMockApiClient(engine)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val repo = SpendRepository(
                db = db,
                localStore = localStore,
                apiClientProvider = { apiClient },
                clockUtcMs = { nowUtc },
            )
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )

            vm.logQuickExpense("Costco Wholesale", 5_000L, "Other")
            awaitCondition(description = "costco transaction logged") {
                vm.uiState.value.dailyGroups.flatMap { it.items }.any { it.merchantName == "Costco Wholesale" }
            }
            val tx = vm.uiState.value.dailyGroups.flatMap { it.items }.first { it.merchantName == "Costco Wholesale" }
            val outboxBefore = db.syncOutboxDao().countPending()

            // 1. Recategorize + write Tier 1 merchant rule
            nowUtc += 1_000L
            vm.saveTransactionEdits(
                txIdBytes = tx.idBytes,
                merchantName = "Costco Wholesale",
                category = "Groceries",
                notes = "Weekly essentials",
                isExcludedLarge = false,
                saveMerchantRule = true,
            )
            awaitCondition(description = "tier 1 merchant rule and tx edit persisted") {
                db.pinnedSyncDao().listMerchantRules().any {
                    it.normalizedMerchant == "COSTCO WHOLESALE" && it.coreCategory == "Groceries"
                } && db.syncOutboxDao().countPending() > outboxBefore
            }
            val editedTx = db.spendDao().getTransactionById(tx.idBytes)!!
            assertEquals("Weekly essentials", editedTx.notes)
            assertEquals("Groceries", TransactionMetadata.parse(editedTx.metadataJson).category)

            // 2. Reject mismatched split sum cleanly without writing splits
            nowUtc += 1_000L
            vm.saveTransactionSplits(
                txIdBytes = tx.idBytes,
                splits = listOf("Groceries" to 3_000L, "Shopping" to 1_000L),
            )
            awaitCondition(description = "mismatch error banner shown") {
                vm.uiState.value.statusBanner?.contains("must equal", ignoreCase = true) == true
            }
            assertEquals(0, putSplitsCallCount)
            assertTrue(db.spendDao().getSplitsForTransaction(tx.idBytes).isEmpty())

            // 3. Save valid multi-category splits via PUT /api/v1/transactions/{id}/splits
            nowUtc += 1_000L
            vm.saveTransactionSplits(
                txIdBytes = tx.idBytes,
                splits = listOf("Groceries" to 3_500L, "Shopping" to 1_500L),
            )
            awaitCondition(description = "splits persisted locally and synced") {
                val splits = db.spendDao().getSplitsForTransaction(tx.idBytes)
                putSplitsCallCount == 1 &&
                    splits.size == 2 &&
                    splits.all { it.syncState == "synced" } &&
                    vm.uiState.value.dailyGroups.flatMap { it.items }.first { it.idHex == tx.idHex }.hasSplits
            }
            assertEquals(1, putSplitsCallCount)
            assertEquals(tx.idHex, lastSplitsTxId)
            val persistedSplits = db.spendDao().getSplitsForTransaction(tx.idBytes)
            assertEquals(listOf("Groceries" to 3_500L, "Shopping" to 1_500L), persistedSplits.map { it.categoryId to it.amountMinor })
            assertTrue(persistedSplits.all { it.syncState == "synced" })
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            apiClient.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun pendingInboxFlowsApproveDismissApproveAllMergeKeepBothAndUnmerge() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        // Generate valid UUIDv7 IDs for 3 standalone pending items and 2 duplicate review pairs
        val standaloneApproveId = UuidV7.generate(baseNowUtc + 10L)
        val standaloneDismissId = UuidV7.generate(baseNowUtc + 20L)
        val standaloneBulkId = UuidV7.generate(baseNowUtc + 30L)
        val pair1PrimaryId = UuidV7.generate(baseNowUtc + 40L)
        val pair1SecondaryId = UuidV7.generate(baseNowUtc + 50L)
        val pair2PrimaryId = UuidV7.generate(baseNowUtc + 60L)
        val pair2SecondaryId = UuidV7.generate(baseNowUtc + 70L)

        fun makeTx(id: String, merchant: String, amount: Long, source: String): SpendTransactionDto =
            SpendTransactionDto(
                id = id,
                merchantId = merchant.uppercase(),
                entryType = "PURCHASE",
                txKind = "EXPENSE",
                amountMinor = amount,
                currencyCode = "CAD",
                homeAmountMinor = amount,
                isDiscretionary = 1,
                isExcludedLarge = 0,
                status = "PENDING_INBOX",
                fxStatus = "DOMESTIC",
                occurredAtUtc = baseNowUtc + 100L,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                logicalDate = "2026-12-14",
                metadataJson = TransactionMetadata(
                    merchantName = merchant,
                    category = "Other",
                    source = source,
                ).encode(),
                version = 1,
                serverSeq = 100L,
            )

        val serverTxs = linkedMapOf(
            standaloneApproveId to makeTx(standaloneApproveId, "Second Cup", 625L, "WALLET"),
            standaloneDismissId to makeTx(standaloneDismissId, "Pending Preauth", 100L, "CIBC"),
            standaloneBulkId to makeTx(standaloneBulkId, "Metro Groceries", 4_210L, "CIBC"),
            pair1PrimaryId to makeTx(pair1PrimaryId, "Starbucks", 750L, "CIBC"),
            pair1SecondaryId to makeTx(pair1SecondaryId, "Starbucks", 750L, "WALLET"),
            pair2PrimaryId to makeTx(pair2PrimaryId, "Loblaws", 2_100L, "CIBC"),
            pair2SecondaryId to makeTx(pair2SecondaryId, "Loblaws", 2_100L, "WALLET"),
        )
        val serverPairs = linkedMapOf(
            "pair-merge-1" to InboxPairDto(
                id = "pair-merge-1",
                primaryTxId = pair1PrimaryId,
                secondaryTxId = pair1SecondaryId,
                similarityScore = 0.91,
                matchReason = "Exact CAD amount + 2m window",
                status = "PENDING_REVIEW",
                createdAtUtc = baseNowUtc + 80L,
            ),
            "pair-keep-2" to InboxPairDto(
                id = "pair-keep-2",
                primaryTxId = pair2PrimaryId,
                secondaryTxId = pair2SecondaryId,
                similarityScore = 0.78,
                matchReason = "Same merchant & amount",
                status = "PENDING_REVIEW",
                createdAtUtc = baseNowUtc + 90L,
            ),
        )

        val recordedCalls = mutableListOf<String>()
        val engine = MockEngine { req ->
            val path = req.url.encodedPath
            recordedCalls.add("${req.method.value} $path")
            when {
                req.method == HttpMethod.Get && path == "/api/v1/inbox" -> {
                    val pendingItems = serverTxs.values.filter { it.status == "PENDING_INBOX" }
                    val openPairs = serverPairs.values.filter { it.status == "PENDING_REVIEW" }
                    respond(
                        content = wireJson.encodeToString(InboxResponseDto(items = pendingItems, reviewPairs = openPairs)),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Post && path == "/api/v1/inbox/approve-all" -> {
                    val pairedIds = serverPairs.values
                        .filter { it.status == "PENDING_REVIEW" }
                        .flatMap { listOf(it.primaryTxId, it.secondaryTxId) }
                        .toSet()
                    val approvedIds = mutableListOf<String>()
                    for ((id, tx) in serverTxs) {
                        if (tx.status == "PENDING_INBOX" && id !in pairedIds) {
                            serverTxs[id] = tx.copy(status = "APPROVED", version = tx.version + 1)
                            approvedIds.add(id)
                        }
                    }
                    val idsJson = approvedIds.joinToString(",") { "\"$it\"" }
                    respond(
                        content = """{"approved_count":${approvedIds.size},"approved_ids":[$idsJson]}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Post && path.endsWith("/approve") && path.startsWith("/api/v1/inbox/") -> {
                    val id = path.removePrefix("/api/v1/inbox/").removeSuffix("/approve")
                    val body = wireJson.parseToJsonElement((req.body as TextContent).text).jsonObject
                    val cat = body["category"]?.jsonPrimitive?.content
                    val existing = serverTxs[id]!!
                    val nextMeta = TransactionMetadata.parse(existing.metadataJson).copy(category = cat ?: "Other").encode()
                    val updated = existing.copy(status = "APPROVED", metadataJson = nextMeta, version = existing.version + 1)
                    serverTxs[id] = updated
                    respond(
                        content = """{"transaction":${wireJson.encodeToString(updated)}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Post && path.endsWith("/dismiss") && path.startsWith("/api/v1/inbox/") -> {
                    val id = path.removePrefix("/api/v1/inbox/").removeSuffix("/dismiss")
                    val existing = serverTxs[id]!!
                    val updated = existing.copy(status = "DISMISSED", version = existing.version + 1)
                    serverTxs[id] = updated
                    respond(
                        content = """{"transaction":${wireJson.encodeToString(updated)}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Post && path == "/api/v1/spend/inbox/approve" -> {
                    val body = wireJson.parseToJsonElement((req.body as TextContent).text).jsonObject
                    val pairId = body["pair_id"]!!.jsonPrimitive.content
                    val action = body["pair_action"]!!.jsonPrimitive.content
                    val pair = serverPairs[pairId]!!
                    val nextStatus = when (action) {
                        "merge" -> {
                            val sec = serverTxs[pair.secondaryTxId]!!
                            serverTxs[pair.secondaryTxId] = sec.copy(status = "MERGED_SECONDARY", version = sec.version + 1)
                            "MERGED"
                        }
                        "keep_both" -> "KEEP_BOTH"
                        else -> "DISMISSED"
                    }
                    serverPairs[pairId] = pair.copy(status = nextStatus)
                    respond(
                        content = """{"pair_id":"$pairId","status":"$nextStatus","primary_tx_id":"${pair.primaryTxId}","secondary_tx_id":"${pair.secondaryTxId}"}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Post && path.endsWith("/unmerge") && path.startsWith("/api/v1/inbox/") -> {
                    val pair = serverPairs["pair-merge-1"]!!
                    serverPairs["pair-merge-1"] = pair.copy(status = "PENDING_REVIEW")
                    val pri = serverTxs[pair.primaryTxId]!!
                    val sec = serverTxs[pair.secondaryTxId]!!
                    serverTxs[pair.primaryTxId] = pri.copy(status = "PENDING_INBOX", version = pri.version + 1)
                    serverTxs[pair.secondaryTxId] = sec.copy(status = "PENDING_INBOX", version = sec.version + 1)
                    respond(
                        content = """{"pair_id":"${pair.id}","status":"PENDING_REVIEW","primary_tx_id":"${pair.primaryTxId}","secondary_tx_id":"${pair.secondaryTxId}"}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("""{"error":"unhandled $path"}""", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val apiClient = createMockApiClient(engine)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            val repo = SpendRepository(
                db = db,
                localStore = localStore,
                apiClientProvider = { apiClient },
                clockUtcMs = { baseNowUtc },
            )
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { baseNowUtc },
            )

            // 1. Initial refreshInbox populates 3 standalone pending + 2 review pairs -> pendingCount = 5
            awaitCondition(description = "inbox populated from mock server") {
                vm.uiState.value.pendingItems.size == 3 &&
                    vm.uiState.value.reviewPairs.size == 2 &&
                    vm.uiState.value.pendingCount == 5
            }

            // 2. approvePendingItem (with category + Tier 1 merchant rule)
            vm.approvePendingItem(
                txIdBytes = UuidV7.parseToBytes(standaloneApproveId),
                category = "Dining & Coffee",
                isExcludedLarge = false,
                saveMerchantRule = true,
            )
            awaitCondition(description = "standalone item approved") {
                vm.uiState.value.pendingItems.size == 2 &&
                    db.spendDao().getTransactionById(UuidV7.parseToBytes(standaloneApproveId))?.status == "APPROVED"
            }
            assertTrue(
                db.pinnedSyncDao().listMerchantRules().any {
                    it.normalizedMerchant == "SECOND CUP" && it.coreCategory == "Dining & Coffee"
                },
            )

            // 3. dismissPendingItem
            vm.dismissPendingItem(UuidV7.parseToBytes(standaloneDismissId))
            awaitCondition(description = "standalone item dismissed") {
                vm.uiState.value.pendingItems.size == 1 &&
                    db.spendDao().getTransactionById(UuidV7.parseToBytes(standaloneDismissId))?.status == "DISMISSED"
            }

            // 4. approveAllPending
            vm.approveAllPending()
            awaitCondition(description = "remaining standalone item approved via approve-all") {
                vm.uiState.value.pendingItems.isEmpty() &&
                    db.spendDao().getTransactionById(UuidV7.parseToBytes(standaloneBulkId))?.status == "APPROVED"
            }

            // 5. mergeReviewPair
            vm.mergeReviewPair("pair-merge-1")
            awaitCondition(description = "pair-merge-1 merged") {
                vm.uiState.value.reviewPairs.size == 1 &&
                    db.spendDao().getTransactionById(UuidV7.parseToBytes(pair1SecondaryId))?.status == "MERGED_SECONDARY"
            }

            // 6. keepBothReviewPair
            vm.keepBothReviewPair("pair-keep-2")
            awaitCondition(description = "pair-keep-2 resolved as keep_both") {
                vm.uiState.value.reviewPairs.isEmpty()
            }
            assertEquals("PENDING_INBOX", db.spendDao().getTransactionById(UuidV7.parseToBytes(pair2PrimaryId))?.status)
            assertEquals("PENDING_INBOX", db.spendDao().getTransactionById(UuidV7.parseToBytes(pair2SecondaryId))?.status)

            // 7. unmergeTransaction restores merged pair back to PENDING_INBOX
            vm.unmergeTransaction(pair1PrimaryId)
            awaitCondition(description = "pair-merge-1 unmerged back to inbox") {
                db.spendDao().getTransactionById(UuidV7.parseToBytes(pair1PrimaryId))?.status == "PENDING_INBOX" &&
                    db.spendDao().getTransactionById(UuidV7.parseToBytes(pair1SecondaryId))?.status == "PENDING_INBOX" &&
                    vm.uiState.value.reviewPairs.any { it.pairId == "pair-merge-1" }
            }

            assertTrue(recordedCalls.any { it == "POST /api/v1/inbox/$standaloneApproveId/approve" })
            assertTrue(recordedCalls.any { it == "POST /api/v1/inbox/$standaloneDismissId/dismiss" })
            assertTrue(recordedCalls.any { it == "POST /api/v1/inbox/approve-all" })
            assertTrue(recordedCalls.count { it == "POST /api/v1/spend/inbox/approve" } == 2)
            assertTrue(recordedCalls.any { it == "POST /api/v1/inbox/$pair1PrimaryId/unmerge" })
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            apiClient.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun budgetCustomizationPreservesIndependentActiveDaysMaskPerMonth() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val repo = SpendRepository(db = db, localStore = localStore, clockUtcMs = { nowUtc })
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )

            // 2026-12: 5-day Mon-Fri mask (0b0111110 = 62)
            assertEquals("2026-12", vm.uiState.value.selectedMonthKey)
            vm.saveBudgetCustomization(
                budgetMinor = 120_000L,
                activeDaysMask = 0b0111110,
                modeWire = "MONTHLY",
            )
            awaitCondition(description = "2026-12 budget saved") {
                vm.uiState.value.monthlyBudgetMinor == 120_000L && vm.uiState.value.activeDaysMask == 0b0111110
            }

            // Switch to 2026-11: 7-day mask (0b1111111 = 127)
            nowUtc += 5_000L
            vm.selectMonth("2026-11")
            vm.saveBudgetCustomization(
                budgetMinor = 90_000L,
                activeDaysMask = 0b1111111,
                modeWire = "WEEKLY",
            )
            awaitCondition(description = "2026-11 budget saved") {
                vm.uiState.value.selectedMonthKey == "2026-11" &&
                    vm.uiState.value.monthlyBudgetMinor == 90_000L &&
                    vm.uiState.value.activeDaysMask == 0b1111111
            }

            // Switching back to 2026-12 preserves its independent 5-day mask & $1,200 budget
            vm.selectMonth("2026-12")
            assertEquals(120_000L, vm.uiState.value.monthlyBudgetMinor)
            assertEquals(0b0111110, vm.uiState.value.activeDaysMask)

            // Switching back to 2026-11 preserves its independent 7-day mask & $900 budget
            vm.selectMonth("2026-11")
            assertEquals(90_000L, vm.uiState.value.monthlyBudgetMinor)
            assertEquals(0b1111111, vm.uiState.value.activeDaysMask)

            // Verify Room rows remain independent
            val decAlloc = db.spendDao().getBudgetAllocationsForMonth("2026-12").single()
            val novAlloc = db.spendDao().getBudgetAllocationsForMonth("2026-11").single()
            assertEquals(0b0111110, decAlloc.activeDaysMask)
            assertEquals(0b1111111, novAlloc.activeDaysMask)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun nonPunitiveOverrunSupportsLockBudgetVsRaiseToRecommendedAndMonthEndSettlement() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val repo = SpendRepository(db = db, localStore = localStore, clockUtcMs = { nowUtc })
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )

            // Seed previous month (2026-11) with $400 budget & $250 spend so month-end settlement triggers
            repo.saveMonthlyBudget("2026-11", 40_000L, Temporal.ACTIVE_DAYS_MON_FRI, "MONTHLY")
            nowUtc += 1_000L
            repo.logManualExpense("No Frills", 12_500L, "Groceries", logicalDate = "2026-11-10")
            nowUtc += 1_000L
            repo.logManualExpense("No Frills", 12_500L, "Groceries", logicalDate = "2026-11-20")

            // Seed current month (2026-12) with $500 budget
            nowUtc += 1_000L
            vm.saveBudgetCustomization(50_000L, Temporal.ACTIVE_DAYS_MON_FRI, "MONTHLY")
            awaitCondition(description = "dec budget & nov settlement prompt ready") {
                vm.uiState.value.monthlyBudgetMinor == 50_000L &&
                    vm.uiState.value.showMonthEndSettlementPrompt &&
                    vm.uiState.value.previousMonthKey == "2026-11"
            }
            assertEquals(15_000L, vm.uiState.value.previousMonthNetVarianceMinor)

            // Log 6 operating expenses of $100.00 each (= $600.00 > $500.00 budget, each < $150 threshold & < 40%)
            repeat(6) { idx ->
                nowUtc += 1_000L
                repo.logManualExpense(
                    merchantName = "Expense ${idx + 1}",
                    amountMinor = 10_000L,
                    category = "Groceries",
                    logicalDate = "2026-12-14",
                    monthlyBudgetMinor = 50_000L,
                )
            }
            awaitCondition(description = "monthly overrun detected") {
                vm.uiState.value.isOverrun && vm.uiState.value.monthOperatingSpentMinor == 60_000L
            }
            assertEquals(10_000L, vm.uiState.value.overrunMinor)
            assertTrue(vm.uiState.value.recommendedBudgetMinor > vm.uiState.value.monthlyBudgetMinor)
            assertTrue(vm.uiState.value.showOverrunPrompt)

            // 1. Lock Budget -> persists in lockedBudgetMonths, suppresses prompt, logs spend as over-budget
            vm.lockBudgetForMonth()
            assertTrue("2026-12" in prefs.load().lockedBudgetMonths)
            assertTrue(vm.uiState.value.budgetLocked)
            assertFalse(vm.uiState.value.showOverrunPrompt)
            assertTrue(vm.uiState.value.isOverrun)
            assertEquals(0L, vm.uiState.value.safeToSpendMinor)

            // 2. Raise Budget to Recommended -> updates monthlyBudgetMinor and clears overrun + lock
            val targetRecommended = vm.uiState.value.recommendedBudgetMinor
            nowUtc += 1_000L
            vm.raiseBudgetToRecommended()
            awaitCondition(description = "budget raised to recommended and overrun cleared") {
                vm.uiState.value.monthlyBudgetMinor == targetRecommended &&
                    !vm.uiState.value.isOverrun &&
                    !vm.uiState.value.budgetLocked
            }
            assertFalse("2026-12" in prefs.load().lockedBudgetMonths)

            // 3. Settle previous month (2026-11): rollover $50.00, bank $100.00
            nowUtc += 1_000L
            vm.settleMonth(rolloverMinor = 5_000L, bankedMinor = 10_000L)
            awaitCondition(description = "2026-11 settled and rollups persisted") {
                "2026-11" in prefs.load().settledMonths &&
                    vm.uiState.value.bankedSavingsYtdMinor == 10_000L &&
                    !vm.uiState.value.showMonthEndSettlementPrompt
            }
            val rollups = db.pinnedSyncDao().listMonthlyMetricRollups().filter { it.monthKey == "2026-11" }
            assertEquals(10_000L, rollups.first { it.metricKey == SpendRepository.ROLLUP_BANKED_SAVINGS }.valueMinor)
            assertEquals(5_000L, rollups.first { it.metricKey == SpendRepository.ROLLUP_ROLLOVER }.valueMinor)
            assertEquals(1L, rollups.first { it.metricKey == SpendRepository.ROLLUP_MONTH_SETTLED }.valueMinor)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun spendStatsSupportsOnlineEndpointOfflineFallbackWithPinnedRollupsAndIncludeExcludedToggle() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val capturedStatsQueries = mutableListOf<String>()
        val engine = MockEngine { req ->
            when {
                req.method == HttpMethod.Get && req.url.encodedPath == "/api/v1/inbox" -> {
                    respond(wireJson.encodeToString(InboxResponseDto()), HttpStatusCode.OK, jsonHeaders)
                }
                req.method == HttpMethod.Get && req.url.encodedPath == "/api/v1/stats" -> {
                    val month = req.url.parameters["month"] ?: "2026-12"
                    val includeExcluded = req.url.parameters["include_excluded"] == "true"
                    capturedStatsQueries.add("month=$month&include_excluded=$includeExcluded")
                    val displayed = if (includeExcluded) 45_000L else 15_000L
                    respond(
                        content = """{
                            "monthKey": "$month",
                            "includeExcluded": $includeExcluded,
                            "hero": {
                                "initialBudgetMinor": 100000,
                                "currentBudgetMinor": 100000,
                                "operatingSpendMinor": 15000,
                                "excludedSpendMinor": 30000,
                                "displayedSpendMinor": $displayed,
                                "refundCreditMinor": 0,
                                "netRolloverMinor": 85000,
                                "remainingPoolMinor": 85000,
                                "isOverrun": false,
                                "overrunMinor": 0,
                                "recommendedBudgetMinor": 100000,
                                "budgetLocked": false
                            },
                            "dailyPace": [],
                            "categoryBreakdown": [
                                {"category": "Groceries", "totalMinor": $displayed, "txCount": 2, "basisPoints": 10000}
                            ],
                            "topMerchants": [
                                {"merchant": "Loblaws", "totalMinor": $displayed, "visitCount": 2}
                            ],
                            "sixMonthComparison": [
                                {"monthKey": "$month", "budgetMinor": 100000, "operatingSpendMinor": 15000, "excludedSpendMinor": 30000, "displayedSpendMinor": $displayed}
                            ]
                        }""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("""{"error":"unhandled"}""", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val apiClient = createMockApiClient(engine)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()

            // --- Part A: Online Stats + include_excluded toggle ---
            val onlineRepo = SpendRepository(
                db = db,
                localStore = localStore,
                apiClientProvider = { apiClient },
                clockUtcMs = { baseNowUtc },
            )
            val onlineVm = SpendViewModel(
                scope = vmScope,
                repository = onlineRepo,
                preferencesStore = prefs,
                clockUtcMs = { baseNowUtc },
            )
            onlineVm.setTabMode(SpendTabMode.STATS)
            awaitCondition(description = "online stats loaded") {
                onlineVm.uiState.value.statsResult != null && !onlineVm.uiState.value.statsLoading
            }
            assertFalse(onlineVm.uiState.value.statsResult!!.includeExcluded)
            assertEquals(15_000L, onlineVm.uiState.value.statsResult!!.hero.displayedSpendMinor)

            onlineVm.setStatsIncludeExcluded(true)
            awaitCondition(description = "online stats reloaded with include_excluded=true") {
                onlineVm.uiState.value.statsResult?.includeExcluded == true && !onlineVm.uiState.value.statsLoading
            }
            assertEquals(45_000L, onlineVm.uiState.value.statsResult!!.hero.displayedSpendMinor)
            assertTrue(capturedStatsQueries.contains("month=2026-12&include_excluded=true"))

            // --- Part B: Offline Fallback using BudgetEngine + pinned monthly_metric_rollups ---
            var nowUtc = baseNowUtc
            val offlineRepo = SpendRepository(
                db = db,
                localStore = localStore,
                apiClientProvider = { null },
                clockUtcMs = { nowUtc },
            )
            offlineRepo.saveMonthlyBudget("2026-12", 100_000L, Temporal.ACTIVE_DAYS_MON_FRI, "MONTHLY")
            nowUtc += 1_000L
            offlineRepo.logManualExpense("Tim Hortons", 3_500L, "Dining & Coffee", logicalDate = "2026-11-05", monthlyBudgetMinor = 100_000L)
            nowUtc += 1_000L
            offlineRepo.logManualExpense("No Frills", 8_500L, "Groceries", logicalDate = "2026-11-20", monthlyBudgetMinor = 100_000L)
            nowUtc += 1_000L
            offlineRepo.logManualExpense("Metro", 12_000L, "Groceries", logicalDate = "2026-12-14", monthlyBudgetMinor = 100_000L)
            nowUtc += 1_000L
            offlineRepo.logManualExpense("Apple Store", 30_000L, "Shopping", logicalDate = "2026-12-14", monthlyBudgetMinor = 100_000L)

            // Seed pinned monthly_metric_rollups for an older evicted month (2026-07)
            db.pinnedSyncDao().upsertMonthlyMetricRollups(
                listOf(
                    MonthlyMetricRollupEntity("2026-07", SpendRepository.ROLLUP_BUDGET, 80_000L, null, nowUtc),
                    MonthlyMetricRollupEntity("2026-07", SpendRepository.ROLLUP_OPERATING_SPEND, 45_000L, null, nowUtc),
                    MonthlyMetricRollupEntity("2026-07", SpendRepository.ROLLUP_EXCLUDED_SPEND, 20_000L, null, nowUtc),
                ),
            )

            val offlineVm = SpendViewModel(
                scope = vmScope,
                repository = offlineRepo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )
            offlineVm.setTabMode(SpendTabMode.STATS)
            awaitCondition(description = "offline stats computed") {
                offlineVm.uiState.value.statsResult != null &&
                    !offlineVm.uiState.value.statsLoading &&
                    offlineVm.uiState.value.lastMonthCumulativeMinor.isNotEmpty()
            }
            val lastMonthCurve = offlineVm.uiState.value.lastMonthCumulativeMinor
            assertEquals(30, lastMonthCurve.size)
            assertTrue(lastMonthCurve.zipWithNext().all { (a, b) -> a <= b }, "lastMonthCumulativeMinor must be monotonically non-decreasing")
            assertEquals(12_000L, lastMonthCurve.last())
            val offlineExcludedOff = offlineVm.uiState.value.statsResult!!
            assertEquals(12_000L, offlineExcludedOff.hero.operatingSpendMinor)
            assertEquals(30_000L, offlineExcludedOff.hero.excludedSpendMinor)
            assertEquals(12_000L, offlineExcludedOff.hero.displayedSpendMinor)
            val julyOff = offlineExcludedOff.sixMonthComparison.first { it.monthKey == "2026-07" }
            assertEquals(80_000L, julyOff.budgetMinor)
            assertEquals(45_000L, julyOff.displayedSpendMinor)

            // Toggle includeExcluded = true offline -> reflects both current month & historical rollup excluded spend
            offlineVm.setStatsIncludeExcluded(true)
            awaitCondition(description = "offline stats recomputed with includeExcluded=true") {
                offlineVm.uiState.value.statsResult?.includeExcluded == true && !offlineVm.uiState.value.statsLoading
            }
            val offlineExcludedOn = offlineVm.uiState.value.statsResult!!
            assertEquals(42_000L, offlineExcludedOn.hero.displayedSpendMinor)
            val julyOn = offlineExcludedOn.sixMonthComparison.first { it.monthKey == "2026-07" }
            assertEquals(65_000L, julyOn.displayedSpendMinor)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            apiClient.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun roomMigration1To2CreatesRawNotificationOutboxAndEnforcesPayloadSha256Idempotency() = runBlocking {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-mig12-test-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_v1_to_v2.db")
        val preExistingTaskId = UuidV7.generateBytes(baseNowUtc)
        val preExistingTaskHex = preExistingTaskId.joinToString("") { b ->
            (b.toInt() and 0xFF).toString(16).padStart(2, '0')
        }

        // 1. Seed a real SQLite database at exact Room schema v1 (from schemas/1.json)
        val rawConn = BundledSQLiteDriver().open(dbFile.absolutePath)
        try {
            val v1Statements = listOf(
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
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '3a5dc0b524b1a49338d801b8278553fc')",
                "INSERT INTO `tasks` (`id`, `title`, `priority`, `status`, `reschedule_count`, `created_at_utc`, `created_tz_iana`, `created_logical_date`, `version`, `server_seq`, `sync_state`) VALUES (X'$preExistingTaskHex', 'Pre-migration Task', 2, 'open', 0, $baseNowUtc, 'America/Toronto', '2026-12-14', 1, 5, 'synced')",
                "PRAGMA user_version = 1",
            )
            for (sql in v1Statements) {
                rawConn.execSQL(sql)
            }
        } finally {
            rawConn.close()
        }

        // 2. Open with Room 3 using TUDU_MIGRATION_1_2 + TUDU_MIGRATION_2_3
        val migratedDb = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .addMigrations(TUDU_MIGRATION_1_2, TUDU_MIGRATION_2_3)
            .build()
        try {
            // Existing v1 data survives migration
            val preservedTask: TaskEntity? = migratedDb.taskDao().getById(preExistingTaskId)
            assertNotNull(preservedTask)
            assertEquals("Pre-migration Task", preservedTask.title)

            // 3. Verify raw_notification_outbox payload_sha256 idempotency and status transitions
            val dao = migratedDb.rawNotificationOutboxDao()
            val sample = RawNotificationOutboxEntity(
                payloadSha256 = "sha256-cibc-tim-hortons-001",
                packageName = "com.cibc.android.mobi",
                channelId = "alerts",
                title = "CIBC Alert",
                body = "A purchase of $4.75 was made at TIM HORTONS",
                postedAtUtc = baseNowUtc,
                tzIana = Temporal.DEFAULT_TZ_IANA,
                status = "pending",
                attemptCount = 0,
                lastError = null,
                createdAtUtc = baseNowUtc,
            )

            val firstInsert = dao.insertIgnore(sample)
            val duplicateInsert = dao.insertIgnore(sample.copy(body = "Duplicate body with same sha256"))
            assertTrue(firstInsert >= 0L, "First insert should succeed, got $firstInsert")
            assertEquals(-1L, duplicateInsert, "Duplicate payload_sha256 insert must be ignored (-1L)")
            assertEquals(1, dao.listRecent().size)
            assertEquals(1, dao.getPendingBatch().size)

            // Transition: pending -> failed (increments attempt_count and records last_error)
            dao.markFailed(sample.payloadSha256, "HTTP 503 Unavailable")
            val afterFail = dao.listRecent().single()
            assertEquals("failed", afterFail.status)
            assertEquals(1, afterFail.attemptCount)
            assertEquals("HTTP 503 Unavailable", afterFail.lastError)
            assertEquals(1, dao.getPendingBatch().size)

            // Transition: failed -> sent (clears last_error, leaves pending batch)
            dao.markSent(sample.payloadSha256)
            val afterSent = dao.listRecent().single()
            assertEquals("sent", afterSent.status)
            assertNull(afterSent.lastError)
            assertTrue(dao.getPendingBatch().isEmpty())
        } finally {
            migratedDb.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun settingsViewModelPersistsSpendDefaultsAndImportsCibcCsv() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var capturedCsvPayload: String? = null
        val engine = MockEngine { req ->
            when {
                req.method == HttpMethod.Post && req.url.encodedPath == "/api/v1/spend/import/cibc-csv" -> {
                    val body = wireJson.parseToJsonElement((req.body as TextContent).text).jsonObject
                    capturedCsvPayload = body["csv"]?.jsonPrimitive?.content
                    respond(
                        content = """{
                            "matched_count": 2,
                            "created_pending_count": 1,
                            "refund_count": 1,
                            "skipped_rows": 0,
                            "created_ids": []
                        }""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                req.method == HttpMethod.Get && req.url.encodedPath == "/api/v1/inbox" -> {
                    respond(wireJson.encodeToString(InboxResponseDto()), HttpStatusCode.OK, jsonHeaders)
                }
                else -> respond("""{"error":"unhandled"}""", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val apiClient = createMockApiClient(engine)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            val creds = SpendFakeCredentialStore()
            val spendRepo = SpendRepository(
                db = db,
                localStore = localStore,
                apiClientProvider = { apiClient },
                clockUtcMs = { baseNowUtc },
            )
            val sampleCsv = """
                2026-12-10,TIM HORTONS #1234,4.75,
                2026-12-11,AMAZON.CA REFUND,,25.00
            """.trimIndent()
            val csvPicker = FakeCsvFilePickerBridge(Result.success(sampleCsv))

            val settingsVm = SettingsViewModel(
                preferencesStore = prefs,
                tokenStore = creds,
                endpointProvider = creds,
                permissionsBridge = null,
                syncTrigger = null,
                healthClientFactory = { null },
                scope = vmScope,
                spendRepository = spendRepo,
                csvFilePicker = csvPicker,
            )

            // 1. toggleDefaultActiveDay (toggle Sunday on, then verify last-remaining-day guard)
            assertEquals(Temporal.ACTIVE_DAYS_MON_FRI, settingsVm.uiState.value.defaultActiveDaysMask)
            settingsVm.toggleDefaultActiveDay(1 shl 0) // enable Sunday
            assertEquals(Temporal.ACTIVE_DAYS_MON_FRI or 1, settingsVm.uiState.value.defaultActiveDaysMask)
            assertEquals(Temporal.ACTIVE_DAYS_MON_FRI or 1, prefs.load().defaultActiveDaysMask)
            settingsVm.toggleDefaultActiveDay(1 shl 0) // disable Sunday back to Mon-Fri
            assertEquals(Temporal.ACTIVE_DAYS_MON_FRI, settingsVm.uiState.value.defaultActiveDaysMask)

            // 2. setDefaultBudgetMode
            settingsVm.setDefaultBudgetMode("WEEKLY")
            assertEquals("WEEKLY", settingsVm.uiState.value.defaultBudgetModeWire)
            assertEquals("WEEKLY", prefs.load().defaultBudgetModeWire)

            // 3. setLargePurchaseThreshold (reject invalid, accept valid)
            settingsVm.setLargePurchaseThreshold("-50")
            assertEquals(15_000L, prefs.load().largePurchaseThresholdMinor)
            assertNotNull(settingsVm.uiState.value.largePurchaseThresholdStatus)

            settingsVm.setLargePurchaseThreshold("225.50")
            assertEquals("225.50", settingsVm.uiState.value.largePurchaseThresholdInput)
            assertEquals(22_550L, prefs.load().largePurchaseThresholdMinor)

            // 4. addIgnoreKeyword (case-insensitive dedup) & removeIgnoreKeyword
            settingsVm.addIgnoreKeyword("E-TRANSFER")
            settingsVm.addIgnoreKeyword("e-transfer")
            settingsVm.addIgnoreKeyword("PREAUTH")
            assertEquals(listOf("E-TRANSFER", "PREAUTH"), settingsVm.uiState.value.ignoreKeywords)
            assertEquals(listOf("E-TRANSFER", "PREAUTH"), prefs.load().ignoreKeywords)

            settingsVm.removeIgnoreKeyword("E-TRANSFER")
            assertEquals(listOf("PREAUTH"), settingsVm.uiState.value.ignoreKeywords)
            assertEquals(listOf("PREAUTH"), prefs.load().ignoreKeywords)

            // 5. addPaymentInstrument & removePaymentInstrument
            settingsVm.addPaymentInstrument("CIBC Dividend Visa", "4242", "CREDIT_CARD")
            settingsVm.addPaymentInstrument("CIBC Chequing Debit", "9876", "DEBIT_INTERAC")
            assertEquals(2, settingsVm.uiState.value.paymentInstruments.size)
            val visa = settingsVm.uiState.value.paymentInstruments.first { it.last4 == "4242" }
            assertEquals("CREDIT_CARD", visa.kind)
            assertTrue(prefs.load().paymentInstrumentsJson.contains("CIBC Dividend Visa"))

            settingsVm.removePaymentInstrument(visa.id)
            assertEquals(1, settingsVm.uiState.value.paymentInstruments.size)
            assertEquals("9876", settingsVm.uiState.value.paymentInstruments.single().last4)

            // 6. importCibcCsv via CsvFilePickerBridge + MockEngine /api/v1/spend/import/cibc-csv
            settingsVm.importCibcCsv()
            awaitCondition(description = "CIBC CSV import completes") {
                !settingsVm.uiState.value.csvImportInProgress &&
                    settingsVm.uiState.value.csvImportStatus == "Imported: 2 matched, 1 pending, 1 refunds"
            }
            assertEquals(1, csvPicker.pickCount)
            assertEquals(sampleCsv, capturedCsvPayload)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            apiClient.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun phase5SpendSettingsRoundTripRolloverRulesRoundUpThresholdDedupAndExports() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val exportedFiles = mutableListOf<Triple<String, String, String>>()
        val fakeExportBridge = object : WorkspaceSnapshotBridge {
            override suspend fun exportFile(
                suggestedFileName: String,
                mimeType: String,
                content: String,
            ): Result<String> {
                exportedFiles.add(Triple(suggestedFileName, mimeType, content))
                return Result.success("Saved $suggestedFileName")
            }
        }
        val thresholdAlerts = mutableListOf<String>()
        val weeklyDigestSchedules = mutableListOf<Boolean>()
        val fakeAlertsBridge = object : SpendAlertsBridge {
            override fun notifyAllowanceThresholdIfNeeded(
                logicalDate: String,
                thresholdPct: Int,
                percentUsed: Int,
                spentFormatted: String,
                allowanceFormatted: String,
            ): Boolean {
                thresholdAlerts.add("$logicalDate|$thresholdPct|$percentUsed|$spentFormatted|$allowanceFormatted")
                return true
            }

            override fun scheduleWeeklySpendDigest(enabled: Boolean) {
                weeklyDigestSchedules.add(enabled)
            }
        }
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val spendRepo = SpendRepository(db = db, localStore = localStore, clockUtcMs = { nowUtc })
            val userSettingsRepo = UserSettingsRepository(
                db = db,
                localStore = localStore,
                preferencesStore = prefs,
            )
            val vm = SpendViewModel(
                scope = vmScope,
                repository = spendRepo,
                preferencesStore = prefs,
                userSettingsRepository = userSettingsRepo,
                workspaceSnapshotBridge = fakeExportBridge,
                spendAlertsBridge = fakeAlertsBridge,
                clockUtcMs = { nowUtc },
            )

            // 1. Open & save Spend Settings (USD, $550 cap, $50 rollover ceiling, RESET_AT_CUTOFF, round-up ON, 80% threshold, weekly digest ON)
            vm.openSpendSettings()
            assertTrue(vm.uiState.value.isSpendSettingsOpen)

            val savedConfig = SpendSettingsConfig(
                primaryCurrency = CurrencyCode.USD.code,
                dailyAllowanceMinor = 2_500L,
                monthlyCapMinor = 55_000L,
                activeDaysMask = Temporal.ACTIVE_DAYS_MON_FRI,
                rolloverEnabled = true,
                rolloverCeilingMinor = 5_000L,
                overspendHandling = OverspendHandling.RESET_AT_CUTOFF.wireValue,
                autoDetectCardHolds = true,
                requirePendingApproval = true,
                holdAutoReleaseHours = 48,
                autoTagByMerchant = true,
                roundUpSpareChange = true,
                allowanceThresholdPct = 80,
                weeklySpendDigest = true,
            )
            vm.saveSpendSettings(savedConfig)
            awaitCondition(description = "spend settings saved & observed") {
                !vm.uiState.value.isSpendSettingsOpen &&
                    vm.uiState.value.primaryCurrency == CurrencyCode.USD &&
                    vm.uiState.value.monthlyBudgetMinor == 55_000L &&
                    vm.uiState.value.spendSettings.rolloverCeilingMinor == 5_000L &&
                    vm.uiState.value.spendSettings.roundUpSpareChange
            }
            assertEquals(listOf(true), weeklyDigestSchedules)
            // Rollover ceiling ($50.00 = 5_000L) caps accumulated prior rollover on Dec 14
            assertTrue(vm.uiState.value.priorRolloverMinor <= 5_000L)
            // Persisted into user_settings table & sync_outbox
            val persistedDoc = userSettingsRepo.getSettings()
            assertEquals("USD", persistedDoc.spendSettings.primaryCurrency)
            assertEquals(5_000L, persistedDoc.spendSettings.rolloverCeilingMinor)
            assertEquals(OverspendHandling.RESET_AT_CUTOFF.wireValue, persistedDoc.spendSettings.overspendHandling)

            // 2. Log expenses to trigger virtual round-up + threshold alert (>= 80%) and verify dedup (fires once per logical day)
            // Base daily ~$23.91 + capped $50.00 rollover = ~$73.91 effective allowance. Spend $65.40 (~88%) -> triggers 80% alert.
            nowUtc += 1_000L
            vm.logQuickExpense(
                merchantName = "Cafe, \"North\"",
                amountMinor = 6_540L,
                category = "Dining & Coffee",
                notes = "Team lunch, patio",
                currencyCode = "USD",
                source = "CIBC",
            )
            awaitCondition(description = "threshold alert fires once and virtual round-up computes") {
                thresholdAlerts.size == 1 && vm.uiState.value.virtualRoundUpMinor == 60L
            }
            // Second expense on same logical day ($4.50 -> +50c round-up = 110c) MUST NOT fire a duplicate alert
            nowUtc += 1_000L
            vm.logQuickExpense(
                merchantName = "Tim Hortons",
                amountMinor = 450L,
                category = "Dining & Coffee",
                currencyCode = "USD",
                source = "WALLET",
            )
            awaitCondition(description = "second expense updates round-up without duplicate threshold alert") {
                vm.uiState.value.virtualRoundUpMinor == 110L
            }
            assertEquals(1, thresholdAlerts.size)

            // 3. Exclude toggle on D1 SpendComposerDraft + logQuickExpense(isExcludedLarge = true)
            val draft = SpendComposerDraft(
                merchantInput = "Electronics",
                amountInput = "12.00",
                currencyCode = "USD",
                excludeFromBudget = true,
            )
            assertTrue(draft.canSubmit)
            assertEquals(1_200L, draft.parsedMinor)
            nowUtc += 1_000L
            vm.logQuickExpense(
                merchantName = draft.merchantInput,
                amountMinor = draft.parsedMinor!!,
                category = "Shopping",
                isExcludedLarge = draft.excludeFromBudget,
                currencyCode = draft.currencyCode,
            )
            awaitCondition(description = "manually excluded expense lands in excluded drawer") {
                vm.uiState.value.excludedLargeItems.any { it.merchantName == "Electronics" }
            }

            // 4. CSV & JSON exports preserve RFC-4180 escaping & exact integer minor units
            vm.exportLedgerCsv()
            vm.exportLedgerJson()
            awaitCondition(description = "CSV and JSON exports complete") {
                exportedFiles.size == 2
            }
            val csvExport = exportedFiles.first { it.second == "text/csv" }
            assertTrue(csvExport.first.endsWith(".csv"))
            assertTrue(csvExport.third.contains("id,logical_date,occurred_at_utc,merchant,category,source"))
            assertTrue(csvExport.third.contains("\"Cafe, \"\"North\"\"\""))
            assertTrue(csvExport.third.contains(",6540,USD,"))

            val jsonExport = exportedFiles.first { it.second == "application/json" }
            assertTrue(jsonExport.first.endsWith(".json"))
            val parsedJson = wireJson.parseToJsonElement(jsonExport.third).jsonObject
            assertEquals("USD", parsedJson["primary_currency"]?.jsonPrimitive?.content)
            assertEquals(3, parsedJson["transactions"]?.jsonArray?.size)

            // 5. Switch sub-tab to PENDING
            vm.setTabMode(SpendSubTab.PENDING)
            assertEquals(SpendSubTab.PENDING, vm.uiState.value.tabMode)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun phase5ResetRolloverAndLedgerSupportsLocalOnlyVsSyncedServerReset() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var serverResetCalls = 0
        val engine = MockEngine { req ->
            when {
                req.method == HttpMethod.Get && req.url.encodedPath == "/api/v1/inbox" -> {
                    respond(wireJson.encodeToString(InboxResponseDto()), HttpStatusCode.OK, jsonHeaders)
                }
                req.method == HttpMethod.Post && req.url.encodedPath == "/api/v1/spend/reset" -> {
                    serverResetCalls += 1
                    respond(
                        content = """{"ok":true,"cleared_transactions":1,"cleared_splits":0,"cleared_checkpoints":0,"cleared_rollups":0}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> respond("""{"error":"unhandled ${req.url.encodedPath}"}""", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val apiClient = createMockApiClient(engine)
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val repo = SpendRepository(
                db = db,
                localStore = localStore,
                apiClientProvider = { apiClient },
                clockUtcMs = { nowUtc },
            )
            val vm = SpendViewModel(
                scope = vmScope,
                repository = repo,
                preferencesStore = prefs,
                clockUtcMs = { nowUtc },
            )

            // Seed local transaction
            vm.logQuickExpense("Local Coffee", 500L, "Dining & Coffee")
            awaitCondition(description = "first tx persisted") {
                db.spendDao().countTransactions() == 1
            }
            val outboxBeforeLocalReset = db.syncOutboxDao().countPending()

            // 1. Local-only reset: clears local Room transactions without calling labserver or adding outbox deletes
            vm.resetRolloverAndLedger(syncToServer = false)
            awaitCondition(description = "local-only reset clears transactions") {
                db.spendDao().countTransactions() == 0 && vm.uiState.value.dailyGroups.isEmpty()
            }
            assertEquals(0, serverResetCalls)
            assertEquals(outboxBeforeLocalReset, db.syncOutboxDao().countPending())

            // 2. Seed another transaction & run synced reset -> calls POST /api/v1/spend/reset and clears local Room
            nowUtc += 1_000L
            vm.logQuickExpense("Synced Coffee", 600L, "Dining & Coffee")
            awaitCondition(description = "second tx persisted") {
                db.spendDao().countTransactions() == 1
            }
            vm.resetRolloverAndLedger(syncToServer = true)
            awaitCondition(description = "synced reset calls server and clears local transactions") {
                serverResetCalls == 1 && db.spendDao().countTransactions() == 0
            }
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            apiClient.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun immediateSpendSettingsUpdatesPreserveCustomBudgetSerializeRapidTogglesAndSyncBudgetMode() = runBlocking {
        val (db, dir) = openTempDatabase()
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val digestSchedules = mutableListOf<Boolean>()
        val fakeAlertsBridge = object : SpendAlertsBridge {
            override fun scheduleWeeklySpendDigest(enabled: Boolean) {
                digestSchedules.add(enabled)
            }
        }
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "jvm-test")
            val prefs = InMemoryPreferencesStore()
            var nowUtc = baseNowUtc
            val spendRepo = SpendRepository(db = db, localStore = localStore, clockUtcMs = { nowUtc })
            val userSettingsRepo = UserSettingsRepository(db = db, localStore = localStore, preferencesStore = prefs)
            val vm = SpendViewModel(
                scope = vmScope,
                repository = spendRepo,
                preferencesStore = prefs,
                userSettingsRepository = userSettingsRepo,
                spendAlertsBridge = fakeAlertsBridge,
                clockUtcMs = { nowUtc },
            )

            // Seed a configured monthly cap ($500) then customize this month's allocation to $650
            vm.updateSpendSettings { it.copy(monthlyCapMinor = 50_000L) }
            awaitCondition(description = "monthly cap synced") {
                vm.uiState.value.monthlyBudgetMinor == 50_000L &&
                    userSettingsRepo.getSettings().spendSettings.monthlyCapMinor == 50_000L
            }
            vm.saveBudgetCustomization(65_000L, Temporal.ACTIVE_DAYS_MON_FRI, "WEEKLY")
            awaitCondition(description = "custom budget & WEEKLY mode synced") {
                vm.uiState.value.monthlyBudgetMinor == 65_000L &&
                    userSettingsRepo.getSettings().preferences.defaultBudgetModeWire == "WEEKLY"
            }

            // Fire rapid consecutive unrelated toggles -> neither toggle is lost and custom $650 budget stays intact!
            nowUtc += 1_000L
            vm.updateSpendSettings { it.copy(roundUpSpareChange = true) }
            vm.updateSpendSettings { it.copy(autoTagByMerchant = false) }
            vm.updateSpendSettings { it.copy(weeklySpendDigest = true) }

            awaitCondition(description = "all 3 rapid toggles persisted cleanly") {
                val persisted = userSettingsRepo.getSettings().spendSettings
                persisted.roundUpSpareChange &&
                    !persisted.autoTagByMerchant &&
                    persisted.weeklySpendDigest
            }
            assertEquals(65_000L, vm.uiState.value.monthlyBudgetMinor)
            assertEquals(listOf(true), digestSchedules)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }
}
