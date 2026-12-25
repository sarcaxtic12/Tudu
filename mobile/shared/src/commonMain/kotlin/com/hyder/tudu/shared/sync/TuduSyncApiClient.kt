package com.hyder.tudu.shared.sync

import com.hyder.tudu.shared.FanSpeedRequestDto
import com.hyder.tudu.shared.LatestReleaseInfo
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.ServerConfirmationRequestDto
import com.hyder.tudu.shared.ServerControlActionResponse
import com.hyder.tudu.shared.ServerHealthReport
import com.hyder.tudu.shared.ServiceControlRequestDto
import com.hyder.tudu.shared.Temporal
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

class SyncAuthException(message: String) : Exception(message)

class SyncCursorExpiredException(
    val minAvailableSeq: Long,
    message: String = "Sync cursor expired (min_available_seq=$minAvailableSeq); bootstrap required",
) : Exception(message)

class SyncHttpException(val statusCode: Int, message: String) : Exception(message)

enum class ArchiveDomain(val pathSegment: String) {
    TASKS("tasks"),
    FOCUS_SEGMENTS("focus_segments"),
    TRANSACTIONS("transactions"),
}

interface ServerEndpointProvider {
    fun getBaseUrl(): String?
}

interface MutableServerEndpointProvider : ServerEndpointProvider {
    fun setBaseUrl(url: String)
}

/**
 * Ktor HTTP client targeting the configurable Tailscale Funnel :10000 Tudu API
 * with fail-closed Bearer token authentication from [SecureTokenStore].
 */
