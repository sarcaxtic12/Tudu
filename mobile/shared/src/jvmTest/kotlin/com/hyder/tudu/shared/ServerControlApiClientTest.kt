package com.hyder.tudu.shared

import com.hyder.tudu.shared.sync.ServerEndpointProvider
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerControlApiClientTest {

    private class StaticEndpoint(private val url: String) : ServerEndpointProvider {
        override fun getBaseUrl(): String = url
    }

    private class StaticToken(private var token: String?) : SecureTokenStore {
        override fun getApiToken(): String? = token
        override fun setApiToken(token: String) { this.token = token }
        override fun clearApiToken() { this.token = null }
    }

    @Test
    fun serverControlEndpointsSerializeAndDeserializeMatchingServerContract() = runTest {
        val seenRequests = mutableListOf<Pair<HttpMethod, String>>()
        val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

        val engine = MockEngine { req ->
            assertEquals("Bearer secret-admin-token", req.headers[HttpHeaders.Authorization])
            seenRequests += req.method to req.url.encodedPath

            when (req.url.encodedPath) {
                "/api/v1/admin/server/health" -> respond(
                    content = """
                        {
                          "app": {"version": "0.5.0", "uptimeSec": 7200, "nodeVersion": "v22.14.0"},
                          "host": {
                            "hostname": "labserver",
                            "platform": "linux",
                            "arch": "x64",
                            "uptimeSec": 86400,
                            "cpuCores": 4,
                            "cpuLoad1m": 0.4,
                            "cpuLoad5m": 0.3,
                            "cpuLoad15m": 0.2,
                            "cpuUsagePercent": 10.0,
                            "memoryTotalBytes": 16000000000,
                            "memoryUsedBytes": 4000000000,
                            "memoryFreeBytes": 12000000000,
                            "memoryUsedPercent": 25.0,
                            "diskRootTotalBytes": 500000000000,
                            "diskRootUsedBytes": 125000000000,
                            "diskRootFreeBytes": 375000000000,
                            "diskRootUsedPercent": 25.0,
                            "cpuTempC": 48.5,
                            "fanRpm": 2100,
                            "capturedAt": "2026-12-20T12:00:00Z"
                          },
                          "averages24h": {
                            "sampleCount": 12,
                            "windowHours": 24,
                            "avgCpuUsagePercent": 14.2,
                            "avgMemoryUsedPercent": 28.5,
                            "avgCpuTempC": 49.0,
                            "avgFanRpm": 2050,
                            "maxCpuTempC": 55.0,
                            "minCpuTempC": 44.0
                          },
                          "services": [
                            {
                              "unit": "tudu.service",
                              "friendlyLabel": "Tudu Server",
                              "loadState": "loaded",
                              "activeState": "active",
                              "subState": "running",
                              "description": "Tudu API",
                              "protected": false,
                              "controllable": true
                            },
                            {
                              "unit": "sshd.service",
                              "friendlyLabel": "OpenSSH Server",
                              "loadState": "loaded",
                              "activeState": "active",
                              "subState": "running",
                              "description": "OpenSSH",
                              "protected": true,
                              "controllable": false
                            }
                          ],
                          "runningServicesCount": 2,
                          "topProcesses": [
                            {"pid": 1234, "command": "node", "cpuPercent": 2.5, "memPercent": 1.2, "rssBytes": 125829120}
                          ],
                          "capabilities": {
                            "hostControlAvailable": true,
                            "fanControlSupported": true,
                            "reason": null
                          },
                          "currentFanMode": "auto",
                          "checkedAt": "2026-12-20T12:00:00Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                "/api/v1/admin/server/fan" -> respond(
                    content = """{"ok":true,"level":"high","fanMode":"high","message":"Fan set to high"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                "/api/v1/admin/server/service" -> respond(
                    content = """{"ok":true,"unit":"tudu.service","action":"restart","message":"Restarted"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                "/api/v1/admin/server/restart-tudu" -> respond(
                    content = """{"ok":true,"scheduled":true,"delayMs":500,"message":"Tudu restart scheduled"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                "/api/v1/admin/server/reboot" -> respond(
                    content = """{"ok":true,"scheduled":true,"delayMs":1500,"message":"Reboot scheduled"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                "/api/v1/admin/server/shutdown" -> respond(
                    content = """{"ok":true,"scheduled":true,"delayMs":1500,"message":"Shutdown scheduled"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                else -> respond("""{"error":"not_found"}""", HttpStatusCode.NotFound, jsonHeaders)
            }
        }

        val api = TuduSyncApiClient(
            endpointProvider = StaticEndpoint("https://labserver.example.ts.net:10000"),
            tokenStore = StaticToken("secret-admin-token"),
            engine = engine,
        )
        try {
            val health = api.fetchServerHealth()
            assertEquals("labserver", health.host.hostname)
            assertEquals("0.5.0", health.app.version)
            assertEquals(48.5, health.host.cpuTempC)
            assertEquals(2100, health.host.fanRpm)
            assertEquals(2, health.services.size)
            assertFalse(health.services[0].protected)
            assertTrue(health.services[1].protected)
            assertTrue(health.capabilities.hostControlAvailable)
            assertTrue(health.capabilities.fanControlSupported)

            val fan = api.setFanSpeed("high")
            assertTrue(fan.ok)
            assertEquals("high", fan.fanMode)

            val svc = api.controlService("tudu.service", "restart")
            assertTrue(svc.ok)
            assertEquals("tudu.service", svc.unit)

            val restart = api.restartTudu("RESTART")
            assertTrue(restart.ok)
            assertEquals(true, restart.scheduled)

            val reboot = api.rebootServer("REBOOT")
            assertTrue(reboot.ok)
            assertEquals(true, reboot.scheduled)

            val shutdown = api.shutdownServer("SHUTDOWN")
            assertTrue(shutdown.ok)
            assertEquals(true, shutdown.scheduled)

            assertEquals(
                listOf(
                    HttpMethod.Get to "/api/v1/admin/server/health",
                    HttpMethod.Post to "/api/v1/admin/server/fan",
                    HttpMethod.Post to "/api/v1/admin/server/service",
                    HttpMethod.Post to "/api/v1/admin/server/restart-tudu",
                    HttpMethod.Post to "/api/v1/admin/server/reboot",
                    HttpMethod.Post to "/api/v1/admin/server/shutdown",
                ),
                seenRequests,
            )
        } finally {
            api.close()
        }
    }
}
