package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect

/** One-off effects of the pinned messages page. */
sealed interface PinnedPageEffect {
    /** The page leaves, back to the conversation, which shows the message jumped to. */
    data object Leave : PinnedPageEffect

    data class CopyText(
        val text: String,
    ) : PinnedPageEffect {
        override fun toString() = "CopyText(…)"
    }

    /** Open the photo, video or GIF of message [messageId] of chat [chatId] in the media viewer, above the page. */
    data class OpenMedia(
        val chatId: Long,
        val messageId: Long,
    ) : PinnedPageEffect

    /** Open a downloaded document in another app ([open]); a snackbar if no app takes it. */
    data class OpenFile(
        val open: ChatEffect.OpenFile,
    ) : PinnedPageEffect

    /** A voice message's or song's file could not be played: a snackbar says so. */
    data object PlaybackFailed : PinnedPageEffect

    data object UnpinnedAll : PinnedPageEffect

    data class ShowError(
        val error: DomainError,
    ) : PinnedPageEffect
}
