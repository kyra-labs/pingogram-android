package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Rect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * How a follower draws a frame under the conversation's bars without a layer above them
 * (`docs/adr/0053-media-viewer-flight.md`, decision 6): the part inside the conversation's message area at full
 * opacity, and the parts outside it (over the bars, over the list pane) at the scrim's alpha, so the bars show over
 * the media as the scrim goes. Whole-pixel rectangles ([rects]) that do not overlap, each with its alpha ([alphas]);
 * rewritten each frame ([set]); none for an empty rectangle or one turned inside out.
 */
internal class MediaFlightBands {
    /** How many bands the frame takes: 1 without a message area, 5 at most. */
    var count = 0
        private set

    val rects = Array(MEDIA_FLIGHT_BANDS) { MutableRect(0f, 0f, 0f, 0f) }

    val alphas = FloatArray(MEDIA_FLIGHT_BANDS)

    /** The frame's rectangle grown to whole pixels, kept between [set] and [around] so a frame allocates nothing. */
    private val whole = MutableRect(0f, 0f, 0f, 0f)

    /** The bands of [visible] around [viewport], the message area in the window, with [outside] the scrim's alpha. */
    fun set(
        visible: MutableRect,
        viewport: Rect?,
        outside: Float,
    ) {
        whole.set(floor(visible.left), floor(visible.top), ceil(visible.right), ceil(visible.bottom))
        count = 0
        when {
            // A spring far past the bubble can turn the rectangle inside out: nothing of it shows.
            whole.left >= whole.right || whole.top >= whole.bottom -> Unit

            viewport == null || outside >= 1f -> band(whole.left, whole.top, whole.right, whole.bottom, 1f)

            else -> around(viewport, outside)
        }
    }

    /** The part of [whole] inside [viewport] at alpha 1, and its parts outside at [outside], if that shows. */
    private fun around(
        viewport: Rect,
        outside: Float,
    ) {
        val left = whole.left
        val top = whole.top
        val right = whole.right
        val bottom = whole.bottom
        val innerLeft = round(viewport.left).coerceIn(left, right)
        val innerRight = round(viewport.right).coerceIn(innerLeft, right)
        val innerTop = round(viewport.top).coerceIn(top, bottom)
        val innerBottom = round(viewport.bottom).coerceIn(innerTop, bottom)
        band(innerLeft, innerTop, innerRight, innerBottom, 1f)
        if (outside <= 0f) return
        band(left, top, right, innerTop, outside)
        band(left, innerBottom, right, bottom, outside)
        band(left, innerTop, innerLeft, innerBottom, outside)
        band(innerRight, innerTop, right, innerBottom, outside)
    }

    /** Whether band [index] and [part] share any pixel within [bounds]; [into] is then what they share. */
    fun shared(
        index: Int,
        part: MutableRect,
        bounds: MutableRect?,
        into: MutableRect,
    ): Boolean {
        val band = rects[index]
        into.set(
            max(max(band.left, part.left), bounds?.left ?: band.left),
            max(max(band.top, part.top), bounds?.top ?: band.top),
            min(min(band.right, part.right), bounds?.right ?: band.right),
            min(min(band.bottom, part.bottom), bounds?.bottom ?: band.bottom),
        )
        return into.left < into.right && into.top < into.bottom
    }

    private fun band(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        alpha: Float,
    ) {
        if (left >= right || top >= bottom) return
        rects[count].set(left, top, right, bottom)
        alphas[count] = alpha
        count++
    }
}

internal const val MEDIA_FLIGHT_BANDS = 5
