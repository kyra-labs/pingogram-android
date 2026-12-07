package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.UnreadChatCount
import dev.kyralabs.pingogram.core.domain.model.UnreadMessageCount
import kotlinx.coroutines.flow.Flow

/**
 * The unread counts of the chat lists as the app shows them: TDLib's ([ChatRepository.unreadChatCount],
 * [ChatRepository.unreadMessageCount]) less the locked chats of each list, open or not, as the chat list leaves
 * them out (`docs/adr/0029-locked-chats.md`, Counts). Every count the app shows comes from here.
 */
interface ChatCountRepository {
    /** How many chats of [list] are unread, without the locked ones; then every change. */
    fun unreadChatCount(list: ChatListType): Flow<UnreadChatCount>

    /** How many messages of [list]'s chats are unread, without the locked chats' messages; then every change. */
    fun unreadMessageCount(list: ChatListType): Flow<UnreadMessageCount>
}
