package dev.kyralabs.pingogram.feature.chat.ui.preview

import androidx.annotation.StringRes
import dev.kyralabs.pingogram.core.domain.model.CallOutcome
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.OutgoingStatus
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.ADA
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.bubble
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.content
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.today
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Calls in a private chat for previews and screenshot tests (`docs/DESIGN_SYSTEM.md` §6 "Call bubbles"): every
 * outcome on both sides, voice and video, between two messages. Items are listed newest first.
 */
internal object CallPreviewData {
    val calls: ChatUiState
        get() =
            ChatUiState(
                composer = ChatPreviewData.canWrite,
                header = ChatPreviewData.privateChat.header,
                content =
                    content(
                        bubble(
                            8,
                            "Sorry, I was driving. Call me later?",
                            time = "6:12 PM",
                            sender = UiText.Plain("Ada"),
                            senderId = ADA,
                        ),
                        call(7, UiR.string.preview_call_missed, incoming(CallOutcome.Missed, "6:05 PM")),
                        call(
                            6,
                            UiR.string.preview_video_call_cancelled,
                            outgoing(CallOutcome.Cancelled, "5:58 PM", isVideo = true),
                        ),
                        call(5, UiR.string.preview_call_declined, outgoing(CallOutcome.Declined, "5:40 PM")),
                        call(
                            4,
                            UiR.string.preview_video_call_incoming,
                            incoming(CallOutcome.Answered, "11:02 AM", isVideo = true, duration = "24:37"),
                        ),
                        call(
                            3,
                            UiR.string.preview_call_outgoing,
                            outgoing(CallOutcome.Answered, "9:30 AM", duration = "1:05"),
                        ),
                        bubble(
                            2,
                            "I'll call you in a minute",
                            time = "9:29 AM",
                            isOutgoing = true,
                            status = OutgoingStatus.Read,
                        ),
                        ChatItem.DateSeparator(epochDay = 1, date = today),
                    ),
            )

    private fun call(
        id: Long,
        @StringRes text: Int,
        call: ChatItem.ServiceCall,
    ) = ChatItem.Service(
        id = id,
        text = UiText.resource(text),
        date = today,
        callUserId = ADA,
        callIsVideo = call.isVideo,
        call = call,
    )

    private fun outgoing(
        outcome: CallOutcome,
        time: String,
        isVideo: Boolean = false,
        duration: String? = null,
    ) = ChatItem.ServiceCall(isOutgoing = true, isVideo, outcome, duration, time)

    private fun incoming(
        outcome: CallOutcome,
        time: String,
        isVideo: Boolean = false,
        duration: String? = null,
    ) = ChatItem.ServiceCall(isOutgoing = false, isVideo, outcome, duration, time)
}
