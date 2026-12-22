package com.hyder.tudu.data

import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.data.local.UserSettingsEntity
import com.hyder.tudu.shared.AppPreferencesStore
import com.hyder.tudu.shared.AppUiSettings
import com.hyder.tudu.shared.LateStartDefaultAction
import com.hyder.tudu.shared.SpendSettingsConfig
import com.hyder.tudu.shared.SyncTrigger
import com.hyder.tudu.shared.TaskFocusPreferences
import com.hyder.tudu.shared.UserPreferencesSnapshot
import com.hyder.tudu.shared.UserProfileSettings
import com.hyder.tudu.shared.UserSettingsDocument
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Offline-first repository for the pinned `user_settings` singleton (`id = "default"`).
 * - Observes Room `user_settings` reactively and decodes JSON sections cleanly.
 * - Commits every update atomically with `sync_outbox` via [RoomSyncLocalStore.commitUserSettingsWithOutbox].
 * - Bridges synced settings to the local [AppPreferencesStore] so synchronous cold-start consumers
 *   (theme polarity, logical-day cutoff, work window, Spend defaults) always stay in lockstep.
 */
class UserSettingsRepository(
    private val db: TuduDatabase,
    private val localStore: RoomSyncLocalStore,
    private val preferencesStore: AppPreferencesStore? = null,
    private val syncTrigger: SyncTrigger? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val stringListSerializer = ListSerializer(String.serializer())
    private val writeMutex = Mutex()

    fun observeSettings(): Flow<UserSettingsDocument> =
        db.userSettingsDao().observeById(UserSettingsDocument.DEFAULT_ID).map { entity ->
            entity?.toDocument() ?: defaultDocumentFromPreferences()
        }

    fun observePendingSyncCount(): Flow<Int> =
        db.syncOutboxDao().observePendingCount()

    suspend fun clearCompletedAndArchive(
        syncTombstonesToServer: Boolean,
        nowUtc: Long,
    ): Int {
        val count = localStore.clearCompletedAndArchive(
            syncTombstonesToServer = syncTombstonesToServer,
            nowUtc = nowUtc,
        )
        if (syncTombstonesToServer && count > 0) {
            syncTrigger?.requestImmediateSync()
        }
        return count
    }

    suspend fun resetLocalWorkspaceCache() {
        localStore.clearLocalWorkspaceCache()
    }

    suspend fun clearSyncedLocalCache(): Int =
        localStore.clearSyncedLocalCache()

    suspend fun resetSyncCursorForBootstrap() {
        localStore.resetSyncCursorForBootstrap()
    }

    suspend fun exportLocalWorkspaceSnapshotJson(nowUtc: Long): String =
        localStore.exportLocalWorkspaceSnapshotJson(nowUtc)

    suspend fun importLocalWorkspaceSnapshotJson(rawJson: String, nowUtc: Long): Int =
        localStore.importLocalWorkspaceSnapshotJson(rawJson, nowUtc)

    suspend fun getSettings(): UserSettingsDocument =
        db.userSettingsDao().getById(UserSettingsDocument.DEFAULT_ID)?.toDocument()
            ?: defaultDocumentFromPreferences()

    suspend fun updateSettings(
        nowUtc: Long,
        transform: (UserSettingsDocument) -> UserSettingsDocument,
    ): UserSettingsDocument = writeMutex.withLock {
        val current = getSettings()
        val updated = transform(current).copy(
            id = UserSettingsDocument.DEFAULT_ID,
            updatedAtUtc = nowUtc,
        )
        val committed = localStore.commitUserSettingsWithOutbox(
            settings = updated.toEntity(),
            nowUtc = nowUtc,
        )
        val doc = committed.toDocument()
        bridgeToPreferencesStore(doc)
        syncTrigger?.requestImmediateSync()
        doc
    }

    suspend fun updateProfile(
        nowUtc: Long,
        transform: (UserProfileSettings) -> UserProfileSettings,
    ): UserSettingsDocument = updateSettings(nowUtc) { it.copy(profile = transform(it.profile)) }

    suspend fun updatePreferences(
        nowUtc: Long,
        transform: (TaskFocusPreferences) -> TaskFocusPreferences,
    ): UserSettingsDocument = updateSettings(nowUtc) { it.copy(preferences = transform(it.preferences)) }

    suspend fun updateSpendSettings(
        nowUtc: Long,
        transform: (SpendSettingsConfig) -> SpendSettingsConfig,
    ): UserSettingsDocument = updateSettings(nowUtc) { it.copy(spendSettings = transform(it.spendSettings)) }

    suspend fun updateAppSettings(
        nowUtc: Long,
        transform: (AppUiSettings) -> AppUiSettings,
    ): UserSettingsDocument = updateSettings(nowUtc) { it.copy(appSettings = transform(it.appSettings)) }

    suspend fun updateTags(
        nowUtc: Long,
        baseTags: List<String>? = null,
        customTags: List<String>? = null,
    ): UserSettingsDocument = updateSettings(nowUtc) { cur ->
        cur.copy(
            baseTags = baseTags?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: cur.baseTags,
            customTags = customTags?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: cur.customTags,
        )
    }

    suspend fun updateAvatar(
        nowUtc: Long,
        avatarDataUri: String?,
    ): UserSettingsDocument = updateSettings(nowUtc) { cur ->
        cur.copy(avatarDataUri = avatarDataUri?.trim()?.takeIf { it.isNotEmpty() })
    }

    /**
     * Bridges an existing local [UserPreferencesSnapshot] mutation into the synced `user_settings`
     * table + `sync_outbox` so changes made through legacy settings screens also sync to labserver.
     */
    suspend fun syncFromPreferencesSnapshot(
        snapshot: UserPreferencesSnapshot,
        nowUtc: Long,
    ): UserSettingsDocument = updateSettings(nowUtc) { cur ->
        cur.copy(
            preferences = cur.preferences.copy(
                logicalDayCutoffHour = snapshot.logicalDayCutoffHour,
                lateStartSilentThresholdMinutes = snapshot.lateStartSilentThresholdMinutes,
                lateStartDefaultAction = snapshot.lateStartDefaultAction.wireValue,
                defaultBreakMinutes = snapshot.defaultBreakMinutes,
                workWindowStartMinute = snapshot.workWindowStartMinute,
                workWindowEndMinute = snapshot.workWindowEndMinute,
                defaultBudgetModeWire = snapshot.defaultBudgetModeWire,
                largePurchaseThresholdMinor = snapshot.largePurchaseThresholdMinor,
                ignoreKeywords = snapshot.ignoreKeywords,
            ),
            spendSettings = cur.spendSettings.copy(
                activeDaysMask = snapshot.defaultActiveDaysMask,
            ),
            appSettings = cur.appSettings.copy(
                themePolarityWire = snapshot.themePolarityWire,
                highContrast = snapshot.highContrast,
                reducedMotionOverride = snapshot.reducedMotionOverride,
                reducedTransparency = snapshot.reducedTransparency,
                glassClarity = snapshot.glassClarity,
                serverRefreshIntervalSeconds = snapshot.serverRefreshIntervalSeconds.coerceIn(1, 300),
            ),
        )
    }

    /**
     * Mirrors a pulled/bootstrapped or locally updated [UserSettingsDocument] into [AppPreferencesStore]
     * while preserving device-local fields (task ordering, payment instruments, settled months, redacted counter).
     */
    fun bridgeToPreferencesStore(document: UserSettingsDocument) {
        val store = preferencesStore ?: return
        val existing = store.load()
        store.save(
            existing.copy(
                themePolarityWire = document.appSettings.themePolarityWire,
                highContrast = document.appSettings.highContrast,
                reducedMotionOverride = document.appSettings.reducedMotionOverride,
                reducedTransparency = document.appSettings.reducedTransparency,
                glassClarity = document.appSettings.glassClarity,
                serverRefreshIntervalSeconds = document.appSettings.serverRefreshIntervalSeconds.coerceIn(1, 300),
                logicalDayCutoffHour = document.preferences.logicalDayCutoffHour,
                lateStartSilentThresholdMinutes = document.preferences.lateStartSilentThresholdMinutes,
                lateStartDefaultAction = LateStartDefaultAction.fromWire(document.preferences.lateStartDefaultAction),
                defaultBreakMinutes = document.preferences.defaultBreakMinutes,
                workWindowStartMinute = document.preferences.workWindowStartMinute,
                workWindowEndMinute = document.preferences.workWindowEndMinute,
                defaultActiveDaysMask = document.spendSettings.activeDaysMask,
                defaultBudgetModeWire = document.preferences.defaultBudgetModeWire,
                largePurchaseThresholdMinor = document.preferences.largePurchaseThresholdMinor,
                ignoreKeywords = document.preferences.ignoreKeywords,
            ),
        )
    }

    private fun defaultDocumentFromPreferences(): UserSettingsDocument {
        val snap = preferencesStore?.load() ?: return UserSettingsDocument()
        return UserSettingsDocument(
            preferences = TaskFocusPreferences(
                logicalDayCutoffHour = snap.logicalDayCutoffHour,
                lateStartSilentThresholdMinutes = snap.lateStartSilentThresholdMinutes,
                lateStartDefaultAction = snap.lateStartDefaultAction.wireValue,
                defaultBreakMinutes = snap.defaultBreakMinutes,
                workWindowStartMinute = snap.workWindowStartMinute,
                workWindowEndMinute = snap.workWindowEndMinute,
                defaultBudgetModeWire = snap.defaultBudgetModeWire,
                largePurchaseThresholdMinor = snap.largePurchaseThresholdMinor,
                ignoreKeywords = snap.ignoreKeywords,
            ),
            spendSettings = SpendSettingsConfig(
                activeDaysMask = snap.defaultActiveDaysMask,
            ),
            appSettings = AppUiSettings(
                themePolarityWire = snap.themePolarityWire,
                highContrast = snap.highContrast,
                reducedMotionOverride = snap.reducedMotionOverride,
                reducedTransparency = snap.reducedTransparency,
                glassClarity = snap.glassClarity,
                serverRefreshIntervalSeconds = snap.serverRefreshIntervalSeconds.coerceIn(1, 300),
            ),
        )
    }

    private fun UserSettingsDocument.toEntity(): UserSettingsEntity = UserSettingsEntity(
        id = id,
        profileJson = json.encodeToString(UserProfileSettings.serializer(), profile),
        preferencesJson = json.encodeToString(TaskFocusPreferences.serializer(), preferences),
        spendSettingsJson = json.encodeToString(SpendSettingsConfig.serializer(), spendSettings),
        appSettingsJson = json.encodeToString(AppUiSettings.serializer(), appSettings),
        baseTagsJson = json.encodeToString(stringListSerializer, baseTags),
        customTagsJson = json.encodeToString(stringListSerializer, customTags),
        avatarDataUri = avatarDataUri,
        version = version,
        serverSeq = serverSeq,
        updatedAtUtc = updatedAtUtc,
        deletedAtUtc = deletedAtUtc,
        syncState = "pending",
    )

    private fun UserSettingsEntity.toDocument(): UserSettingsDocument = UserSettingsDocument(
        id = id,
        profile = runCatching {
            json.decodeFromString(UserProfileSettings.serializer(), profileJson)
        }.getOrDefault(UserProfileSettings()),
        preferences = runCatching {
            json.decodeFromString(TaskFocusPreferences.serializer(), preferencesJson)
        }.getOrDefault(TaskFocusPreferences()),
        spendSettings = runCatching {
            json.decodeFromString(SpendSettingsConfig.serializer(), spendSettingsJson)
        }.getOrDefault(SpendSettingsConfig()),
        appSettings = runCatching {
            json.decodeFromString(AppUiSettings.serializer(), appSettingsJson)
        }.getOrDefault(AppUiSettings()),
        baseTags = runCatching {
            json.decodeFromString(stringListSerializer, baseTagsJson)
        }.getOrDefault(UserSettingsDocument.DEFAULT_BASE_TAGS),
        customTags = runCatching {
            json.decodeFromString(stringListSerializer, customTagsJson)
        }.getOrDefault(emptyList()),
        avatarDataUri = avatarDataUri,
        version = version,
        serverSeq = serverSeq,
        updatedAtUtc = updatedAtUtc,
        deletedAtUtc = deletedAtUtc,
    )
}
