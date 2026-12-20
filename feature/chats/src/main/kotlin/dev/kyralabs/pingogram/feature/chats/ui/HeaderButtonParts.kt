package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.opensHeaderPage

/** What the header's buttons that come and go show and do, for their buttons and their menu items alike. */
internal class HeaderButtonParts(
    val hiddenArchive: ArchiveEntry?,
    val summary: () -> ChatListSummary,
    private val actions: ChatListHeaderActions?,
    private val onOpenArchive: () -> Unit,
    val onMarkAllMentionsRead: () -> Unit,
) {
    /** What [item]'s button does on a tap. */
    fun open(item: HeaderButton): () -> Unit =
        when (item) {
            HeaderButton.Archive -> onOpenArchive
            HeaderButton.Mentions -> ({ actions?.openMentions?.invoke() })
            HeaderButton.Drafts -> ({ actions?.openDrafts?.invoke() })
            HeaderButton.Unanswered -> ({ actions?.openUnanswered?.invoke() })
            HeaderButton.Downloads -> ({ actions?.openDownloads?.invoke() })
            HeaderButton.Proxy -> ({ actions?.openProxies?.invoke() })
        }

    /** Opens [item]'s page from the menu, so it grows out of "More options" rather than out of its hidden button. */
    fun openFromMenu(item: HeaderButton) {
        val page = item.page
        if (page == null) open(item)() else opensHeaderPage(page, open(item), fromMenu = true)()
    }

    /** [item]'s count: the archive's unread chats and the chats with unread mentions; none for the others. */
    fun count(item: HeaderButton): Int =
        when (item) {
            HeaderButton.Archive -> hiddenArchive?.unreadCount ?: 0
            HeaderButton.Mentions -> summary().mentionChats
            else -> 0
        }
}
