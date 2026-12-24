package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.OutgoingStatus

/**
 * The big [emoji] of message [messageId] in chat [chatId], which its sticker and its effects name each other by. Once
 * the message is edited it is another one.
 */
@Immutable
internal data class BigEmoji(
    val chatId: Long,
    val messageId: Long,
    val emoji: String,
    val isOutgoing: Boolean,
) {
    override fun toString() = "BigEmoji(…)"
}

/** The big emoji this bubble of chat [chatId] is; null for other content and for one not on Telegram yet. */
internal fun ChatItem.Bubble.bigEmoji(chatId: Long): BigEmoji? {
    val content = content as? MessageContent.AnimatedEmoji
    val isSent = schedule == null && status != OutgoingStatus.Pending && status != OutgoingStatus.Failed
    return content?.takeIf { isSent }?.let { BigEmoji(chatId, id, it.emoji, isOutgoing) }
}
