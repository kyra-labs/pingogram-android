package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf

/**
 * The fixed colours and the sizes of a drawing on a photo before it is sent (`docs/adr/0054-photo-editor.md` §5):
 * artwork, not the app's chrome. A drawing goes to other people with the photo, so these are the same in every theme,
 * as [StickerInk] is (`docs/DESIGN_SYSTEM.md` §2.2); the editor offers the theme's `primary`, `secondary` and
 * `tertiary` before them, fixed as colours when a line is drawn.
 */
object DrawingInk {
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
    val Red = Color(0xFFE53935)
    val Yellow = Color(0xFFFDD835)
    val Green = Color(0xFF43A047)
    val Blue = Color(0xFF1E88E5)

    /** The pen's five sizes on the editor's picture, thinnest first; the marker draws three times as wide. */
    val Sizes = persistentListOf(2.dp, 4.dp, 8.dp, 14.dp, 24.dp)

    /** A drawn line's colour, kept as ARGB with the edit. */
    fun stored(argb: Int): Color = Color(argb)
}
