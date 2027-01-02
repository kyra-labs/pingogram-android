package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * How wide a round video message's length is, in the middle of its circle's bottom: [modifier] on the length tells it
 * as it is measured, and [WithRoundVideoTime] reads it.
 */
@Stable
internal class RoundVideoLength {
    var width by mutableIntStateOf(0)
        private set

    val modifier =
        Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            width = placeable.width
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
}

/**
 * A round video message's [circle] with its [time] over the bottom end, or under the circle where large text would make
 * it cover the [length]. Up to the normal text size only the edges of their pills can meet, below the length's digits.
 * Decided by the circle at rest, which is the narrower one, so the time stays where it is while the message plays. The
 * circle keeps to the bubble's side ([isOutgoing]) where the time is wider.
 */
@Composable
internal fun WithRoundVideoTime(
    length: RoundVideoLength,
    isOutgoing: Boolean,
    time: @Composable () -> Unit,
    circle: @Composable () -> Unit,
) {
    val side = MaterialTheme.sizes.videoNote
    val gap = MaterialTheme.spacing.extraSmall
    Layout(contents = listOf(circle, time)) { (circles, times), constraints ->
        val note = circles.first().measure(constraints)
        val pill = times.firstOrNull()?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        if (pill == null) return@Layout layout(note.width, note.height) { note.placeRelative(0, 0) }
        val covers = fontScale > NORMAL_FONT_SCALE && pill.width + length.width / 2 > side.roundToPx() / 2
        val top = if (covers) note.height + gap.roundToPx() else note.height - pill.height
        val width = maxOf(note.width, pill.width)
        layout(width, top + pill.height) {
            note.placeRelative(if (isOutgoing) width - note.width else 0, 0)
            pill.placeRelative(width - pill.width, top)
        }
    }
}

private const val NORMAL_FONT_SCALE = 1f
