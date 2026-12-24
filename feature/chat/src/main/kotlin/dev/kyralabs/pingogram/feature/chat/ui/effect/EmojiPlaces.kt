package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.toSize

/**
 * Where the conversation's big emoji are in the [viewport], the part of the messages clear of the bars. Snapshot state,
 * written as they are placed: what reads [boundsOf] in the draw phase follows its emoji in the same frame.
 */
@Stable
internal class EmojiPlaces {
    /** Set each time it is placed; the same coordinates may have moved. */
    var viewport: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    private val emoji = mutableStateMapOf<BigEmoji, MutableState<LayoutCoordinates>>()

    /** The big emoji of message [messageId]; null while it is not laid out. */
    fun find(messageId: Long): BigEmoji? = emoji.keys.firstOrNull { it.messageId == messageId }

    /** [emoji] was placed at [coordinates], or moved there. */
    fun place(
        emoji: BigEmoji,
        coordinates: LayoutCoordinates,
    ) {
        val place = this.emoji[emoji]
        if (place == null) {
            this.emoji[emoji] = mutableStateOf(coordinates, neverEqualPolicy())
        } else {
            place.value = coordinates
        }
    }

    /** [emoji] left [coordinates]; whether it is gone, not placed anew elsewhere already. */
    fun remove(
        emoji: BigEmoji,
        coordinates: LayoutCoordinates,
    ): Boolean {
        val isGone = this.emoji[emoji]?.value === coordinates
        if (isGone) this.emoji -= emoji
        return isGone
    }

    /** The bounds of [emoji] in the [viewport]; null while it has none. */
    fun boundsOf(emoji: BigEmoji): Rect? {
        val within = viewport?.takeIf { it.isAttached }
        val place = this.emoji[emoji]?.value?.takeIf { it.isAttached }
        return if (within == null || place == null) null else within.localBoundingBoxOf(place, clipBounds = false)
    }

    /** Whether any of [emoji] shows between the bars. */
    fun isOnScreen(emoji: BigEmoji): Boolean {
        val bounds = boundsOf(emoji) ?: return false
        return viewport?.let { bounds.overlaps(Rect(Offset.Zero, it.size.toSize())) } == true
    }
}
