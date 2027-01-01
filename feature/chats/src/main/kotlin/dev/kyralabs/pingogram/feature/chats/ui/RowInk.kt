package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer

/**
 * The colors of what a chat's row shows, each in its own role at rest. On the row's `secondaryContainer`, which it has
 * selected or open ([isHighlighted]) and in the hand ([isLifted]), all of it takes `onSecondaryContainer`, as the other
 * roles are hard to read there with medium and high contrast (`docs/DESIGN_SYSTEM.md` §2.2 "Selected chat row"). They
 * are read in the draw phase, so lifting a row composes nothing for them.
 */
@Stable
internal class RowInk(
    private val colors: ColorScheme,
    val isHighlighted: Boolean,
    private val isLifted: () -> Boolean,
) {
    val isOnContainer: Boolean get() = isHighlighted || isLifted()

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
internal fun rememberRowInk(
    isHighlighted: Boolean = false,
    isLifted: () -> Boolean = { false },
): RowInk {
    val colors = MaterialTheme.colorScheme
    return remember(colors, isHighlighted, isLifted) { RowInk(colors, isHighlighted, isLifted) }
}
