package com.hyder.tudu.shared

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Exact ISO 4217 integer minor-unit money value (CAD cents by default).
 * Zero floating-point arithmetic is permitted in Tudu financial math.
 */
data class MoneyCad(
    val amountMinor: Long,
    val currencyCode: String = "CAD",
) {
    operator fun plus(other: MoneyCad): MoneyCad {
        require(currencyCode == other.currencyCode) {
            "Currency mismatch: $currencyCode vs ${other.currencyCode}"
        }
        return copy(amountMinor = amountMinor + other.amountMinor)
    }

    operator fun minus(other: MoneyCad): MoneyCad {
        require(currencyCode == other.currencyCode) {
            "Currency mismatch: $currencyCode vs ${other.currencyCode}"
        }
        return copy(amountMinor = amountMinor - other.amountMinor)
    }

    fun formatDisplay(includeCurrencyCode: Boolean = false): String {
        val sign = if (amountMinor < 0) "-" else ""
        val absMinor = abs(amountMinor)
        val dollars = absMinor / 100
        val cents = (absMinor % 100).toString().padStart(2, '0')
        val suffix = if (includeCurrencyCode) " $currencyCode" else ""
        return "$sign\$$dollars.$cents$suffix"
    }
}

/**
 * Computes the logical calendar date given a local (year, month, day, hour)
 * and the user's logical day cutoff hour (default 04:00 local time).
 */
object LogicalDateCalculator {
    const val DEFAULT_CUTOFF_HOUR = 4

    fun resolveLogicalDate(
        year: Int,
        month: Int,
        day: Int,
        localHour: Int,
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR,
    ): String {
        require(localHour in 0..23) { "localHour must be in 0..23" }
        require(cutoffHour in 0..12) { "cutoffHour must be in 0..12" }

        var y = year
        var m = month
        var d = day

        if (localHour < cutoffHour) {
            d -= 1
            if (d < 1) {
                m -= 1
                if (m < 1) {
                    m = 12
                    y -= 1
                }
                d = daysInMonth(y, m)
            }
        }

        val ys = y.toString().padStart(4, '0')
        val ms = m.toString().padStart(2, '0')
        val ds = d.toString().padStart(2, '0')
        return "$ys-$ms-$ds"
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
        else -> throw IllegalArgumentException("Invalid month: $month")
    }
}

// --- Platform Bridge Interfaces (implemented in androidMain; stubbed in iosMain) ---

enum class HapticCue {
    CONFIRM,
    REJECT,
    SEGMENT_TICK,
    GESTURE_THRESHOLD,
    TOGGLE_ON,
    TOGGLE_OFF,
    LONG_PRESS,
}

interface AppHaptics {
    fun perform(cue: HapticCue)
}

enum class LiveTimerAction {
    TAKE_BREAK,
    EXTEND_5M,
    KEEP_GOING,
    TOGGLE_PAUSE,
}

data class LiveTimerSnapshot(
    val blockTitle: String,
    val totalSeconds: Long,
    val elapsedSeconds: Long,
    val remainingSeconds: Long,
    val isOvertime: Boolean,
    val overtimeSeconds: Long = 0L,
    val isPaused: Boolean = false,
    val isBreak: Boolean = false,
    val nextBlockLabel: String? = null,
)

interface LiveTimerBridge {
    fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean)

    fun startOrUpdate(snapshot: LiveTimerSnapshot) {
        startOrUpdate(
            blockTitle = snapshot.blockTitle,
            remainingSeconds = if (snapshot.isOvertime) snapshot.overtimeSeconds else snapshot.remainingSeconds,
            isOvertime = snapshot.isOvertime,
        )
    }

    fun stop()

    val actions: Flow<LiveTimerAction>
        get() = emptyFlow()
}

sealed class TaskReminderAction {
    data class MarkDone(val taskId: String) : TaskReminderAction()
    data class Snooze15m(val taskId: String) : TaskReminderAction()
}

interface TaskReminderBridge {
    fun scheduleReminder(
        taskId: String,
        title: String,
        triggerAtUtcMs: Long,
        isHighPriority: Boolean,
    )

    fun cancelReminder(taskId: String)

    fun canScheduleExactAlarms(): Boolean = true

    val actions: Flow<TaskReminderAction>
        get() = emptyFlow()
}

data class OsPermissionsStatus(
    val notificationsGranted: Boolean = true,
    val exactAlarmsGranted: Boolean = true,
    val batteryOptimizationIgnored: Boolean = false,
    val promotedLiveUpdatesAllowed: Boolean = true,
    val notificationListenerEnabled: Boolean = false,
)

interface PlatformPermissionsBridge {
    fun getStatus(): OsPermissionsStatus
    fun requestOrOpenNotifications()
    fun openExactAlarmSettings()
    fun openBatteryOptimizationSettings()
    fun openNotificationAccessSettings()
    fun openAppInfoSettings() {}
}

