package dev.kyralabs.pingogram.feature.chat.ui.translation

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.feature.chat.ui.BubbleTheme
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem

/**
 * The [shape] of [bubble], on its way there from the one it had before a message below joined its group
 * ([BubbleMotion.corner]). A ring takes its shape at once, so the bubble in it does too.
 */
@Composable
internal fun ShownBubble.shapeOnTheWay(
    bubble: ChatItem.Bubble,
    shape: CornerBasedShape,
    theme: BubbleTheme,
): Shape {
    val motion = motion?.takeIf { it.isTimeOnly && !theme.rings(bubble) } ?: return shape
    val before = theme.shapes.of(bubble.isOutgoing, bubble.position.joinsPrevious, joinsNext = false)
    return remember(motion, before, shape) { JoiningShape(before, shape) { motion.corner.value } }
}

/** Its lower corners [progress] of the way from those of [before] to those of [after], read as it is drawn. */
private class JoiningShape(
    private val before: CornerBasedShape,
    private val after: CornerBasedShape,
    private val progress: () -> Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        fun between(
            start: CornerSize,
            end: CornerSize,
        ) = CornerSize(lerp(start.toPx(size, density), end.toPx(size, density), progress()).coerceAtLeast(0f))
        return after
            .copy(
                bottomEnd = between(before.bottomEnd, after.bottomEnd),
                bottomStart = between(before.bottomStart, after.bottomStart),
            ).createOutline(size, layoutDirection, density)
    }
}
