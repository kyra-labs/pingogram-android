package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How far to the side of where it is drawn, in pixels, an overlay's content is placed: an overlay whose media flies
 * back is out of every touch's way that far while it leaves. Written as the content is placed there, so a page that
 * reads where it is from the window never has the one without the other.
 */
internal class MediaPageShift {
    var px = 0
}

/** The shift of the overlay the content here is in; null outside an overlay. */
internal val LocalMediaPageShift = staticCompositionLocalOf<MediaPageShift?> { null }
