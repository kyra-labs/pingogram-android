package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.PinnedMessages
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow

/**
 * The pinned messages of a chat, for the conversation's pinned messages bar (`REQUIREMENTS.md` FR-C9). Pinning and
 * unpinning one message are message actions (`MessageActionRepository.pin`, `unpin`).
 */
interface PinnedMessageRepository {
    /**
     * The pinned messages of chat [chatId] (of its forum topic or message thread [topic], if not null), newest first,
     * once they are loaded, then every change for as long as it is collected: a message pinned or unpinned on any
     * device, deleted or edited. Each collection loads them again; at most the newest [MAX_PINNED] come. A load that
     * fails reads as none.
     */
    fun pinnedMessages(
        chatId: Long,
        topic: MessageTopic? = null,
    ): Flow<ImmutableList<Message>>

    /**
     * As [pinnedMessages], but a load that fails says why (a `DomainError`) instead of reading as none, for the page of
     * every pinned message; the changes after it follow as successes.
     */
    fun pinnedMessagesOrError(
        chatId: Long,
        topic: MessageTopic? = null,
    ): Flow<Outcome<ImmutableList<Message>>>

    /**
     * The pinned messages of chat [chatId] (of its forum topic or message thread [topic], if not null) for the page
     * that lists them all, as the conversation's history pages in: the newest [PAGE_SIZE] once loaded, then the next
     * [PAGE_SIZE] older ones each time [loadOlder] emits, until the oldest is in. Every change follows as in
     * [pinnedMessages], and so do the messages' reactions, which the page shows; Telegram's total follows the pins
     * pinned and unpinned. A first load that fails says why; an older page that fails leaves the pins as they are, and
     * the next [loadOlder] asks for it again.
     */
    fun pinnedPages(
        chatId: Long,
        topic: MessageTopic?,
        loadOlder: Flow<Unit>,
    ): Flow<Outcome<PinnedMessages>>

    /** Unpins every pinned message of chat [chatId]; fails if the user may not, or with `DomainError.Network`. */
    suspend fun unpinAll(chatId: Long): Outcome<Unit>

    companion object {
        /** The pinned messages [pinnedMessages] loads at most, newest first (td_api.tl `searchChatMessages.limit`). */
        const val MAX_PINNED = 100

        /** The pinned messages each page of [pinnedPages] loads (td_api.tl `searchChatMessages.limit`). */
        const val PAGE_SIZE = 50
    }
}
