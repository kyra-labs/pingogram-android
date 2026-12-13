package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A part of a message with actions of its own, which a long press on it shows instead of the message's. */
@Immutable
internal sealed interface PressedPart {
    /**
     * A link to [url] drawn at [bounds] in the window, where the press landed: its menu opens there. A link of a text
     * keeps a highlight on every line it is on while the menu is open ([highlight], one box per line).
     */
    data class Link(
        val url: String,
        val bounds: Rect,
        val highlight: ImmutableList<Rect> = persistentListOf(),
    ) : PressedPart {
        override fun toString() = "Link(…)"
    }
}
