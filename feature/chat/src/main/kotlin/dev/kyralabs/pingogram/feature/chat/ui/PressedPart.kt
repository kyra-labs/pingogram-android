package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect

/** A part of a message with actions of its own, which a long press on it shows instead of the message's. */
@Immutable
internal sealed interface PressedPart {
    /** A link to [url] drawn at [bounds] in the window: its menu opens there. */
    data class Link(
        val url: String,
        val bounds: Rect,
    ) : PressedPart {
        override fun toString() = "Link(…)"
    }
}
