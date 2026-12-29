package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.MessageIdChange
import kotlinx.coroutines.flow.Flow

/**
 * The media this device sends, for the media viewer (`REQUIREMENTS.md` FR-C10), which may be open on them when they
 * are sent.
 */
interface OutgoingMediaRepository {
    /**
     * The messages of chat [chatId] that get another id, for as long as it is collected: one opened while this device
     * sends it has a temporary id, which means nothing any more once it was sent, or could not be.
     */
    fun changedIds(chatId: Long): Flow<MessageIdChange>

    /**
     * Keeps the files at [paths], which the viewer shows, until as many calls of [release]: a picture this device is
     * sending is shown from its copy of it, which would be deleted once it was sent, and downloaded again. Files that
     * are no such copies stay anyway. Returns at once.
     */
    fun hold(paths: Collection<String>)

    /** Ends a [hold] of [paths]. Returns at once. */
    fun release(paths: Collection<String>)
}
