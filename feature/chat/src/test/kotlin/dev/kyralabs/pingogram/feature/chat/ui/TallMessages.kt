package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData

/** Conversations whose newest message is about three screens of a compact phone tall, for the tests of its menu. */
internal object TallMessages {
    const val POST = 40L

    /** How the message starts. */
    const val START = "word1 word2"

    private const val WORDS = 450
    private const val MIDDLE_WORDS = 90
    private const val CHANNEL = -200L

    /** Its text: numbered words, so a line tells where in the message it is. */
    val text = (1..WORDS).joinToString(" ") { "word$it" }

    /** A channel, which has no composer, with the message as its newest post. */
    val channel = ChatPreviewData.channel.withNewest(post(UiText.Plain("Material Design"), CHANNEL))

    /** The private chat with Ada, which has a composer, with the message from Ada. */
    val privateChat = ChatPreviewData.privateChat.withNewest(post(UiText.Plain("Ada"), senderId = 2))

    /** The same channel, its newest post only as long as [START]. */
    val shortPost = ChatPreviewData.channel.withNewest(post(UiText.Plain("Material Design"), CHANNEL, START))

    /** The same channel, its newest post as tall as about two thirds of a compact phone. */
    val middlePost =
        ChatPreviewData.channel.withNewest(
            post(UiText.Plain("Material Design"), CHANNEL, (1..MIDDLE_WORDS).joinToString(" ") { "word$it" }),
        )

    fun ChatUiState.withNewest(message: ChatItem.Bubble): ChatUiState {
        val older = (content as ChatContent.Content).items
        return copy(content = ChatPreviewData.content(message, *older.toTypedArray()))
    }

    private fun post(
        sender: UiText,
        senderId: Long,
        text: String = this.text,
    ) = ChatPreviewData.bubble(POST, text, time = "9:30 AM", sender = sender, senderId = senderId)
}
