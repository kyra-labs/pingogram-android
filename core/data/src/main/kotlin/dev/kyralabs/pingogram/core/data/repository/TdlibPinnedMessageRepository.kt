package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toInteractionInfo
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.data.mapper.toMessageContent
import dev.kyralabs.pingogram.core.data.mapper.toTdMessageTopic
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.PinnedMessages
import dev.kyralabs.pingogram.core.domain.repository.PinnedMessageRepository
import dev.kyralabs.pingogram.core.domain.repository.PinnedMessageRepository.Companion.MAX_PINNED
import dev.kyralabs.pingogram.core.domain.repository.PinnedMessageRepository.Companion.PAGE_SIZE
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [PinnedMessageRepository] on TDLib, without a cache: TDLib introduces no pinned messages by updates, so each
 * collection asks for them (`searchChatMessages` with `searchMessagesFilterPinned`) and then follows the chat's
 * updates.
 *
 * - **Order**: the collection subscribes to the updates before it asks, and applies those that arrive meanwhile after
 *   the answer, one at a time in TDLib's order. Each sets a state rather than changing one, so applying one the
 *   answer already reflects is harmless.
 * - **Updates**: `updateMessageIsPinned` adds a message (fetched with `getMessage`, kept only if it is still pinned
 *   then) or removes one; `updateDeleteMessages` removes deleted ones (not those TDLib only unloaded from its memory,
 *   which stay pinned); `updateMessageContent` and `updateMessageEdited` keep the bar's preview current.
 * - **Topics**: the pins of a forum topic or message thread are searched there; a new pin joins them only if it is
 *   in it.
 * - **Pages** ([pinnedPages]): each older page is searched from TDLib's `next_from_message_id`, in the same collection
 *   as the updates, so they apply to every page loaded; `updateMessageInteractionInfo` keeps the page's reactions
 *   current, which the bar does not show.
 * - A failed answer reads as no pinned messages, which only hides the bar.
 */
@AccountScoped
class TdlibPinnedMessageRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        @ApplicationScope private val scope: CoroutineScope,
    ) : PinnedMessageRepository {
        override fun pinnedMessages(
            chatId: Long,
            topic: MessageTopic?,
        ): Flow<ImmutableList<Message>> =
            pinnedMessagesOrError(chatId, topic).map { it.getOrNull() ?: persistentListOf() }.distinctUntilChanged()

        override fun pinnedMessagesOrError(
            chatId: Long,
            topic: MessageTopic?,
        ): Flow<Outcome<ImmutableList<Message>>> =
            channelFlow<Outcome<ImmutableList<Message>>> {
                val updates = Channel<TdApi.Update>(Channel.UNLIMITED)
                // UNDISPATCHED: subscribed before the request below is sent, so no update falls in between.
                launch(start = CoroutineStart.UNDISPATCHED) {
                    client.updateRouter(scope).updates(PIN_UPDATES).collect {
                        if (it.pinsChatId() == chatId) updates.send(it)
                    }
                }
                val loaded = load(chatId, topic)
                send(loaded)
                var pinned = loaded.getOrNull() ?: persistentListOf()
                for (update in updates) {
                    pinned = applying(pinned, update, topic)
                    send(Outcome.Success(pinned))
                }
            }.distinctUntilChanged()

        override fun pinnedPages(
            chatId: Long,
            topic: MessageTopic?,
            loadOlder: Flow<Unit>,
        ): Flow<Outcome<PinnedMessages>> =
            channelFlow<Outcome<PinnedMessages>> {
                val events = Channel<Any>(Channel.UNLIMITED)
                // UNDISPATCHED: subscribed before the request below is sent, so no update falls in between.
                launch(start = CoroutineStart.UNDISPATCHED) {
                    client.updateRouter(scope).updates(PAGE_UPDATES).collect {
                        if (it.pinsChatId() == chatId) events.send(it)
                    }
                }
                launch(start = CoroutineStart.UNDISPATCHED) { loadOlder.collect { events.send(LoadOlder) } }
                val first = search(chatId, topic, fromMessageId = 0)
                send(first.map { it.pins })
                // A failed first load stays the answer: the page tries again by collecting this anew.
                var page =
                    first.getOrNull() ?: run {
                        coroutineContext.cancelChildren()
                        return@channelFlow
                    }
                for (event in events) {
                    page =
                        when {
                            event is TdApi.Update -> page.applying(event, topic)
                            page.reachedOldest -> page
                            else -> search(chatId, topic, page.nextFromMessageId).getOrNull()?.let(page::adding) ?: page
                        }
                    send(Outcome.Success(page.pins))
                }
            }.distinctUntilChanged()

        override suspend fun unpinAll(chatId: Long): Outcome<Unit> =
            client.request(TdApi.UnpinAllChatMessages(chatId)).map {}

        /** The newest [MAX_PINNED] pinned messages (of [topic], if not null), newest first, or why TDLib failed. */
        private suspend fun load(
            chatId: Long,
            topic: MessageTopic?,
        ): Outcome<PersistentList<Message>> {
            val filter = TdApi.SearchMessagesFilterPinned()
            val search = TdApi.SearchChatMessages(chatId, topic?.toTdMessageTopic(), "", null, 0, 0, MAX_PINNED, filter)
            return client.request(search).map { found ->
                found.messages
                    .filterNotNull()
                    .map { it.toMessage() }
                    .sortedByDescending { it.id }
                    .toPersistentList()
            }
        }

        /** [PAGE_SIZE] pinned messages (of [topic], if not null) from [fromMessageId] back (0: the newest). */
        private suspend fun search(
            chatId: Long,
            topic: MessageTopic?,
            fromMessageId: Long,
        ): Outcome<Page> {
            val filter = TdApi.SearchMessagesFilterPinned()
            val search =
                TdApi.SearchChatMessages(
                    chatId,
                    topic?.toTdMessageTopic(),
                    "",
                    null,
                    fromMessageId,
                    0,
                    PAGE_SIZE,
                    filter,
                )
            return client.request(search).map { found ->
                Page(
                    messages =
                        found.messages
                            .filterNotNull()
                            .map { it.toMessage() }
                            .sortedByDescending { it.id }
                            .toPersistentList(),
                    totalCount = found.totalCount,
                    nextFromMessageId = found.nextFromMessageId,
                )
            }
        }

        /** [this] page after [update]: its pins as [applying] changes them, the total by as many, the reactions. */
        private suspend fun Page.applying(
            update: TdApi.Update,
            topic: MessageTopic?,
        ): Page {
            val changed =
                if (update is TdApi.UpdateMessageInteractionInfo) {
                    val info = update.interactionInfo?.toInteractionInfo()
                    messages.editing(update.messageId) { it.copy(interactionInfo = info) }
                } else {
                    applying(messages, update, topic)
                }
            val total = (totalCount + changed.size - messages.size).coerceAtLeast(changed.size)
            return copy(messages = changed, totalCount = total)
        }

        private suspend fun applying(
            pinned: PersistentList<Message>,
            update: TdApi.Update,
            topic: MessageTopic?,
        ): PersistentList<Message> =
            when (update) {
                is TdApi.UpdateMessageIsPinned -> {
                    val message =
                        if (update.isPinned) {
                            client.request(TdApi.GetMessage(update.chatId, update.messageId)).getOrNull()
                        } else {
                            null
                        }
                    val rest = pinned.removingAll { it.id == update.messageId }
                    val mapped = message?.takeIf { it.isPinned }?.toMessage()
                    if (mapped != null && (topic == null || mapped.topic == topic)) rest.inserting(mapped) else rest
                }

                is TdApi.UpdateDeleteMessages -> {
                    if (update.fromCache) pinned else pinned.removingAll { it.id in update.messageIds }
                }

                is TdApi.UpdateMessageContent -> {
                    pinned.editing(update.messageId) { message ->
                        message.copy(
                            content = update.newContent.toMessageContent(message.sender, message.isChannelPost),
                        )
                    }
                }

                is TdApi.UpdateMessageEdited -> {
                    pinned.editing(update.messageId) { it.copy(editDate = update.editDate.toLong()) }
                }

                else -> {
                    pinned
                }
            }
    }

