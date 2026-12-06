package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.feature.chats.ui.keyword.KeywordAlertChats
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

/**
 * The chats [ChatListViewModel] shows: a list's, and the main and archived ones its header and archive row read, all
 * without locked chats (docs/adr/0029-locked-chats.md), which never show here, open or not: they have a list of their
 * own. The main and archived chats are each worked out once in [scope], for all that read them.
 */
internal class ChatListSources(
    private val chatRepository: ChatRepository,
    chatLock: ChatLockRepository,
    private val keywordChats: KeywordAlertChats,
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
) {
    val lockedChatIds: Flow<Set<Long>> = chatLock.lockedChatIds.distinctUntilChanged()

    /** The main list's chats that show: the list on its tab, the header's mentions and Drafts. */
    val visibleMain: Flow<List<Chat>> =
        chatRepository.chatList(ChatListType.Main).without(lockedChatIds).sharedIn(scope, dispatcher)

    /** The archive's chats that show: the archive row, the header's Drafts, the archive's own list. */
    val visibleArchive: Flow<List<Chat>> =
        chatRepository.chatList(ChatListType.Archive).without(lockedChatIds).sharedIn(scope, dispatcher)

    /** Whether a chat that shows, main or archived, has a draft: the header's Drafts button. */
    val hasDrafts: Flow<Boolean> =
        combine(visibleMain.anyDraft(), visibleArchive.anyDraft()) { main, archive -> main || archive }
            .distinctUntilChanged()

    /** [list]'s chats that show: TDLib's, or for the "Keyword alerts" tab those with a match ([KeywordAlertChats]). */
    fun visible(list: ChatListType): Flow<List<Chat>> =
        when (list) {
            ChatListType.Main -> visibleMain
            ChatListType.Archive -> visibleArchive
            ChatListViewModel.KEYWORD_ALERTS_LIST -> keywordChats.chats.without(lockedChatIds)
            else -> chatRepository.chatList(list).without(lockedChatIds)
        }
}

/**
 * This flow run once, on [dispatcher], for every state of [ChatListViewModel] that reads it (the list, the folders
 * beside it, the tabs, the view model's own collectors), while any does; forgotten when none does, so a state that
 * comes back never starts from a stale value.
 */
internal fun <T> Flow<T>.sharedIn(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
): Flow<T> = flowOn(dispatcher).shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

/** These chats without those of [locked]. */
private fun Flow<List<Chat>>.without(locked: Flow<Set<Long>>): Flow<List<Chat>> =
    combine(this, locked) { chats, ids -> if (ids.isEmpty()) chats else chats.filterNot { it.id in ids } }

/** Whether one of these chats has a draft the list shows ([shownDraft]). */
private fun Flow<List<Chat>>.anyDraft(): Flow<Boolean> =
    map { chats -> chats.any { it.shownDraft != null } }.distinctUntilChanged()