enum class LateStartDefaultAction(val wireValue: String, val label: String) {
    ASK("ASK", "Always Ask"),
    SHIFT_WINDOW("SHIFT_WINDOW", "Push End Time"),
    TRIM_BREAKS("TRIM_BREAKS", "Cut Breaks"),
    SCALE_BLOCKS("SCALE_BLOCKS", "Trim Tasks"),
    ;

    companion object {
        fun fromWire(raw: String?): LateStartDefaultAction =
            entries.firstOrNull { it.wireValue == raw } ?: ASK
    }
}

data class UserPreferencesSnapshot(
    val themePolarityWire: String = "DARK", // SYSTEM | LIGHT | DARK
    val highContrast: Boolean = false,
    val reducedMotionOverride: Boolean? = null,
    val reducedTransparency: Boolean = false,
    val logicalDayCutoffHour: Int = Temporal.DEFAULT_CUTOFF_HOUR,
    val lateStartSilentThresholdMinutes: Int = 5,
    val lateStartDefaultAction: LateStartDefaultAction = LateStartDefaultAction.ASK,
    val defaultBreakMinutes: Int = 10,
    val workWindowStartMinute: Int = 9 * 60,
    val workWindowEndMinute: Int = 17 * 60 + 30,
    val taskOrderIds: List<String> = emptyList(),
    val defaultActiveDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    val defaultBudgetModeWire: String = "MONTHLY", // WEEKLY | MONTHLY
    val largePurchaseThresholdMinor: Long = 15_000L,
    val ignoreKeywords: List<String> = emptyList(),
    val paymentInstrumentsJson: String = "[]",
    val lockedBudgetMonths: Set<String> = emptySet(),
    val bankedSavingsYtdMinor: Long = 0L,
    val settledMonths: Set<String> = emptySet(),
    val redactedNotificationCount: Int = 0,
    val glassClarity: String = "REGULAR", // REGULAR | TINTED | SOLID
    val serverRefreshIntervalSeconds: Int = 1, // clamped 1..300
)

interface AppPreferencesStore {
    fun load(): UserPreferencesSnapshot
    fun save(snapshot: UserPreferencesSnapshot)
}

interface SyncTrigger {
    fun requestImmediateSync()
    suspend fun runSyncNow(): Result<String>
}

data class RawCapturedNotification(
    val sourcePackage: String,
    val channelId: String?,
    val title: String,
    val body: String,
    val postedAtUtcMs: Long,
)

interface TransactionIngestSource {
    fun isCaptureEnabled(): Boolean
    fun getRedactedCount(): Int = 0
    fun resetRedactedCount() {}
    fun triggerFlush() {}
    fun requestListenerRebind() {}
}

interface CsvFilePickerBridge {
    suspend fun pickCsvText(): Result<String>?
}

interface SecureTokenStore {
    fun getApiToken(): String?
    fun setApiToken(token: String)
    fun clearApiToken()
}

// --- Synced User Settings Contracts (Pinned Entity: user_settings) ---

@Serializable
enum class MenuStyleWire(val wireValue: String, val label: String) {
    @SerialName("sheet")
    SHEET("sheet", "Bottom Sheet"),

    @SerialName("drawer")
    DRAWER("drawer", "Side Drawer"),

    @SerialName("tab")
    TAB("tab", "Menu Tab"),
    ;

    companion object {
        fun fromWire(raw: String?): MenuStyleWire =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: SHEET
    }
}

@Serializable
data class UserProfileSettings(
    @SerialName("display_name") val displayName: String = "",
    @SerialName("workspace_handle") val workspaceHandle: String = "",
    @SerialName("focus_role") val focusRole: String = "",
    @SerialName("subtitle") val subtitle: String = "",
    @SerialName("email") val email: String? = null,
    @SerialName("tz_iana") val tzIana: String = Temporal.DEFAULT_TZ_IANA,
)

@Serializable
data class SpendSettingsConfig(
    @SerialName("primary_currency") val primaryCurrency: String = CurrencyCode.CAD.code,
    @SerialName("daily_allowance_minor") val dailyAllowanceMinor: Long? = null,
    @SerialName("monthly_cap_minor") val monthlyCapMinor: Long? = null,
    @SerialName("active_days_mask") val activeDaysMask: Int = Temporal.ACTIVE_DAYS_MON_FRI,
    @SerialName("rollover_enabled") val rolloverEnabled: Boolean = true,
    @SerialName("rollover_ceiling_minor") val rolloverCeilingMinor: Long? = null,
    @SerialName("overspend_handling") val overspendHandling: String = OverspendHandling.DEDUCT_NEXT_DAY.wireValue,
    @SerialName("auto_detect_card_holds") val autoDetectCardHolds: Boolean = true,
    @SerialName("require_pending_approval") val requirePendingApproval: Boolean = true,
    @SerialName("hold_auto_release_hours") val holdAutoReleaseHours: Int = 72,
    @SerialName("auto_tag_by_merchant") val autoTagByMerchant: Boolean = true,
    @SerialName("round_up_spare_change") val roundUpSpareChange: Boolean = false,
    @SerialName("allowance_threshold_pct") val allowanceThresholdPct: Int = 80,
    @SerialName("weekly_spend_digest") val weeklySpendDigest: Boolean = false,
) {
    val currencyCode: CurrencyCode get() = CurrencyCode.fromWire(primaryCurrency)
    val overspendPolicy: OverspendHandling get() = OverspendHandling.fromWire(overspendHandling)
}

