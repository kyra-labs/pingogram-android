package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect

/** A message's row as it is pressed: its [bounds] in the window, unclipped, and how far down it was pressed [at]. */
@Immutable
internal data class PressedRow(
    val bounds: Rect,
    /** The height in the window of the finger or the pointer; null for a key, which presses no line. */
    val at: Float? = null,
    /** How the row's bubble shows the press, which goes on in its lifted copy; null where it shows none. */
    val press: BubblePress? = null,
)
