package dev.kyralabs.pingogram.feature.chat.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageNavigation
import dev.kyralabs.pingogram.core.navigation.ChatRoute as ChatDestination
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesRoute as PinnedMessagesScreenRoute

/**
 * Adds the page of a conversation's pinned messages, [PinnedMessagesRoute] (`docs/DESIGN_SYSTEM.md` §6 "Pinned messages
 * bar"), to the graph: pushed above the conversation whose bar opens it, also from the Chats tab's detail pane, with
 * the shared axis on X. [onBack] leaves it, also after a jump to a message; [onOpenMedia] opens a tapped photo, video
 * or GIF in the media viewer; [onOpenProfile], [onOpenChat] and [onOpenMessage] open, above it, the profile, chat or
 * message a pinned message names, and [onOpenThread] its thread of comments or replies.
 */
fun NavGraphBuilder.pinnedMessagesScreen(
    onBack: () -> Unit,
    onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
    onOpenProfile: (userId: Long) -> Unit,
    onOpenChat: (chatId: Long) -> Unit,
    onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
    onOpenThread: (ChatDestination) -> Unit,
) {
    val navigation =
        PinnedPageNavigation(onBack, onOpenMedia, onOpenProfile, onOpenChat, onOpenMessage) { chatId, topic ->
            onOpenThread(destinationOf(chatId, topic))
        }
    composable<PinnedMessagesRoute> { PinnedMessagesScreenRoute(navigation) }
}

/** Pushes the page [route] of a conversation's pinned messages, unless it is shown already. */
fun NavController.navigateToPinnedMessages(route: PinnedMessagesRoute) {
    navigate(route) { launchSingleTop = true }
}
