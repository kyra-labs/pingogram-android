package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.feature.chats.ui.keyword.KeywordAlertChats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The chats [ChatListViewModel] shows: a list's, and the main and archived ones its header and archive row read, all
 * without locked chats (docs/adr/0029-locked-chats.md), which never show here, open or not: they have a list of their
 * own.
 */
internal class ChatListSources(
    private val chatRepository: ChatRepository,
    chatLock: ChatLockRepository,
    private val keywordChats: KeywordAlertChats,
) {
    val lockedChatIds: Flow<Set<Long>> = chatLock.lockedChatIds.distinctUntilChanged()

    /** The main list's chats that show. */
    val visibleMain: Flow<List<Chat>> = chatRepository.chatList(ChatListType.Main).without(lockedChatIds)

    /** The archive's chats that show. */
    val visibleArchive: Flow<List<Chat>> = chatRepository.chatList(ChatListType.Archive).without(lockedChatIds)

    /** Whether a chat that shows, main or archived, has a draft: the header's Drafts button. */
    val hasDrafts: Flow<Boolean> =
        combine(chatRepository.chatList(ChatListType.Main), chatRepository.chatList(ChatListType.Archive)) {
            main,
            archive,
            ->
            main + archive
        }.without(lockedChatIds)
            .map { chats -> chats.any { it.shownDraft != null } }
            .distinctUntilChanged()

    /** [list]'s chats that show: TDLib's, or for the "Keyword alerts" tab those with a match ([KeywordAlertChats]). */
    fun visible(list: ChatListType): Flow<List<Chat>> =
        if (list == ChatListViewModel.KEYWORD_ALERTS_LIST) {
            keywordChats.chats
        } else {
            chatRepository.chatList(list)
        }.without(lockedChatIds)
}

/** These chats without those of [locked]. */
private fun Flow<List<Chat>>.without(locked: Flow<Set<Long>>): Flow<List<Chat>> =
    combine(this, locked) { chats, ids -> if (ids.isEmpty()) chats else chats.filterNot { it.id in ids } }
