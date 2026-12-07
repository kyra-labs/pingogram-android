package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.UnreadChatCount
import dev.kyralabs.pingogram.core.domain.model.UnreadMessageCount
import dev.kyralabs.pingogram.core.domain.model.without
import dev.kyralabs.pingogram.core.domain.repository.ChatCountRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [ChatCountRepository] on TDLib's counts ([ChatRepository]) less the locked chats ([ChatLockRepository]) in each list,
 * by the lists they belong to ([Chat.lists]). Each locked chat TDLib has not announced yet is read once with
 * `getChat` (offline) when the locks change, so that a chat no list has loaded is left out too. A count's update costs
 * a pass over the locked chats, a handful; an account without any does no more than before.
 */
@AccountScoped
class TdlibChatCountRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        private val chatRepository: ChatRepository,
        chatLock: ChatLockRepository,
        @ApplicationScope scope: CoroutineScope,
    ) : ChatCountRepository {
        /** The locked chats TDLib knows, then each change of one; shared by every count read meanwhile. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val lockedChats: Flow<Collection<Chat>> =
            chatLock.lockedChatIds
                .distinctUntilChanged()
                .flatMapLatest { ids -> if (ids.isEmpty()) flowOf(emptyList()) else known(ids) }
                .shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

        override fun unreadChatCount(list: ChatListType): Flow<UnreadChatCount> =
            combine(chatRepository.unreadChatCount(list), lockedChats) { count, locked -> count.without(locked, list) }
                .distinctUntilChanged()

        override fun unreadMessageCount(list: ChatListType): Flow<UnreadMessageCount> =
            combine(
                chatRepository.unreadMessageCount(list),
                lockedChats,
            ) { count, locked -> count.without(locked, list) }
                .distinctUntilChanged()

        /** The chats [ids] as TDLib knows them; those it has not announced are asked for, and join once it does. */
        private fun known(ids: Set<Long>): Flow<Collection<Chat>> =
            channelFlow {
                val chats = chatRepository.chats(ids)
                launch {
                    // TDLib announces the chat (updateNewChat) before it answers; a deleted chat has nothing to count.
                    (ids - chats.first().keys).forEach { client.requestWhenReady(TdApi.GetChat(it)) }
                }
                chats.collect { send(it.values) }
            }
    }
