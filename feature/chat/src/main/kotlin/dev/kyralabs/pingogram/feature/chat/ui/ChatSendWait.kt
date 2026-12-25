package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.SendingState
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart

/**
 * The wait a group's slow mode puts on the user in the open chat (`REQUIREMENTS.md` FR-C5), and the gate in front
 * of everything that sends to it. The user waits while Telegram counts ([SlowMode.sendAllowedAt]) and, before that,
 * while a message of their own is still being sent; a message that failed holds nobody up. Nothing is calculated
 * here and nothing ticks: [state] changes when the slow mode or the history does, while the screen collects it.
 */
internal class ChatSendWait(
    slowMode: Flow<SlowMode?>,
    history: Flow<ChatHistory>,
    private val onEffect: (ChatEffect) -> Unit,
) {
    private val current = MutableStateFlow<SendWait?>(null)

    /** The wait as the round button shows it; null while the user may send. */
    val state: Flow<SendWait?> =
        combine(slowMode, history.map { it.isSending() }.onStart { emit(false) }.distinctUntilChanged(), ::waitOf)
            .distinctUntilChanged()
            .onEach { current.value = it }

    /**
     * Whether [event] is held back: it would send to the chat now ([sendsNow]) while the user has to wait, which is
     * then explained. A tap on the waiting button only explains.
     */
    fun refuses(
        event: ChatEvent,
        isEditing: Boolean,
        sendsText: (BotKeyboardEvent.Press) -> Boolean,
    ): Boolean {
        val wait = current.value?.takeUnless { it.until?.hasPassedNow() == true }
        val refused = event == VoiceEvent.ExplainWait || (wait != null && event.sendsNow(isEditing, sendsText))
        if (refused && wait != null) onEffect(ChatEffect.SlowModeWait(wait.delaySeconds, wait.leftSeconds()))
        return refused
    }

    private fun waitOf(
        mode: SlowMode?,
        isSending: Boolean,
    ): SendWait? =
        when {
            mode == null -> null
            mode.sendAllowedAt?.hasNotPassedNow() == true -> SendWait(mode.sendAllowedAt, mode.delaySeconds)
            isSending -> SendWait(null, mode.delaySeconds)
            else -> null
        }

    /** The whole seconds still to wait, rounded up and never more than the mode's delay; null without a time. */
    private fun SendWait.leftSeconds(): Long? =
        until?.let { (-it.elapsedNow()).inWholeMilliseconds.ceilDiv(MILLIS).coerceIn(1, delaySeconds.toLong()) }

    private fun Long.ceilDiv(divisor: Long) = (this + divisor - 1) / divisor

    private fun ChatHistory.isSending() = messages.any { it.isOutgoing && it.sendingState is SendingState.Pending }
}

private const val MILLIS = 1_000L
