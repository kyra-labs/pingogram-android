package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData

/** A private chat of [newest] short messages, "Message 1, short" the oldest; odd ones come in, even ones went out. */
internal fun plainConversation(
    newest: Int,
    canBeSaved: Boolean = true,
    canReply: Boolean = true,
): ChatUiState {
    val messages =
        (newest downTo 1).map { id ->
            ChatPreviewData
                .bubble(id.toLong(), "Message $id, short", time = "9:41 AM", isOutgoing = id % 2 == 0)
                .copy(canBeSaved = canBeSaved)
        }
    return ChatPreviewData.privateChat.copy(
        content = ChatPreviewData.content(*messages.toTypedArray()),
        shortcuts = MessageShortcuts(canReply = canReply, canCopy = true),
    )
}
