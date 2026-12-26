package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.unit.Dp

/**
 * Fades what [scroll] scrolls out at its top and bottom while there is more past that edge, over [height], growing
 * with how much more: a mask, for content with no single color behind it (`composer/EdgeFades.kt` paints over one).
 * [opaque] is any opaque color. Content that does not scroll is drawn as it is; the scroll is read in the draw phase.
 */
internal fun Modifier.softEdges(
    scroll: ScrollState,
    height: Dp,
    opaque: Color,
): Modifier =
    drawWithCache {
        val paint = Paint()
        val reach = height.toPx()
        // As wide as the shadows beside the content, which the layer would cut.
        val layer = Rect(-size.width, 0f, 2 * size.width, size.height)
        onDrawWithContent {
            if (scroll.maxValue == 0) return@onDrawWithContent drawContent()
            drawIntoCanvas { canvas ->
                canvas.withSaveLayer(layer, paint) {
                    drawContent()
                    val below = scroll.maxValue - scroll.value
                    mask(layer, opaque.copy(alpha = (scroll.value / reach).coerceAtMost(1f)), from = 0f, to = reach)
                    mask(layer, opaque.copy(alpha = (below / reach).coerceAtMost(1f)), size.height, size.height - reach)
                }
            }
        }
    }

/** Takes away what is drawn in [layer] by [color]'s alpha at the height [from], by nothing at [to]. */
private fun ContentDrawScope.mask(
    layer: Rect,
    color: Color,
    from: Float,
    to: Float,
) {
    val top = minOf(from, to)
    drawRect(
        brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), startY = from, endY = to),
        topLeft = Offset(layer.left, top),
        size = layer.size.copy(height = maxOf(from, to) - top),
        blendMode = BlendMode.DstOut,
    )
}
