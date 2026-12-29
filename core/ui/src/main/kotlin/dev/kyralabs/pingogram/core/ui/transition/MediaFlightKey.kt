package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Which media a [MediaFlight] carries: a message's in a chat, or a profile picture ([mediaId] is then the photo's id)
 * of the user or chat [chatId]. A message id is unique only inside its chat, and two chats can be in the layout at
 * once (two panes, a conversation opened above another), so a flight never takes one chat's bubble for another's.
 * [place] says which of the pictures that show the same media it leaves from and lands on.
 */
@Immutable
data class MediaFlightKey(
    val chatId: Long,
    val mediaId: Long,
    val place: MediaFlightPlace = MediaFlightPlace.Message,
) {
    /** Whether [other] is the same media, wherever on the screen it is: the viewer has one page for all its places. */
    fun isSameMedia(other: MediaFlightKey): Boolean = chatId == other.chatId && mediaId == other.mediaId
}

/**
 * The chat whose messages the bubbles below show, which a conversation provides once: a bubble's [mediaOrigin] knows
 * its message, and reads its chat here as it is placed. 0 where nothing says (previews, tests).
 */
val LocalMediaFlightChat = staticCompositionLocalOf { 0L }
