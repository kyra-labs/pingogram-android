package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace

/**
 * Ends [CloseChatTrace] as the chat list comes back from a conversation: at the start of the frame after the one that
 * composed it, so that frame has been drawn, as `openChat` ends: here when Back leaves a pushed conversation, which
 * composes the list anew. A conversation drawn over the list (`docs/adr/0049-chat-list-under-the-conversation.md`)
 * ends it where the list is placed again, as nothing composes it.
 */
@Composable
internal fun CloseChatTraceEffect() {
    LaunchedEffect(Unit) {
        withFrameNanos { }
        CloseChatTrace.end()
    }
}
