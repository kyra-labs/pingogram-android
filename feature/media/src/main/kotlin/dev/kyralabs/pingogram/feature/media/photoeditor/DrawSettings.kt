package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.Immutable

/**
 * How the next line is drawn (`docs/adr/0054-photo-editor.md` §5): with which [tool], in which [ink], at which of the
 * five [size]s, thinnest first.
 */
@Immutable
data class DrawSettings(
    val tool: DrawTool = DrawTool.Pen,
    val ink: Ink = Ink.Primary,
    val size: Int = DEFAULT_SIZE,
) {
    companion object {
        /** How many sizes the slider stops at. */
        const val SIZES = 5

        /** The size the editor opens with, the second thinnest. */
        const val DEFAULT_SIZE = 1
    }
}

/** The pen (opaque, round), the marker (half alpha, three times as wide) and the eraser (removes whole lines). */
enum class DrawTool {
    Pen,
    Marker,
    Eraser,
}

/** A line's colour: the theme's three, fixed as colours when the line is drawn, then `DrawingInk`'s six. */
enum class Ink {
    Primary,
    Secondary,
    Tertiary,
    White,
    Black,
    Red,
    Yellow,
    Green,
    Blue,
}
