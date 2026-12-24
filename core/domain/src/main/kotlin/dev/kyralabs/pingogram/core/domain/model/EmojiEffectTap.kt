package dev.kyralabs.pingogram.core.domain.model

/**
 * The other person tapped the big emoji of message [messageId] in the private chat [chatId]: [effect] is to play over
 * it now, if the message is on screen.
 */
data class EmojiEffectTap(
    val chatId: Long,
    val messageId: Long,
    val effect: Sticker,
)
