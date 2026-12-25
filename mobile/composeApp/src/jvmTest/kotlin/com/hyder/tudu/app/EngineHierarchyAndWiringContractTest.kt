package com.hyder.tudu.app

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.hyder.tudu.data.local.BudgetAllocationEntity
import com.hyder.tudu.data.local.FocusPauseEntity
import com.hyder.tudu.data.local.IncrementalVacuumDriver
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.SyncOutboxEntity
import com.hyder.tudu.data.local.TransactionEntity
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.data.local.UserMerchantRuleEntity
import com.hyder.tudu.feature.menu.MenuViewModel
import com.hyder.tudu.shared.AppUpdateBridge
import com.hyder.tudu.shared.AppUpdateInstallResult
import com.hyder.tudu.shared.LatestReleaseInfo
import com.hyder.tudu.shared.ReleaseChangelogEntry
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.UuidV7
import com.hyder.tudu.shared.sync.ChangelogRowDto
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Behavioral wiring & engine contract tests verifying critical production invariants:
 * - In-app updater caches verified APK across cancelled installs and switches CTA to "Install"
 *   without re-downloading.
 * - Poisoned sync_outbox mutations transition to `dead_letter` after 5 attempts instead of
 *   causing a permanent head-of-line sync freeze.
 * - Room entities compare all fields in equals() so Flow distinctUntilChanged never drops updates.
 * - Pull sync prefers authoritative changelog server_seq and guards sparse user_settings tombstones.
 *
 * Add new wiring invariants here whenever implementing a new screen, modal, or sync contract.
 * See `docs/ENGINE_HIERARCHY_AND_TESTING.md`.
 */
class EngineHierarchyAndWiringContractTest {

    private class FakeCreds(
        private var url: String = "https://tudu.example.ts.net:10000",
        private var token: String = "test-bearer-token",
    ) : SecureTokenStore, MutableServerEndpointProvider {
        override fun getApiToken(): String? = token.takeIf { it.isNotBlank() }
        override fun setApiToken(token: String) { this.token = token }
        override fun clearApiToken() { this.token = "" }
        override fun getBaseUrl(): String? = url.takeIf { it.isNotBlank() }
        override fun setBaseUrl(url: String) { this.url = url }
    }

    private class FakeCachingUpdateBridge : AppUpdateBridge {
        override val canSelfUpdate: Boolean = true
        var cachedSha256: String? = null
        var downloadCalls: Int = 0
        var installCachedCalls: Int = 0

        override suspend fun isUpdateDownloaded(expectedSha256: String?): Boolean =
            cachedSha256 != null && (expectedSha256.isNullOrBlank() || cachedSha256 == expectedSha256)

        override suspend fun installDownloadedApk(expectedSha256: String?): AppUpdateInstallResult {
            installCachedCalls += 1
            return if (isUpdateDownloaded(expectedSha256)) {
                AppUpdateInstallResult.InstallerLaunched
            } else {
                AppUpdateInstallResult.Failed("Missing cached APK")
            }
        }

        override suspend fun downloadAndInstall(
            apkUrl: String,
            bearerToken: String,
            expectedSha256: String?,
            onProgress: (Float) -> Unit,
        ): AppUpdateInstallResult {
            downloadCalls += 1
            onProgress(0.5f)
            onProgress(1f)
            cachedSha256 = expectedSha256 ?: "cached"
            return AppUpdateInstallResult.InstallerLaunched
        }
    }

    private fun openTempDb(): Pair<TuduDatabase, File> {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-contract-test-${System.nanoTime()}")
        dir.mkdirs()
        val db = Room.databaseBuilder<TuduDatabase>(name = File(dir, "tudu.db").absolutePath)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        return db to dir
    }