class TuduSyncApiClient(
    private val endpointProvider: ServerEndpointProvider,
    private val tokenStore: SecureTokenStore,
    engine: HttpClientEngine? = null,
) {
    constructor(
        endpointProvider: ServerEndpointProvider,
        tokenStore: SecureTokenStore,
    ) : this(endpointProvider, tokenStore, null)
    private val jsonFormat = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client: HttpClient = if (engine != null) {
        HttpClient(engine) {
            install(ContentNegotiation) { json(jsonFormat) }
        }
    } else {
        HttpClient {
            install(ContentNegotiation) { json(jsonFormat) }
        }
    }

    suspend fun health(): HealthResponseDto {
        val base = requireBaseUrl()
        val response = client.get("$base/api/health")
        checkStatus(response)
        return response.body()
    }

    suspend fun push(request: SyncPushRequestDto): SyncPushResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/sync/push") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun pull(
        cursor: Long,
        floorDate: String,
        limit: Int = 200,
    ): SyncPullResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/sync/pull") {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("cursor", cursor)
            parameter("floor_date", floorDate)
            parameter("limit", limit.coerceIn(1, 500))
        }
        if (response.status == HttpStatusCode.Gone) {
            val bodyText = runCatching { response.bodyAsText() }.getOrNull().orEmpty()
            val minSeq = Regex(""""min_available_seq"\s*:\s*(\d+)""")
                .find(bodyText)
                ?.groupValues
                ?.getOrNull(1)
                ?.toLongOrNull()
                ?: 0L
            throw SyncCursorExpiredException(minAvailableSeq = minSeq)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun bootstrap(
        clientId: String,
        floorDate: String,
    ): SyncBootstrapResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/sync/bootstrap") {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("client_id", clientId)
            parameter("floor_date", floorDate)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun getArchivePage(
        domain: ArchiveDomain,
        cursorDate: String? = null,
        cursorId: String? = null,
        limit: Int = 50,
    ): ArchivePageResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/archive/${domain.pathSegment}") {
            header(HttpHeaders.Authorization, "Bearer $token")
            if (cursorDate != null) parameter("cursor_date", cursorDate)
            if (cursorId != null) parameter("cursor_id", cursorId)
            parameter("limit", limit.coerceIn(1, 200))
        }
        checkStatus(response)
        return response.body()
    }

    // --- Phase 4 Spend API Endpoints ---

    suspend fun ingestNotification(
        request: IngestNotificationRequestDto,
    ): IngestNotificationResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/notifications/ingest") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun fetchRawNotificationLog(
        limit: Int = 50,
        beforePostedAtUtc: Long? = null,
        filterStatus: String? = null,
        source: String? = null,
    ): RawNotificationLogResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/notifications/raw-log") {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("limit", limit.coerceIn(1, 200))
            if (beforePostedAtUtc != null) parameter("before_posted_at_utc", beforePostedAtUtc)
            if (!filterStatus.isNullOrBlank()) parameter("filter_status", filterStatus)
            if (!source.isNullOrBlank()) parameter("source", source)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun fetchInbox(): InboxResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/inbox") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun approveAllInbox(): ApproveAllInboxResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/inbox/approve-all") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun approveInboxTransaction(
        transactionId: String,
        request: ApproveInboxTransactionRequestDto = ApproveInboxTransactionRequestDto(),
    ): SingleTransactionResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val encodedId = transactionId.encodeURLPathPart()
        val response = client.post("$base/api/v1/inbox/$encodedId/approve") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun dismissInboxTransaction(
        transactionId: String,
        reason: String? = null,
    ): SingleTransactionResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val encodedId = transactionId.encodeURLPathPart()
        val response = client.post("$base/api/v1/inbox/$encodedId/dismiss") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(DismissInboxTransactionRequestDto(reason = reason))
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun unmergeInboxTransaction(
        idOrPairId: String,
    ): InboxPairResolutionResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val encodedId = idOrPairId.encodeURLPathPart()
        val response = client.post("$base/api/v1/inbox/$encodedId/unmerge") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun resolveInboxPair(
        pairId: String,
        pairAction: String, // "merge" | "keep_both" | "dismiss"
    ): InboxPairResolutionResponseDto {
        require(pairAction in setOf("merge", "keep_both", "dismiss")) {
            "pairAction must be one of merge, keep_both, dismiss; got '$pairAction'"
        }
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/spend/inbox/approve") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(ResolveInboxPairRequestDto(pairId = pairId, pairAction = pairAction))
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun getTransactionSplits(
        transactionId: String,
    ): TransactionSplitsResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val encodedId = transactionId.encodeURLPathPart()
        val response = client.get("$base/api/v1/transactions/$encodedId/splits") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun putTransactionSplits(
        transactionId: String,
        splits: List<SplitItemInputDto>,
    ): TransactionSplitsResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val encodedId = transactionId.encodeURLPathPart()
        val response = client.put("$base/api/v1/transactions/$encodedId/splits") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(PutTransactionSplitsRequestDto(splits = splits))
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun importCibcCsv(
        csv: String,
        tzIana: String = Temporal.DEFAULT_TZ_IANA,
    ): CibcCsvImportResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/spend/import/cibc-csv") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(CibcCsvImportRequestDto(csv = csv, tzIana = tzIana))
        }
        checkStatus(response)
        return response.body()
    }

    suspend fun fetchMonthlyStats(
        month: String? = null,
        includeExcluded: Boolean = false,
    ): SpendStatsResponseDto {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/stats") {
            header(HttpHeaders.Authorization, "Bearer $token")
            if (!month.isNullOrBlank()) parameter("month", month)
            parameter("include_excluded", includeExcluded.toString())
        }
        checkStatus(response)
        return response.body()
    }

    // --- Phase 2B Admin, Workspace Snapshot & Spend Reset Endpoints ---

    suspend fun triggerServerBackup(): Result<ServerBackupResult> = runApiResult {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/admin/backup") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
        }
        checkStatus(response)
        response.body()
    }

    suspend fun exportWorkspaceSnapshot(): Result<String> = runApiResult {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/workspace/export") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        checkStatus(response)
        response.bodyAsText()
    }

    suspend fun importWorkspaceSnapshot(snapshotJson: String): Result<WorkspaceImportResult> = runApiResult {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/workspace/import") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(snapshotJson)
        }
        checkStatus(response)
        response.body()
    }

    suspend fun resetSpendLedger(): Result<SpendResetResult> = runApiResult {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/spend/reset") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(SpendResetRequestDto(confirm = true))
        }
        checkStatus(response)
        response.body()
    }

    // --- Admin Server Controls Endpoints ---

    suspend fun fetchServerHealth(): ServerHealthReport {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.get("$base/api/v1/admin/server/health") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        checkStatusWithErrorBody(response)
        return response.body()
    }

    suspend fun setFanSpeed(level: String): ServerControlActionResponse {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/admin/server/fan") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(FanSpeedRequestDto(level = level))
        }
        checkStatusWithErrorBody(response)
        return response.body()
    }

    suspend fun controlService(unit: String, action: String): ServerControlActionResponse {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/admin/server/service") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(ServiceControlRequestDto(unit = unit, action = action))
        }
        checkStatusWithErrorBody(response)
        return response.body()
    }

    suspend fun restartTudu(confirmation: String): ServerControlActionResponse {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/admin/server/restart-tudu") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(ServerConfirmationRequestDto(confirmation = confirmation))
        }
        checkStatusWithErrorBody(response)
        return response.body()
    }

    suspend fun rebootServer(confirmation: String): ServerControlActionResponse {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/admin/server/reboot") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(ServerConfirmationRequestDto(confirmation = confirmation))
        }
        checkStatusWithErrorBody(response)
        return response.body()
    }

    suspend fun shutdownServer(confirmation: String): ServerControlActionResponse {
        val base = requireBaseUrl()
        val token = requireToken()
        val response = client.post("$base/api/v1/admin/server/shutdown") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(ServerConfirmationRequestDto(confirmation = confirmation))
        }
        checkStatusWithErrorBody(response)
        return response.body()
    }

    // --- In-App Update Endpoints ---

    suspend fun fetchLatestRelease(): LatestReleaseInfo {
        val base = requireBaseUrl()
        val token = requireToken()
        return fetchLatestRelease(baseUrl = base, token = token)
    }

    suspend fun fetchLatestRelease(baseUrl: String, token: String): LatestReleaseInfo {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) {
            throw IllegalStateException("Server URL is not configured")
        }
        val isAllowedScheme = cleanBase.startsWith("https://", ignoreCase = true) ||
            cleanBase.startsWith("http://127.0.0.1") ||
            cleanBase.startsWith("http://localhost") ||
            cleanBase.startsWith("http://10.0.2.2")
        if (!isAllowedScheme) {
            throw IllegalArgumentException("Server URL must use HTTPS (or loopback for local testing)")
        }
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) {
            throw SyncAuthException("Bearer API token is not configured")
        }
        val response = client.get("$cleanBase/api/v1/app/latest-release") {
            header(HttpHeaders.Authorization, "Bearer $cleanToken")
        }
        checkStatus(response)
        return response.body()
    }

    fun latestReleaseApkUrl(): String = latestReleaseApkUrl(requireBaseUrl())

    fun latestReleaseApkUrl(baseUrl: String): String =
        "${baseUrl.trim().trimEnd('/')}/api/v1/app/latest-release/apk"

    private inline fun <T> runApiResult(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

    fun close() {
        client.close()
    }

    private fun requireBaseUrl(): String {
        val raw = endpointProvider.getBaseUrl()?.trim()?.trimEnd('/')
            ?: throw IllegalStateException("Tudu server endpoint URL is not configured")
        require(raw.startsWith("https://") || raw.startsWith("http://127.0.0.1") || raw.startsWith("http://localhost")) {
            "Server URL must use HTTPS (or loopback for local tests): $raw"
        }
        return raw
    }

    private fun requireToken(): String {
        val token = tokenStore.getApiToken()?.trim().orEmpty()
        if (token.isEmpty()) {
            throw SyncAuthException("Bearer API token is not configured in SecureTokenStore")
        }
        return token
    }

    private fun checkStatus(response: HttpResponse) {
        when (response.status) {
            HttpStatusCode.OK, HttpStatusCode.Created -> Unit
            HttpStatusCode.Unauthorized -> throw SyncAuthException("Server rejected Bearer token (401)")
            HttpStatusCode.Gone -> throw SyncCursorExpiredException(0L)
            else -> throw SyncHttpException(response.status.value, "Unexpected HTTP status ${response.status.value}")
        }
    }

    private suspend fun checkStatusWithErrorBody(response: HttpResponse) {
        when (response.status) {
            HttpStatusCode.OK, HttpStatusCode.Created -> Unit
            HttpStatusCode.Unauthorized -> throw SyncAuthException("Server rejected Bearer token (401)")
            HttpStatusCode.Gone -> throw SyncCursorExpiredException(0L)
            else -> {
                val parsedMsg = runCatching {
                    val raw = response.bodyAsText()
                    jsonFormat.decodeFromString(ServerControlActionResponse.serializer(), raw)
                        .let { it.message ?: it.error }
                }.getOrNull()
                throw SyncHttpException(
                    response.status.value,
                    parsedMsg ?: "Unexpected HTTP status ${response.status.value}",
                )
            }
        }
    }

    companion object {
        fun latestReleaseApkUrl(baseUrl: String): String =
            "${baseUrl.trim().trimEnd('/')}/api/v1/app/latest-release/apk"
    }
}
