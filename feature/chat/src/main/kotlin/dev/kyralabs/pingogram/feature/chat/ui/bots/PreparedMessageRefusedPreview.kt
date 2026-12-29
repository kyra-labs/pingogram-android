package dev.kyralabs.pingogram.feature.chat.ui.bots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chat.ui.preview.PreparedMessagePreviewData

/** The prepared message's sheet after a Send its group's slow mode refused. */
@PingogramPreviews
@Composable
private fun PreparedRefusedPreview() {
    PingogramPreview {
        Column {
            PreparedMessageContent(
                PreparedMessagePreviewData.refused,
                remember { TextFieldState() },
                onEvent = {},
                onSend = {},
            )
        }
    }
}
