package com.hyder.tudu.shared.sync

import com.hyder.tudu.shared.SecureTokenStore
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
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
            throw SyncCursorExpiredException(minAvailableSeq = 0L)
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
}
