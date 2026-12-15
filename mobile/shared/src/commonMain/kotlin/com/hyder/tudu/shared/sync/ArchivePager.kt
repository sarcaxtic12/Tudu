package com.hyder.tudu.shared.sync

import kotlinx.serialization.json.JsonObject

data class ArchivePageState(
    val domain: ArchiveDomain,
    val items: List<JsonObject> = emptyList(),
    val nextCursor: ArchiveCursorDto? = null,
    val hasMore: Boolean = true,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * Composite keyset (logical_date DESC, id DESC) archive pager for seamlessly browsing
 * history older than the 90-day local Room window, with offline fallback state.
 */
class ArchivePager(
    private val api: TuduSyncApiClient,
    private val domain: ArchiveDomain,
    private val pageSize: Int = 50,
    private val initialCursorDate: String? = null,
) {
    var state: ArchivePageState = ArchivePageState(
        domain = domain,
        nextCursor = initialCursorDate?.let { ArchiveCursorDto(logicalDate = it, id = MAX_UUID) },
    )
        private set

    fun reset() {
        state = ArchivePageState(
            domain = domain,
            nextCursor = initialCursorDate?.let { ArchiveCursorDto(logicalDate = it, id = MAX_UUID) },
        )
    }

    fun close() {
        api.close()
    }

    private companion object {
        const val MAX_UUID = "ffffffff-ffff-ffff-ffff-ffffffffffff"
    }

    suspend fun loadNextPage(): ArchivePageState {
        if (!state.hasMore) return state
        return try {
            val page = api.getArchivePage(
                domain = domain,
                cursorDate = state.nextCursor?.logicalDate,
                cursorId = state.nextCursor?.id,
                limit = pageSize,
            )
            state = state.copy(
                items = state.items + page.items,
                nextCursor = page.nextCursor,
                hasMore = page.hasMore,
                isOffline = false,
                errorMessage = null,
            )
            state
        } catch (e: SyncAuthException) {
            state = state.copy(isOffline = false, errorMessage = e.message)
            state
        } catch (e: Exception) {
            state = state.copy(isOffline = true, errorMessage = e.message ?: "Offline")
            state
        }
    }
}