@Serializable
data class TaskFocusPreferences(
    @SerialName("logical_day_cutoff_hour") val logicalDayCutoffHour: Int = Temporal.DEFAULT_CUTOFF_HOUR,
    @SerialName("late_start_silent_threshold_min") val lateStartSilentThresholdMinutes: Int = 5,
    @SerialName("late_start_default_action") val lateStartDefaultAction: String = LateStartDefaultAction.ASK.wireValue,
    @SerialName("default_break_minutes") val defaultBreakMinutes: Int = 10,
    @SerialName("default_work_block_minutes") val defaultWorkBlockMinutes: Int = 30,
    @SerialName("work_window_start_minute") val workWindowStartMinute: Int = 9 * 60,
    @SerialName("work_window_end_minute") val workWindowEndMinute: Int = 17 * 60 + 30,
    @SerialName("default_reminder_preset") val defaultReminderPreset: String = ReminderPreset.OFF.wireValue,
    @SerialName("auto_order_by_priority") val autoOrderByPriority: Boolean = true,
    @SerialName("archive_yesterday_at_midnight") val archiveYesterdayAtMidnight: Boolean = true,
    @SerialName("default_schedule_mode") val defaultScheduleMode: String = ScheduleMode.ROUND_ROBIN.name,
    @SerialName("default_budget_mode") val defaultBudgetModeWire: String = "MONTHLY",
    @SerialName("large_purchase_threshold_minor") val largePurchaseThresholdMinor: Long = 15_000L,
    @SerialName("ignore_keywords") val ignoreKeywords: List<String> = emptyList(),
)

@Serializable
data class AppUiSettings(
    @SerialName("theme_polarity") val themePolarityWire: String = "DARK",
    @SerialName("high_contrast") val highContrast: Boolean = false,
    @SerialName("reduced_motion_override") val reducedMotionOverride: Boolean? = null,
    @SerialName("reduced_transparency") val reducedTransparency: Boolean = false,
    @SerialName("menu_style") val menuStyle: String = MenuStyleWire.SHEET.wireValue,
    @SerialName("haptics_enabled") val hapticsEnabled: Boolean = true,
    @SerialName("dock_badge_counts") val dockBadgeCounts: Boolean = true,
    @SerialName("last_backup_at_utc") val lastBackupAtUtc: Long? = null,
    @SerialName("glass_clarity") val glassClarity: String = "REGULAR",
    @SerialName("server_refresh_interval_seconds") val serverRefreshIntervalSeconds: Int = 1,
) {
    val resolvedMenuStyle: MenuStyleWire get() = MenuStyleWire.fromWire(menuStyle)
}

@Serializable
data class UserSettingsDocument(
    @SerialName("id") val id: String = DEFAULT_ID,
    @SerialName("profile") val profile: UserProfileSettings = UserProfileSettings(),
    @SerialName("preferences") val preferences: TaskFocusPreferences = TaskFocusPreferences(),
    @SerialName("spend_settings") val spendSettings: SpendSettingsConfig = SpendSettingsConfig(),
    @SerialName("app_settings") val appSettings: AppUiSettings = AppUiSettings(),
    @SerialName("base_tags") val baseTags: List<String> = DEFAULT_BASE_TAGS,
    @SerialName("custom_tags") val customTags: List<String> = emptyList(),
    @SerialName("avatar_data_uri") val avatarDataUri: String? = null,
    @SerialName("version") val version: Int = 1,
    @SerialName("server_seq") val serverSeq: Long = 0L,
    @SerialName("updated_at_utc") val updatedAtUtc: Long = 0L,
    @SerialName("deleted_at_utc") val deletedAtUtc: Long? = null,
) {
    val allTags: List<String>
        get() = (baseTags + customTags).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    companion object {
        const val DEFAULT_ID = "default"
        val DEFAULT_BASE_TAGS: List<String> = listOf("Work", "School", "Personal", "Errands")
    }
}

// --- Phase 2B Platform Bridge Interfaces (default no-op for JVM/iOS/Android stubs) ---