    @Test
    fun updaterSwitchesToInstallAndSkipsRedownloadAfterCancelledInstaller() = runBlocking {
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val creds = FakeCreds()
        val bridge = FakeCachingUpdateBridge()
        val releasePayload = LatestReleaseInfo(
            available = true,
            version = "99.0.0",
            tag = "v99.0.0",
            sha256 = "abc123sha256",
            sizeBytes = 1024L,
            publishedAt = "2026-12-25T06:00:00Z",
            notes = "• Cached APK install flow",
            changelogs = listOf(
                ReleaseChangelogEntry(
                    version = "99.0.0",
                    date = "2026-12-25",
                    title = "Latest release",
                    changes = listOf("Cached APK install flow"),
                ),
            ),
        )
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val healthClientFactory = {
            val engine = MockEngine { req ->
                when (req.url.encodedPath) {
                    "/api/v1/app/latest-release" -> respond(
                        content = json.encodeToString(releasePayload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                    else -> respond(
                        content = """{"ok":true,"version":"99.0.0"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            }
            TuduSyncApiClient(endpointProvider = creds, tokenStore = creds, engine = engine)
        }

        try {
            val vm = MenuViewModel(
                userSettingsRepository = null,
                preferencesStore = InMemoryPreferencesStore(),
                tokenStore = creds,
                endpointProvider = creds,
                permissionsBridge = null,
                syncTrigger = null,
                healthClientFactory = healthClientFactory,
                scope = vmScope,
                appUpdateBridge = bridge,
            )

            vm.checkForUpdates(manual = true)
            repeat(50) {
                if (vm.uiState.value.availableUpdate != null) return@repeat
                delay(20)
            }
            assertEquals("99.0.0", vm.uiState.value.availableUpdate?.version)
            assertFalse(vm.uiState.value.isUpdateDownloaded)
            assertEquals(1, vm.uiState.value.changelogs.size)

            // First tap: downloads APK and launches installer; marks isUpdateDownloaded = true
            vm.installAvailableUpdate(bridge)
            repeat(50) {
                if (vm.uiState.value.isUpdateDownloaded && vm.uiState.value.updateDownloadProgress == null) return@repeat
                delay(20)
            }
            assertEquals(1, bridge.downloadCalls)
            assertEquals(0, bridge.installCachedCalls)
            assertTrue(vm.uiState.value.isUpdateDownloaded)

            // User cancels Android Package Installer and taps "Install" again -> NO re-download!
            vm.installAvailableUpdate(bridge)
            repeat(50) {
                if (bridge.installCachedCalls == 1) return@repeat
                delay(20)
            }
            assertEquals(1, bridge.downloadCalls, "Cached verified APK must never be re-downloaded")
            assertEquals(1, bridge.installCachedCalls, "Second tap must directly invoke installDownloadedApk")
            assertTrue(vm.uiState.value.isUpdateDownloaded)
        } finally {
            withContext(NonCancellable) { vmScope.coroutineContext[Job]?.cancelAndJoin() }
        }
    }

    @Test
    fun poisonedOutboxMutationMovesToDeadLetterAfterRetryCapAndUnblocksQueue() = runBlocking {
        val (db, dir) = openTempDb()
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "test-client")
            val badMutId = UuidV7.generateBytes(1_797_300_000_000L)
            val entityId = UuidV7.generateBytes(1_797_300_000_001L)
            val badMutIdStr = UuidV7.formatBytes(badMutId)
            db.syncOutboxDao().enqueue(
                SyncOutboxEntity(
                    mutationId = badMutId,
                    entityType = "task",
                    entityId = entityId,
                    op = "upsert",
                    occurredAtUtc = 1_797_300_000_000L,
                    logicalDate = "2026-12-25",
                    payloadJson = """{"title":"Bad"}""",
                    status = "pending",
                    createdAtUtc = 1_797_300_000_000L,
                ),
            )

            repeat(4) {
                localStore.markOutboxFailed(listOf(badMutIdStr), "HTTP 400 validation failed")
                assertEquals(1, db.syncOutboxDao().countPending())
            }
            // 5th failure transitions row to dead_letter so pending queue is unblocked
            localStore.markOutboxFailed(listOf(badMutIdStr), "HTTP 400 validation failed")
            assertEquals(0, db.syncOutboxDao().countPending())
            assertEquals(1, db.syncOutboxDao().countDeadLetter())

            // Resetting dead-letter on Force Resync restores it cleanly
            assertEquals(1, localStore.resetDeadLetterOutbox())
            assertEquals(1, db.syncOutboxDao().countPending())
            assertEquals(0, db.syncOutboxDao().countDeadLetter())
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun roomEntitiesCompareAllFieldsInEqualsSoFlowUpdatesAreNeverDropped() {
        val id = UuidV7.generateBytes(1_797_300_000_010L)
        val segId = UuidV7.generateBytes(1_797_300_000_011L)

        val rule1 = UserMerchantRuleEntity(id = id, normalizedMerchant = "COSTCO", coreCategory = "Groceries", updatedAtUtc = 1L)
        val rule2 = rule1.copy(coreCategory = "Shopping", updatedAtUtc = 2L)
        assertNotEquals(rule1, rule2)

        val tx1 = TransactionEntity(
            id = id,
            amountMinor = 1500L,
            homeAmountMinor = 1500L,
            status = "PENDING_INBOX",
            occurredAtUtc = 100L,
            tzIana = "America/Toronto",
            logicalDate = "2026-12-25",
        )
        val tx2 = tx1.copy(status = "APPROVED", notes = "Lunch")
        assertNotEquals(tx1, tx2)

        val alloc1 = BudgetAllocationEntity(
            id = id,
            envelopeId = segId,
            monthKey = "2026-12",
            startDate = "2026-12-01",
            endDate = "2026-12-31",
            initialAssignedMinor = 50_000L,
            currentAssignedMinor = 50_000L,
        )
        val alloc2 = alloc1.copy(currentAssignedMinor = 75_000L)
        assertNotEquals(alloc1, alloc2)

        val pause1 = FocusPauseEntity(id = id, segmentId = segId, pausedAtUtc = 10L, resumedAtUtc = null, logicalDate = "2026-12-25")
        val pause2 = pause1.copy(resumedAtUtc = 20L)
        assertNotEquals(pause1, pause2)
    }

    @Test
    fun pullSyncPrefersAuthoritativeServerSeqAndGuardsSparseUserSettingsTombstone() = runBlocking {
        val (db, dir) = openTempDb()
        try {
            val localStore = RoomSyncLocalStore(db, defaultClientId = "test-client")
            val txId = UuidV7.generate(1_797_300_000_050L)

            // Seed valid user settings first
            localStore.applyPulledChanges(
                changes = listOf(
                    ChangelogRowDto(
                        serverSeq = 10L,
                        entityType = "user_settings",
                        entityId = "default",
                        op = "upsert",
                        version = 1,
                        payload = JsonObject(
                            mapOf(
                                "id" to JsonPrimitive("default"),
                                "profile_json" to JsonPrimitive("""{"display_name":"Hyder"}"""),
                                "preferences_json" to JsonPrimitive("""{}"""),
                                "spend_settings_json" to JsonPrimitive("""{}"""),
                                "app_settings_json" to JsonPrimitive("""{}"""),
                                "server_seq" to JsonPrimitive(0L),
                            ),
                        ),
                    ),
                    ChangelogRowDto(
                        serverSeq = 42L,
                        entityType = "transaction",
                        entityId = txId,
                        op = "upsert",
                        version = 2,
                        payload = JsonObject(
                            mapOf(
                                "id" to JsonPrimitive(txId),
                                "amount_minor" to JsonPrimitive(1250L),
                                "home_amount_minor" to JsonPrimitive(1250L),
                                "status" to JsonPrimitive("APPROVED"),
                                "occurred_at_utc" to JsonPrimitive(2000L),
                                "tz_iana" to JsonPrimitive("America/Toronto"),
                                "logical_date" to JsonPrimitive("2026-12-25"),
                                "server_seq" to JsonPrimitive(0L), // stale payload seq
                            ),
                        ),
                    ),
                ),
                newCursor = 42L,
            )

            val savedTx = db.spendDao().getTransactionById(UuidV7.parseToBytes(txId))
            assertEquals(42L, savedTx?.serverSeq, "Authoritative changelog serverSeq must win over stale payload server_seq")

            // Sparse delete tombstone must NOT wipe local user_settings with empty JSON
            localStore.applyPulledChanges(
                changes = listOf(
                    ChangelogRowDto(
                        serverSeq = 43L,
                        entityType = "user_settings",
                        entityId = "default",
                        op = "delete",
                        version = 2,
                        payload = JsonObject(
                            mapOf(
                                "id" to JsonPrimitive("default"),
                                "deleted_at_utc" to JsonPrimitive(3000L),
                            ),
                        ),
                    ),
                ),
                newCursor = 43L,
            )
            val savedSettings = db.userSettingsDao().getById("default")
            assertTrue(savedSettings?.profileJson?.contains("Hyder") == true)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
