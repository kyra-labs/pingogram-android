package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.min
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing

/** The box is not measured yet, and may be wider than `mediaMaxWidth`. */
private const val UNMEASURED = -1

/**
 * The size to ask a picture of [width] × [height] for in a box as wide as a bubble's content ([mediaBox] with
 * `fillsWidth`), [boxWidth] pixels once measured and 0 before: the box's own size where that is wider than
 * `mediaMaxWidth`, as on a wide window, else the size at `mediaMaxWidth`, as for a bubble's own media. Null while a
 * box that may be wider is not measured, so that no picture is asked for twice; a window too narrow for a wider box
 * never waits.
 */
@Composable
internal fun filledMediaRequestSize(
    width: Int,
    height: Int,
    boxWidth: IntState,
): DpSize? {
    val sizes = MaterialTheme.sizes
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerDpSize.width
    // The widest a bubble's content gets in this window: the widest bubble, less its padding at the sides.
    val widest = min(window * sizes.bubbleMaxWidthFraction, sizes.bubbleMaxWidth) - MaterialTheme.spacing.medium * 2
    val mayBeWider = widest > sizes.mediaMaxWidth
    val limit = with(density) { sizes.mediaMaxWidth.roundToPx() }
    // Read through a derived state: a box measured no wider than the limit changes nothing and composes nothing.
    val asked by remember(boxWidth, limit, mayBeWider) {
        derivedStateOf {
            val measured = boxWidth.intValue
            when {
                measured > limit -> measured
                measured == 0 && mayBeWider -> UNMEASURED
                else -> limit
            }
        }
    }
    return when (asked) {
        UNMEASURED -> {
            null
        }

        limit -> {
            mediaDisplaySize(width, height, sizes.mediaMaxWidth, sizes.mediaMaxHeight, sizes.mediaMinSize)
        }

        else -> {
            with(density) {
                val maxHeight = sizes.mediaMaxHeight.roundToPx()
                val tall = mediaDisplayHeight(width, height, asked, maxHeight, sizes.mediaMinSize.roundToPx())
                DpSize(asked.toDp(), tall.toDp())
            }
        }
    }
}
