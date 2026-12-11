package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.findById
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs what the pinned messages page's menu handed over with a jump ([PinnedJumps.Jump.then]) in the conversation:
 * its [onEvent], once its [history] holds the message, so the action finds it and checks what TDLib allows, as from
 * the conversation's own menu. Nothing where the message does not load in time: the jump says why.
 */
internal class PinnedFollowUp(
    private val history: Flow<ChatHistory>,
    private val onEvent: (ChatEvent) -> Unit,
) {
    /** Sends [event] once message [messageId] is in the history. */
    fun after(
        scope: CoroutineScope,
        messageId: Long,
        event: ChatEvent,
    ) {
        scope.launch {
            val loaded =
                withTimeoutOrNull(LOAD_TIMEOUT_MILLIS) { history.first { it.messages.findById(messageId) != null } }
            if (loaded != null) onEvent(event)
        }
    }

    private companion object {
        const val LOAD_TIMEOUT_MILLIS = 10_000L
    }
}
