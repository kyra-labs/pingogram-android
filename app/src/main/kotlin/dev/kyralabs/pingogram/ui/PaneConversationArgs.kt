package dev.kyralabs.pingogram.ui

import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.feature.chat.navigation.ChatPane

/**
 * What the Chats tab's conversation is drawn with where it shows, over the list or beside it: which [opening] of the
 * pane it is ([ChatOverList.opening]), its chat [chatId], at [messageId] or in topic [topicId] if not null, whether
 * that is the user's own [savedMessages], what the two places differ in ([onBack], [onLeft], [focusComposer] and
 * [modifier]), and what it opens elsewhere ([links]).
 */
internal data class PaneConversationArgs(
    val opening: Int,
    val chatId: Long,
    val messageId: Long?,
    val topicId: Int?,
    val savedMessages: Boolean,
    val onBack: (() -> Unit)?,
    val onLeft: () -> Unit,
    val links: Links,
    val focusComposer: Boolean = false,
    val modifier: Modifier = Modifier,
) {
    /** What the conversation opens elsewhere, as [ChatPane] says. */
    data class Links(
        val onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
        val onOpenChat: (chatId: Long) -> Unit,
        val onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
        val onOpenProfile: (userId: Long) -> Unit,
        val onOpenChatInfo: (chatId: Long) -> Unit,
        val onOpenScheduledMessages: (chatId: Long) -> Unit,
        val onOpenWallpaper: ((chatId: Long) -> Unit)?,
        val onOpenMiniApp: ((MiniAppRoute) -> Unit)?,
    )
}
