package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import kotlin.time.ComparableTimeMark

/**
 * Until when Telegram refuses to send a failed message again ([until], on a clock that keeps running while the
 * device sleeps). It wraps the mark so that the bubble holding it stays stable for Compose.
 */
@Immutable
data class ResendWait(
    val until: ComparableTimeMark,
) {
    val isOver: Boolean get() = until.hasPassedNow()
}
