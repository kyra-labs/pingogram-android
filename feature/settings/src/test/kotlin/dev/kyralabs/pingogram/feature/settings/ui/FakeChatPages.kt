package dev.kyralabs.pingogram.feature.settings.ui

import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/**
 * Has [client] answer as TDLib does for an account whose [main] list and [archive] hold chats not loaded yet, besides
 * those [loaded]: `loadChats` announces the next chat of a list, one a page, then answers 404; a search finds every
 * chat with the query in its title, those not loaded yet only on the server, and TDLib says which list such a chat is
 * in only after it answered.
 */
class FakeChatPages(
    private val client: FakeTdlibClient,
    private val scope: CoroutineScope,
    main: List<TdApi.Chat> = emptyList(),
    archive: List<TdApi.Chat> = emptyList(),
    loaded: List<TdApi.Chat> = emptyList(),
) {
    private val waiting =
        mapOf(TdApi.ChatListMain.CONSTRUCTOR to main, TdApi.ChatListArchive.CONSTRUCTOR to archive)
            .mapValues { ArrayDeque(it.value) }
    private val chats = (loaded + main + archive).associateBy { it.id }

    init {
        client.on(TdApi.LoadChats::class) { request -> load(request.chatList) }
        client.on(TdApi.SearchChats::class) { request -> found(chats.values - unloaded(), request.query) }
        client.on(TdApi.SearchChatsOnServer::class) { request -> foundOnServer(request.query) }
        client.on(TdApi.GetChat::class) { request ->
            chats[request.chatId]?.let { chat ->
                announce(chat)
                TdResult.Success(chat)
            } ?: TdResult.Failure(TdError(400, "Chat not found"))
        }
    }

    private suspend fun load(list: TdApi.ChatList): TdResult<TdApi.Ok> {
        val page = waiting[list.constructor]
        val chat = page?.firstOrNull() ?: return TdResult.Failure(TdError(404, "Not Found"))
        announce(chat)
        page.removeFirst()
        client.emit(TdApi.UpdateChatAddedToList(chat.id, list))
        client.emit(TdApiFixtures.updateChatPosition(chat.id, TdApiFixtures.chatPosition(list, order = 1)))
        return TdResult.Success(TdApi.Ok())
    }

    private suspend fun foundOnServer(query: String): TdResult<TdApi.Chats> {
        waiting.forEach { (list, unloaded) ->
            unloaded.filter { it.has(query) }.forEach { chat ->
                announce(chat)
                val chatList =
                    if (list == TdApi.ChatListMain.CONSTRUCTOR) TdApi.ChatListMain() else TdApi.ChatListArchive()
                scope.launch { client.emit(TdApi.UpdateChatAddedToList(chat.id, chatList)) }
            }
        }
        return found(chats.values, query)
    }

    /** `updateNewChat` of [chat], in no list yet. */
    private suspend fun announce(chat: TdApi.Chat) {
        if (chat !in unloaded()) return
        chat.positions = arrayOf()
        chat.chatLists = arrayOf()
        client.emit(TdApiFixtures.updateNewChat(chat))
    }

    private fun unloaded() = waiting.values.flatten()

    private fun found(
        chats: Collection<TdApi.Chat>,
        query: String,
    ): TdResult<TdApi.Chats> {
        val ids = chats.filter { it.has(query) }.map { it.id }
        return TdResult.Success(TdApi.Chats(ids.size, ids.toLongArray()))
    }

    private fun TdApi.Chat.has(query: String) = title.contains(query, ignoreCase = true)
}
