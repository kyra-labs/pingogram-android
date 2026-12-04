package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.UnreadChatCount
import kotlinx.collections.immutable.toImmutableList

// What ChatListViewModel builds the archive row from.

/**
 * The archive row for the archive's [count] and the archived chats loaded so far ([chats], in TDLib's order); null
 * while the archive has no chats. TDLib's count is an estimate, and may come after the first chats.
 */
internal fun archiveEntry(
    count: UnreadChatCount,
    chats: List<Chat>,
): ArchiveEntry? {
    val chatCount = maxOf(count.totalCount, chats.size)
    if (chatCount == 0) return null
    val titles =
        chats
            .asSequence()
            .map { it.title }
            .filter { it.isNotBlank() }
            .take(ARCHIVE_ROW_TITLES)
            .toImmutableList()
    return ArchiveEntry(chatCount, titles, count.unreadCount)
}

/** How many archived chats the archive row names: as many as fit on its line. */
private const val ARCHIVE_ROW_TITLES = 3
