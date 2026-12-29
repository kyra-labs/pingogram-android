package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.withSaveLayer

/**
 * Fades what [scroll] scrolls out by [edge] at its top and bottom while there is more past them. Content that does
 * not scroll is drawn as it is; the scroll is read in the draw phase.
 */
internal fun Modifier.softEdges(
    scroll: ScrollState,
    edge: SoftEdge,
): Modifier =
    drawWithCache {
        val paint = Paint()
        // As wide as the shadows beside the content, which the layer would cut.
        val layer = Rect(-size.width, 0f, 2 * size.width, size.height)
        onDrawWithContent {
            if (scroll.maxValue == 0) return@onDrawWithContent drawContent()
            drawIntoCanvas { canvas ->
                canvas.withSaveLayer(layer, paint) {
                    drawContent()
                    val above = scroll.value.toFloat()
                    soften(edge, layer, above = above, below = scroll.maxValue - above)
                }
            }
        }
    }
