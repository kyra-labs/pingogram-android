package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer

/**
 * The colors of what a chat's row shows, each in its own role at rest. On the row's `secondaryContainer`, which it has
 * selected or open ([isHighlighted]) and in the hand, all of it takes `onSecondaryContainer`, as the other roles are
 * hard to read there with medium and high contrast (`docs/DESIGN_SYSTEM.md` §2.2 "Selected chat row"). It does so as
 * the container is far enough on its way ([turnsWithContainer]). The colors are read in the draw phase, so a row that
 * changes them composes nothing for them.
 */
@Stable
internal class RowInk(
    private val colors: ColorScheme,
    val isHighlighted: Boolean,
    private val onContainer: MutableState<Boolean>,
) {
    /** Whether the row is so far on its `secondaryContainer` that all it shows is in that container's color. */
    var isOnContainer: Boolean by onContainer

    /** Whether [other] is the same row's, before it got other colors. A list reuses a row it no longer shows. */
    fun isOfSameRow(other: RowInk) = onContainer === other.onContainer

    /** The name. */
    val title = of(colors.onSurface)

    /** The preview, the time and the icons. */
    val text = of(colors.onSurfaceVariant)

    /** What stands out: a secret or verified chat, read checks, the time of an unread chat. */
    val accent = of(colors.primary)

    /** What warns: a scam, a message that failed to send. */
    val warning = of(colors.error)

    private fun of(resting: Color) = ColorProducer { if (isOnContainer) colors.onSecondaryContainer else resting }
}

/** The [RowInk] of a row; without arguments, of one that never has a container of its own. */
@Composable
internal fun rememberRowInk(isHighlighted: Boolean = false): RowInk {
    val colors = MaterialTheme.colorScheme
    // A row that is highlighted as it first shows is on its container already.
    val onContainer = remember { mutableStateOf(isHighlighted) }
    return remember(colors, isHighlighted, onContainer) { RowInk(colors, isHighlighted, onContainer) }
}
