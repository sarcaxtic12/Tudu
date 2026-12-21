package com.hyder.tudu.app

import com.hyder.tudu.shared.ServerControlActionResponse
import com.hyder.tudu.shared.ServerHealthReport

/**
 * Platform-agnostic bridge for Admin Server Controls endpoints so [com.hyder.tudu.feature.menu.MenuViewModel]
 * remains 100% KMP-testable without direct Ktor engine wiring.
 */
interface ServerControlBridge {
    suspend fun fetchServerHealth(): Result<ServerHealthReport>
    suspend fun setFanSpeed(level: String): Result<ServerControlActionResponse>
    suspend fun controlService(unit: String, action: String): Result<ServerControlActionResponse>
    suspend fun restartTudu(confirmation: String): Result<ServerControlActionResponse>
    suspend fun rebootServer(confirmation: String): Result<ServerControlActionResponse>
    suspend fun shutdownServer(confirmation: String): Result<ServerControlActionResponse>
}

object NoOpServerControlBridge : ServerControlBridge {
    private val unavailable = IllegalStateException("Server controls are unavailable on this device")

    override suspend fun fetchServerHealth(): Result<ServerHealthReport> = Result.failure(unavailable)
    override suspend fun setFanSpeed(level: String): Result<ServerControlActionResponse> = Result.failure(unavailable)
    override suspend fun controlService(unit: String, action: String): Result<ServerControlActionResponse> = Result.failure(unavailable)
    override suspend fun restartTudu(confirmation: String): Result<ServerControlActionResponse> = Result.failure(unavailable)
    override suspend fun rebootServer(confirmation: String): Result<ServerControlActionResponse> = Result.failure(unavailable)
    override suspend fun shutdownServer(confirmation: String): Result<ServerControlActionResponse> = Result.failure(unavailable)
}
