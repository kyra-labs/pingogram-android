package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.Dp

/**
 * Fades what scrolls inside the composer's bar out at its top, and with [atBottom] at its bottom, while there is more
 * past that edge, over [height], growing with the scroll from nothing: [color], the bar's, over the content, which
 * gives the pixels of masking it without a layer. The scroll is read in the draw phase.
 */
internal fun Modifier.edgeFades(
    scroll: ScrollState,
    color: Color,
    height: Dp,
    atBottom: Boolean = true,
): Modifier =
    drawWithContent {
        drawContent()
        val reach = height.toPx()
        drawFade(color, from = 0f, to = reach, strength = scroll.value / reach)
        if (atBottom) {
            drawFade(color, from = size.height, to = size.height - reach, (scroll.maxValue - scroll.value) / reach)
        }
    }

/** [color] at [strength] (at most whole) at the height [from], fading to nothing at [to]. */
private fun ContentDrawScope.drawFade(
    color: Color,
    from: Float,
    to: Float,
    strength: Float,
) {
    if (strength <= 0f) return
    val colors = listOf(color.copy(alpha = strength.coerceAtMost(1f)), color.copy(alpha = 0f))
    val top = minOf(from, to).coerceAtLeast(0f)
    val bottom = maxOf(from, to).coerceAtMost(size.height)
    drawRect(
        brush = Brush.verticalGradient(colors, startY = from, endY = to),
        topLeft = Offset(0f, top),
        size = size.copy(height = bottom - top),
    )
}
