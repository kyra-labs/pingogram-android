package dev.kyralabs.pingogram.core.domain.model

/**
 * This count of [list] less [chats] that belong to it ([Chat.lists]), each where it meets the count's rule: a chat is
 * unread with unread messages or marked as unread, unmuted unless [Chat.isMuted]. Never below 0, as TDLib's count and
 * a chat's own change come in separate updates (`docs/adr/0029-locked-chats.md`, Counts).
 */
fun UnreadChatCount.without(
    chats: Collection<Chat>,
    list: ChatListType,
): UnreadChatCount {
    val inList = chats.filter { list in it.lists }
    if (inList.isEmpty()) return this
    val unread = inList.filter { it.unreadCount > 0 || it.isMarkedAsUnread }
    val marked = inList.filter { it.isMarkedAsUnread }
    return UnreadChatCount(
        totalCount = totalCount less inList.size,
        unreadCount = unreadCount less unread.size,
        unreadUnmutedCount = unreadUnmutedCount less unread.count { !it.isMuted },
        markedAsUnreadCount = markedAsUnreadCount less marked.size,
        markedAsUnreadUnmutedCount = markedAsUnreadUnmutedCount less marked.count { !it.isMuted },
    )
}

/** This count of [list]'s unread messages less those of [chats] that belong to it, never below 0; see the above. */
fun UnreadMessageCount.without(
    chats: Collection<Chat>,
    list: ChatListType,
): UnreadMessageCount {
    val inList = chats.filter { list in it.lists }
    if (inList.isEmpty()) return this
    return UnreadMessageCount(
        unreadCount = unreadCount less inList.sumOf { it.unreadCount },
        unreadUnmutedCount = unreadUnmutedCount less inList.filterNot { it.isMuted }.sumOf { it.unreadCount },
    )
}

private infix fun Int.less(other: Int): Int = (this - other).coerceAtLeast(0)
