package com.hyder.tudu.shared

import com.hyder.tudu.shared.sync.ServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemverComparisonTest {

    @Test
    fun compareAndIsNewerHandleStandardPatchMinorMajorAndLeadingV() {
        assertTrue(SemverComparator.compare("0.6.0", "0.6.1") < 0)
        assertTrue(SemverComparator.compare("0.6.1", "0.6.0") > 0)
        assertTrue(SemverComparator.isNewer("0.6.0", "0.6.1"))

        assertTrue(SemverComparator.compare("0.6.0", "0.10.0") < 0)
        assertTrue(SemverComparator.compare("0.10.0", "0.6.0") > 0)
        assertTrue(SemverComparator.isNewer("0.6.0", "0.10.0"))

        assertTrue(SemverComparator.compare("v0.7.0", "0.6.9") > 0)
        assertTrue(SemverComparator.compare("V0.7.0", "0.6.9") > 0)
        assertTrue(SemverComparator.isNewer("0.6.9", "v0.7.0"))
        assertTrue(SemverComparator.isNewer("0.6.9", "V0.7.0"))

        assertTrue(SemverComparator.isNewer("0.6.9", "0.7.0-rc.1"))
        assertEquals(0, SemverComparator.compare("0.6.0-beta.1", "0.6.0"))
    }

    @Test
    fun equalDowngradeBlankAndNullVersionsReturnFalseForIsNewer() {
        assertEquals(0, SemverComparator.compare("0.6.0", "0.6.0"))
        assertEquals(0, SemverComparator.compare("v0.6.0", "0.6.0"))
        assertFalse(SemverComparator.isNewer("0.6.0", "0.6.0"))
        assertFalse(SemverComparator.isNewer("0.6.0", "v0.6.0"))

        assertTrue(SemverComparator.compare("0.5.9", "0.6.0") < 0)
        assertFalse(SemverComparator.isNewer("0.6.0", "0.5.9"))
        assertFalse(SemverComparator.isNewer("1.0.0", "0.99.99"))

        assertFalse(SemverComparator.isNewer("0.6.0", null))
        assertFalse(SemverComparator.isNewer("0.6.0", ""))
        assertFalse(SemverComparator.isNewer("0.6.0", "   "))
        assertFalse(SemverComparator.isNewer("0.6.0", "not-a-semver"))
        assertFalse(SemverComparator.isNewer("", "0.6.1"))
    }

    @Test
    fun apiClientFetchesLatestReleaseAndBuildsApkUrl() = runTest {
        val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        var returnAvailable = true

        val engine = MockEngine { req ->
            assertEquals("Bearer test-update-token", req.headers[HttpHeaders.Authorization])
            assertEquals("/api/v1/app/latest-release", req.url.encodedPath)
            if (returnAvailable) {
                respond(
                    content = """
                        {
                          "available": true,
                          "version": "0.6.1",
                          "tag": "v0.6.1",
                          "sha256": "abc123def456",
                          "sizeBytes": 24117248,
                          "publishedAt": "2026-12-21T15:00:00Z",
                          "notes": "In-app update support"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
            } else {
                respond(
                    content = """{"available":false}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
            }
        }

        val api = TuduSyncApiClient(
            endpointProvider = object : ServerEndpointProvider {
                override fun getBaseUrl(): String = "https://labserver.example.ts.net:10000/"
            },
            tokenStore = object : SecureTokenStore {
                override fun getApiToken(): String = "test-update-token"
                override fun setApiToken(token: String) = Unit
                override fun clearApiToken() = Unit
            },
            engine = engine,
        )
        try {
            val release = api.fetchLatestRelease(
                baseUrl = "https://labserver.example.ts.net:10000/",
                token = "test-update-token",
            )
            assertTrue(release.available)
            assertEquals("0.6.1", release.version)
            assertEquals("v0.6.1", release.tag)
            assertEquals("abc123def456", release.sha256)
            assertEquals(24117248L, release.sizeBytes)
            assertEquals("2026-12-21T15:00:00Z", release.publishedAt)
            assertEquals("In-app update support", release.notes)

            returnAvailable = false
            val unavailable = api.fetchLatestRelease()
            assertFalse(unavailable.available)
            assertNull(unavailable.version)

            assertEquals(
                "https://labserver.example.ts.net:10000/api/v1/app/latest-release/apk",
                api.latestReleaseApkUrl("https://labserver.example.ts.net:10000/"),
            )
            assertEquals(
                "https://labserver.example.ts.net:10000/api/v1/app/latest-release/apk",
                api.latestReleaseApkUrl(),
            )
        } finally {
            api.close()
        }
    }
}