interface WorkspaceSnapshotBridge {
    suspend fun saveSnapshotJson(suggestedFileName: String, snapshotJson: String): Result<String>? = null
    suspend fun pickSnapshotJson(): Result<String>? = null
    suspend fun exportFile(
        suggestedFileName: String,
        mimeType: String,
        content: String,
    ): Result<String>? = saveSnapshotJson(suggestedFileName, content)
}

object NoOpWorkspaceSnapshotBridge : WorkspaceSnapshotBridge

interface AvatarPickerBridge {
    suspend fun pickAvatarDataUri(): Result<String>? = null
    suspend fun pickCompressedAvatarDataUri(): Result<String>? = pickAvatarDataUri()
}

object NoOpAvatarPickerBridge : AvatarPickerBridge

interface SpendAlertsBridge {
    fun notifyAllowanceThreshold(
        percentUsed: Int,
        spentFormatted: String,
        allowanceFormatted: String,
    ) = Unit

    fun notifyAllowanceThresholdIfNeeded(
        logicalDate: String,
        thresholdPct: Int,
        percentUsed: Int,
        spentFormatted: String,
        allowanceFormatted: String,
    ): Boolean {
        notifyAllowanceThreshold(percentUsed, spentFormatted, allowanceFormatted)
        return true
    }

    fun scheduleWeeklySpendDigest(enabled: Boolean) = Unit

    fun notifyWeeklySpendDigest(
        title: String,
        summary: String,
    ) = Unit
}

object NoOpSpendAlertsBridge : SpendAlertsBridge

// --- In-App Update Contracts (labserver-hosted APK releases) ---

@Serializable
data class ReleaseChangelogEntry(
    val version: String,
    val date: String = "",
    val title: String = "",
    val changes: List<String> = emptyList(),
)

@Serializable
data class LatestReleaseInfo(
    val available: Boolean = false,
    val version: String? = null,
    val tag: String? = null,
    val sha256: String? = null,
    val sizeBytes: Long? = null,
    val publishedAt: String? = null,
    val notes: String? = null,
    val changelogs: List<ReleaseChangelogEntry> = emptyList(),
)

object SemverComparator {
    private data class ParsedSemver(val major: Int, val minor: Int, val patch: Int)

    private fun parse(raw: String?): ParsedSemver? {
        val cleaned = raw
            ?.trim()
            ?.removePrefix("v")
            ?.removePrefix("V")
            ?.substringBefore('-')
            ?.substringBefore('+')
            ?.trim()
            .orEmpty()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split('.')
        if (parts.isEmpty() || parts.size > 3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = if (parts.size >= 2) parts[1].toIntOrNull() ?: return null else 0
        val patch = if (parts.size >= 3) parts[2].toIntOrNull() ?: return null else 0
        if (major < 0 || minor < 0 || patch < 0) return null
        return ParsedSemver(major, minor, patch)
    }

    fun compare(a: String, b: String): Int {
        val pa = parse(a) ?: return 0
        val pb = parse(b) ?: return 0
        if (pa.major != pb.major) return pa.major.compareTo(pb.major)
        if (pa.minor != pb.minor) return pa.minor.compareTo(pb.minor)
        return pa.patch.compareTo(pb.patch)
    }

    fun isNewer(currentVersion: String, candidateVersion: String?): Boolean {
        if (candidateVersion.isNullOrBlank() || currentVersion.isBlank()) return false
        val parsedCurrent = parse(currentVersion) ?: return false
        val parsedCandidate = parse(candidateVersion) ?: return false
        if (parsedCandidate.major != parsedCurrent.major) return parsedCandidate.major > parsedCurrent.major
        if (parsedCandidate.minor != parsedCurrent.minor) return parsedCandidate.minor > parsedCurrent.minor
        return parsedCandidate.patch > parsedCurrent.patch
    }
}

sealed class AppUpdateInstallResult {
    data object InstallerLaunched : AppUpdateInstallResult()
    data object PermissionRequired : AppUpdateInstallResult()
    data class Failed(val message: String) : AppUpdateInstallResult()
}

interface AppUpdateBridge {
    val canSelfUpdate: Boolean
        get() = false

    suspend fun isUpdateDownloaded(expectedSha256: String?): Boolean = false

    suspend fun installDownloadedApk(
        expectedSha256: String?,
    ): AppUpdateInstallResult = AppUpdateInstallResult.Failed("Downloaded update package not found")

    suspend fun downloadAndInstall(
        apkUrl: String,
        bearerToken: String,
        expectedSha256: String?,
        onProgress: (Float) -> Unit,
    ): AppUpdateInstallResult = AppUpdateInstallResult.Failed("In-app updates are not supported on this platform")
}

object NoOpAppUpdateBridge : AppUpdateBridge
