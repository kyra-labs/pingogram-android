package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.DownloadsPage
import kotlinx.coroutines.flow.Flow

/**
 * TDLib's own list of the files the user downloads (`REQUIREMENTS.md` "Downloads", `docs/ARCHITECTURE.md`, Files and
 * media): kept by TDLib across restarts, across chats, newest first. Only files the user downloads with a tap go on it
 * ([add]); what downloads by itself does not. Nothing is cached here; [changes] says what changes while collected.
 */
interface DownloadsRepository {
    /** The page of [filter]'s files that starts at [offset] (empty: the newest). */
    suspend fun page(
        filter: DownloadsFilter,
        offset: String = "",
        limit: Int = PAGE_SIZE,
    ): Outcome<DownloadsPage>

    /** Files added, finished, paused, resumed and removed, as they happen; hot, without replay. */
    val changes: Flow<DownloadsChange>

    /** Puts file [fileId] of message [messageId] in chat [chatId] on the list and starts downloading it. */
    suspend fun add(
        fileId: Int,
        chatId: Long,
        messageId: Long,
    ): Outcome<Unit>

    /** Pauses or resumes each of [fileIds]; fails with the first refusal, after trying them all. */
    suspend fun setPaused(
        fileIds: Collection<Int>,
        paused: Boolean,
    ): Outcome<Unit>

    /** Pauses or resumes every download of the list. */
    suspend fun setAllPaused(paused: Boolean): Outcome<Unit>

    /**
     * Takes each of [fileIds] off the list; with [deleteFromPhone], also deletes it from TDLib's cache, a running
     * download stopping. Fails with the first refusal, after trying them all.
     */
    suspend fun remove(
        fileIds: Collection<Int>,
        deleteFromPhone: Boolean,
    ): Outcome<Unit>

    /** Takes every downloaded file off the list, deleting it from TDLib's cache too with [deleteFromPhone]. */
    suspend fun clearDownloaded(deleteFromPhone: Boolean): Outcome<Unit>

    companion object {
        const val PAGE_SIZE = 50
    }
}
