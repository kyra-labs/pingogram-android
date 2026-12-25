package dev.kyralabs.pingogram.feature.chat.ui.preview

import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.OutgoingStatus

/** Conversation states of a group in slow mode, for previews and screenshot tests. */
internal object SlowModePreviewData {
    /** The group refused a message for not coming alone: its label says why, on several lines. */
    val refused: ChatUiState
        get() =
            ChatPreviewData.groupChat.copy(
                content =
                    ChatPreviewData.content(
                        ChatPreviewData
                            .bubble(31, "And the slides", "10:24 AM", isOutgoing = true, status = OutgoingStatus.Failed)
                            .copy(canResend = false, isRefusedBySlowMode = true),
                        ChatPreviewData.bubble(
                            30,
                            "Send them over when you can",
                            time = "10:22 AM",
                            sender = UiText.Plain("Linus Torvalds"),
                            senderId = LINUS,
                            groupChat = true,
                        ),
                    ),
            )

    private const val LINUS = 103L
}
