package dev.kyralabs.pingogram.feature.chat.ui.kept

/**
 * Which conversation a place on screen shows: one of chat [chatId], told from the chat's others by its [spot], such as
 * the message it was opened at, or its topic.
 */
internal data class ConversationPlace(
    val chatId: Long,
    val spot: String,
)
