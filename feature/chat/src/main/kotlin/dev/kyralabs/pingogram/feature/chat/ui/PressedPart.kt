package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A part of a message with actions of its own, which a long press on it shows instead of the message's. */
@Immutable
internal sealed interface PressedPart {
    /**
     * A link to [url] drawn at [bounds] in the window, where the press landed: its menu opens there. A link of a text
     * keeps a highlight on every line it is on while the menu is open ([highlight], one box per line); a bot's button
     * gives its [pressed] source instead, held pressed while the menu is open.
     */
    data class Link(
        val url: String,
        val bounds: Rect,
        val highlight: ImmutableList<Rect> = persistentListOf(),
        val pressed: MutableInteractionSource? = null,
    ) : PressedPart {
        override fun toString() = "Link(…)"
    }

    /**
     * A code block of a message's text: holding it copies its [code] as a whole. It shows itself held while the finger
     * is down ([setHeld]).
     */
    class Code(
        val code: String,
        val setHeld: (Boolean) -> Unit,
    ) : PressedPart

    /**
     * Text of a message that may be copied, laid out in [layout]: holding it selects [selected], the word there, and
     * moving on more of it ([reach]).
     */
    data class Text(
        val layout: TextLayoutHolder,
        val selected: TextRange,
        /** Whether moving on takes whole words, as with a finger, or single characters, as with a mouse. */
        val byWords: Boolean = true,
        /** Whether the finger, or the mouse, moved on from where it went down. */
        val isDragged: Boolean = false,
    ) : PressedPart

    /** A part with no actions of its own, such as a bot's button that opens no link: its long press does nothing. */
    data object Inert : PressedPart
}