/** The pins loaded for the page, newest first, and where TDLib's next older page starts (0: none is left). */
private data class Page(
    val messages: PersistentList<Message>,
    val totalCount: Int,
    val nextFromMessageId: Long,
) {
    val reachedOldest: Boolean get() = nextFromMessageId == 0L

    val pins: PinnedMessages get() = PinnedMessages(messages, totalCount.coerceAtLeast(messages.size), reachedOldest)

    /** [this] with the [older] page after it, a pin both hold once, and where the next one starts. */
    fun adding(older: Page): Page {
        val known = messages.mapTo(HashSet()) { it.id }
        val added = older.messages.filterNot { it.id in known }
        return Page(
            // A pin added since may already sit among the older ones: by id, newest first, as TDLib orders them.
            messages = (messages + added).sortedByDescending { it.id }.toPersistentList(),
            totalCount = older.totalCount,
            nextFromMessageId = older.nextFromMessageId,
        )
    }
}

/** A request of the page for its next older pins. */
private data object LoadOlder

/** The updates [pinsChatId] reads. */
private val PIN_UPDATES =
    setOf(
        TdApi.UpdateDeleteMessages::class,
        TdApi.UpdateMessageContent::class,
        TdApi.UpdateMessageEdited::class,
        TdApi.UpdateMessageIsPinned::class,
    )

/** The updates [pinsChatId] reads for the page: the bar's, and the reactions it shows. */
private val PAGE_UPDATES = PIN_UPDATES + TdApi.UpdateMessageInteractionInfo::class

/** The chat whose pinned messages [this] can change; null for other updates. */
private fun TdApi.Update.pinsChatId(): Long? =
    when (this) {
        is TdApi.UpdateMessageIsPinned -> chatId
        is TdApi.UpdateDeleteMessages -> chatId
        is TdApi.UpdateMessageContent -> chatId
        is TdApi.UpdateMessageEdited -> chatId
        is TdApi.UpdateMessageInteractionInfo -> chatId
        else -> null
    }

/** [this] (newest first) with [message] in its place by id. */
private fun PersistentList<Message>.inserting(message: Message): PersistentList<Message> {
    val index = indexOfFirst { it.id < message.id }
    return if (index < 0) adding(message) else addingAt(index, message)
}

private inline fun PersistentList<Message>.editing(
    id: Long,
    edit: (Message) -> Message,
): PersistentList<Message> {
    val index = indexOfFirst { it.id == id }
    return if (index < 0) this else replacingAt(index, edit(get(index)))
}
