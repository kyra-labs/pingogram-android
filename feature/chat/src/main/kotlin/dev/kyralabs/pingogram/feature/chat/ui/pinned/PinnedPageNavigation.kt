package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.MessageTopic

/**
 * Where the pinned messages page goes: back to the conversation ([onBack], also after a jump to a message), the media
 * viewer ([onOpenMedia]), and, above the page, a profile ([onOpenProfile]), a chat ([onOpenChat]), a chat at a
 * message ([onOpenMessage]) that a pinned message names, or its thread of comments or replies ([onOpenThread]).
 */
internal class PinnedPageNavigation(
    val onBack: () -> Unit,
    val onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
    val onOpenProfile: (userId: Long) -> Unit,
    val onOpenChat: (chatId: Long) -> Unit,
    val onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
    val onOpenThread: (chatId: Long, topic: MessageTopic) -> Unit,
)
