package com.hyder.tudu.shared

import kotlinx.serialization.Serializable

/**
 * Response model for `GET /api/v1/admin/server/health`.
 * Mirrors `HostHealthReport` in `server/src/services/hostHealthService.ts`.
 */
@Serializable
data class ServerHealthReport(
    val app: ServerAppInfo,
    val host: HostHardwareSnapshot,
    val averages24h: HostAverages24h,
    val services: List<HostServiceStatus> = emptyList(),
    val runningServicesCount: Int = 0,
    val topProcesses: List<HostProcessInfo> = emptyList(),
    val capabilities: HostCapabilities,
    val currentFanMode: String = "auto",
    val checkedAt: String = "",
)

@Serializable
data class ServerAppInfo(
    val version: String,
    val uptimeSec: Long,
    val nodeVersion: String,
)

@Serializable
data class HostHardwareSnapshot(
    val hostname: String,
    val platform: String,
    val arch: String,
    val uptimeSec: Long,
    val cpuCores: Int,
    val cpuLoad1m: Double,
    val cpuLoad5m: Double,
    val cpuLoad15m: Double,
    val cpuUsagePercent: Double,
    val memoryTotalBytes: Long,
    val memoryUsedBytes: Long,
    val memoryFreeBytes: Long,
    val memoryUsedPercent: Double,
    val diskRootTotalBytes: Long? = null,
    val diskRootUsedBytes: Long? = null,
    val diskRootFreeBytes: Long? = null,
    val diskRootUsedPercent: Double? = null,
    val cpuTempC: Double? = null,
    val fanRpm: Int? = null,
    val gpuName: String? = null,
    val gpuTempC: Double? = null,
    val gpuUtilPercent: Double? = null,
    val vramUsedBytes: Long? = null,
    val vramTotalBytes: Long? = null,
    val batteryPercent: Int? = null,
    val batteryStatus: String? = null,
    val acOnline: Boolean? = null,
    val capturedAt: String = "",
)

@Serializable
data class HostAverages24h(
    val sampleCount: Int = 0,
    val windowHours: Int = 24,
    val avgCpuUsagePercent: Double? = null,
    val avgMemoryUsedPercent: Double? = null,
    val avgCpuTempC: Double? = null,
    val avgFanRpm: Int? = null,
    val maxCpuTempC: Double? = null,
    val minCpuTempC: Double? = null,
)

@Serializable
data class HostServiceStatus(
    val unit: String,
    val friendlyLabel: String,
    val loadState: String,
    val activeState: String,
    val subState: String,
    val description: String = "",
    val protected: Boolean = false,
    val controllable: Boolean = false,
)

@Serializable
data class HostProcessInfo(
    val pid: Int,
    val command: String,
    val cpuPercent: Double,
    val memPercent: Double,
    val rssBytes: Long,
)

@Serializable
data class HostCapabilities(
    val hostControlAvailable: Boolean = false,
    val fanControlSupported: Boolean = false,
    val reason: String? = null,
)

@Serializable
data class ServerControlActionResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val level: String? = null,
    val fanMode: String? = null,
    val unit: String? = null,
    val action: String? = null,
    val scheduled: Boolean? = null,
    val delayMs: Long? = null,
    val error: String? = null,
)

@Serializable
data class FanSpeedRequestDto(
    val level: String,
)

@Serializable
data class ServiceControlRequestDto(
    val unit: String,
    val action: String,
)

@Serializable
data class ServerConfirmationRequestDto(
    val confirmation: String,
)
