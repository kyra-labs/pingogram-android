package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.PinnedMessages
import dev.kyralabs.pingogram.core.domain.repository.HiddenPinsRepository
import dev.kyralabs.pingogram.core.domain.repository.PinnedMessageRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The pinned messages of each chat in memory, newest first, and every [unpinAll] call. */
class FakePinnedMessageRepository : PinnedMessageRepository {
    val pins = MutableStateFlow<Map<Long, List<Message>>>(emptyMap())

    val unpinnedAll = mutableListOf<Long>()

    /** Pins [messages] in chat [chatId], replacing its pins; newest first as the repository gives them. */
    fun setPinned(
        chatId: Long,
        vararg messages: Message,
    ) {
        pins.value += chatId to messages.sortedByDescending { it.id }
    }

    /** The topic of every [pinnedMessages] call. */
    val topics = mutableListOf<MessageTopic?>()

    override fun pinnedMessages(
        chatId: Long,
        topic: MessageTopic?,
    ): Flow<ImmutableList<Message>> {
        topics += topic
        return pins.map { it[chatId].orEmpty().toImmutableList() }.distinctUntilChanged()
    }

    /** What loading answers for the page: the pins, or this error while it is set. */
    val loadError = MutableStateFlow<DomainError?>(null)

    override fun pinnedMessagesOrError(
        chatId: Long,
        topic: MessageTopic?,
    ): Flow<Outcome<ImmutableList<Message>>> {
        topics += topic
        return combine(pins, loadError) { pins, error ->
            if (error != null) Outcome.Failure(error) else Outcome.Success(pins[chatId].orEmpty().toImmutableList())
        }.distinctUntilChanged()
    }

    /** Telegram's total for the page while set, with older pins left to load; null: all of them are loaded. */
    val pageTotal = MutableStateFlow<Int?>(null)

    /** How many times the page asked for older pins. */
    var olderRequests = 0
        private set

    /** The page's pins as [pinnedMessagesOrError] gives them, in one page unless [pageTotal] says more are left. */
    override fun pinnedPages(
        chatId: Long,
        topic: MessageTopic?,
        loadOlder: Flow<Unit>,
    ): Flow<Outcome<PinnedMessages>> =
        channelFlow {
            launch { loadOlder.collect { olderRequests++ } }
            combine(pinnedMessagesOrError(chatId, topic), pageTotal) { loaded, total ->
                loaded.map { PinnedMessages(it, total ?: it.size, reachedOldest = total == null) }
            }.collect { send(it) }
        }

    var onUnpinAll: suspend (Long) -> Outcome<Unit> = { Outcome.Success(Unit) }

    override suspend fun unpinAll(chatId: Long): Outcome<Unit> {
        unpinnedAll += chatId
        return onUnpinAll(chatId)
    }
}

/** The hidden bars in memory, and what hiding answers. */
class FakeHiddenPinsRepository : HiddenPinsRepository {
    val hidden = MutableStateFlow<Map<Long, Long>>(emptyMap())

    var onHide: suspend (Long, Long) -> Outcome<Unit> = { chatId, messageId ->
        hidden.value += chatId to messageId
        Outcome.Success(Unit)
    }

    override fun hiddenUpTo(
        chatId: Long,
        topic: MessageTopic?,
    ): Flow<Long?> = hidden.map { it[chatId] }.distinctUntilChanged()

    override suspend fun hide(
        chatId: Long,
        messageId: Long,
        topic: MessageTopic?,
    ): Outcome<Unit> = onHide(chatId, messageId)
}
