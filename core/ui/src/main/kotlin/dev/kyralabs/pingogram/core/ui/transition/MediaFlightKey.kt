package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whose media a [MediaFlight] carries: a message id is unique only inside its chat, and two chats can be in the
 * layout at once (two panes, a conversation opened above another), so a flight never takes one chat's bubble for
 * another's.
 */
@Immutable
data class MediaFlightKey(
    val chatId: Long,
    val messageId: Long,
)

/**
 * The chat whose messages the bubbles below show, which a conversation provides once: a bubble's [mediaOrigin] knows
 * its message, and reads its chat here as it is placed. 0 where nothing says (previews, tests).
 */
val LocalMediaFlightChat = staticCompositionLocalOf { 0L }
