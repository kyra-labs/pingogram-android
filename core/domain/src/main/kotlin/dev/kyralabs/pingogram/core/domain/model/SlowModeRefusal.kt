package dev.kyralabs.pingogram.core.domain.model

import kotlin.time.Duration

/** Why a group's slow mode would refuse what is about to be sent to chat [chatId] ([SlowMode.refusalOf]). */
sealed interface SlowModeRefusal {
    val chatId: Long

    /** The user's wait is still running for [left]. */
    data class Waiting(
        override val chatId: Long,
        val left: Duration,
    ) : SlowModeRefusal

    /** More than one message would go, and slow mode takes one at a time. */
    data class OneAtATime(
        override val chatId: Long,
    ) : SlowModeRefusal
}

/**
 * Whether this slow mode of chat [chatId] refuses [messages] messages sent at once, counted as Telegram does: an
 * album is one, a comment is one more. Several are refused whenever slow mode applies, as waiting would not help;
 * one is refused while the wait runs. Null lets it go, as does no slow mode.
 */
fun SlowMode?.refusalOf(
    chatId: Long,
    messages: Int,
): SlowModeRefusal? =
    when {
        this == null -> null
        messages > 1 -> SlowModeRefusal.OneAtATime(chatId)
        wait > Duration.ZERO -> SlowModeRefusal.Waiting(chatId, wait)
        else -> null
    }
