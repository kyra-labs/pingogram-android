package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import kotlin.math.max

/**
 * The room a sheet leaves the list of messages under it, in pixels from the list's top edge: from [barsBottom], where
 * the bars over the list end, to [sheetTop], where the sheet starts; the list itself ends at [listBottom]. A message
 * keeps [gap] to the sheet, and the room counts as one [line] of text high where the sheet leaves less, so that the
 * messages stay where they are while the sheet covers that too.
 */
@Immutable
internal class SpaceAboveSheet(
    sheetTop: Float,
    private val barsBottom: Float,
    listBottom: Float,
    private val gap: Float,
    line: Float,
) {
    private val end = max(sheetTop, barsBottom + line + gap)

    /** How far the list can move up without its end, where its messages are cut off, showing above the sheet. */
    val most: Float = max(0f, listBottom - end)

    /**
     * How far up the list belongs for the message from [top] to [bottom]: as far as it takes to clear the sheet, not
     * at all where it does. Of a message too tall for the room, [pressed] goes to its middle, as long as that leaves
     * no room unused above or below the message. It follows the sheet without a jump, wherever that goes.
     */
    fun offsetOf(
        top: Float,
        bottom: Float,
        pressed: Float,
    ): Float {
        val clear = bottom + gap - end
        val whole = top - barsBottom
        val middle = (barsBottom + end - gap) / 2
        val offset = if (clear <= whole) clear else (pressed - middle).coerceIn(whole, clear)
        return offset.coerceIn(0f, most)
    }
}
