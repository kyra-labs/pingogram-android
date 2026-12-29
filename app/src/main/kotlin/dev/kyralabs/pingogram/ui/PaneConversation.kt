package dev.kyralabs.pingogram.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.feature.chat.navigation.ChatPane

/**
 * The Chats tab's [ChatPane] as movable content: it keeps all it holds as it moves between over the list and beside
 * it. Leave one place and take the other in one recomposition, as Compose drops what no place takes by its end. Moved
 * content is keyed from its own root, so only the [opening][PaneConversationArgs.opening] keeps the saved state of two
 * openings apart. The move relies on the `SharedTransitionLayout` around the whole app: both places then measure with
 * lookahead, and in one that does not, a list that once did no longer follows its scroll.
 */
@Composable
internal fun rememberPaneConversation(): @Composable (PaneConversationArgs) -> Unit =
    remember {
        movableContentOf { args: PaneConversationArgs ->
            // Traced here, as Compose disposes of moved content after the place it leaves.
            key(args.opening) { tracedDisposal(CloseChatTrace.TEARDOWN) { PaneConversation(args) } }
        }
    }

@Composable
private fun PaneConversation(args: PaneConversationArgs) {
    ChatPane(
        chatId = args.chatId,
        onBack = args.onBack,
        onOpenMedia = args.links.onOpenMedia,
        modifier = args.modifier,
        // The chat messages were forwarded to replaces this one, or is pushed with one pane.
        onOpenChat = args.links.onOpenChat,
        messageId = args.messageId,
        onOpenProfile = args.links.onOpenProfile,
        onOpenChatInfo = args.links.onOpenChatInfo,
        focusComposer = args.focusComposer,
        onOpenScheduledMessages = args.links.onOpenScheduledMessages,
        onOpenWallpaper = args.links.onOpenWallpaper,
        onOpenMessage = args.links.onOpenMessage,
        topicId = args.topicId,
        onOpenMiniApp = args.links.onOpenMiniApp,
        onLeft = args.onLeft,
        savedMessages = args.savedMessages,
        opening = args.opening,
    )
}
