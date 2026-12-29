package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import kotlin.time.ComparableTimeMark

/**
 * Why nothing may be sent to the chat right now (`REQUIREMENTS.md` FR-C5): the group's slow mode takes one message
 * every [delaySeconds], and the user's wait runs [until] then; null while the user's own message is still being
 * sent, before Telegram starts the wait.
 */
@Immutable
data class SendWait(
    val until: ComparableTimeMark?,
    val delaySeconds: Int,
) {
    /** The wait as the resend countdown counts it; null without a time. */
    val counted: ResendWait? get() = until?.let(::ResendWait)
}
