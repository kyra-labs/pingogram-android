package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import dev.kyralabs.pingogram.core.ui.theme.MediaDimShade
import android.graphics.Path as AndroidPath

/**
 * Draws what follows a flight, clipped to the frame's visible part and its corners with no mask and no offscreen
 * layer: once per corner part, under that part's whole-pixel rectangle and a rounded rectangle of its one radius
 * ([MediaFlightCornerParts]), which the renderer clips to directly, and within a part once per band around the
 * conversation's message area ([MediaFlightBands]), so the media passes under the conversation's bars. It keeps one
 * frame, one set of parts and bands and one path, rewritten in every draw.
 */
internal class MediaFlightFollower {
    /** Where the node that draws is in the window: a flight's rectangles are the window's. */
    var origin = Offset.Zero

    val frame = MediaFlightFrame()
    val parts = MediaFlightCornerParts()
    val bands = MediaFlightBands()
    val path = Path()
    val clip = MutableRect(0f, 0f, 0f, 0f)

    /**
     * Draws [content] at [flight]'s frame, given the whole picture's rectangle and the alpha to draw it at; nothing
     * while there is no flight.
     */
    inline fun DrawScope.draw(
        flight: MediaFlight,
        content: DrawScope.(picture: MutableRect, alpha: Float) -> Unit,
    ) {
        if (!flight.frame(frame)) return
        val visible = frame.visible
        parts.set(visible, frame.corners)
        bands.set(visible, flight.viewports.window, flight.scrim)
        translate(-origin.x, -origin.y) {
            for (part in 0 until parts.count) {
                val radius = parts.radii[part]
                if (radius > 0f) round(visible, radius)
                for (band in 0 until bands.count) {
                    // A part with no radius is clipped to the visible part by its rectangle alone.
                    if (!bands.shared(band, parts.clips[part], visible.takeIf { radius <= 0f }, clip)) continue
                    val alpha = bands.alphas[band]
                    val dim = frame.dim * flight.ride * alpha
                    clipRect(clip.left, clip.top, clip.right, clip.bottom) {
                        if (radius >
                            0f
                        ) {
                            clipPath(path) {
                                content(frame.picture, alpha)
                                dim(dim)
                            }
                        } else {
                            content(frame.picture, alpha)
                            dim(dim)
                        }
                    }
                }
            }
        }
    }

    /**
     * Takes [dim] of the brightness of what was drawn under the current clip: the bubble's dim of its media (dark
     * theme), which the flight sheds as its scrim comes in. A shade over the picture, so no layer is rendered for it.
     */
    fun DrawScope.dim(dim: Float) {
        if (dim > 0f) {
            val visible = frame.visible
            drawRect(MediaDimShade, Offset(visible.left, visible.top), Size(visible.width, visible.height), dim)
        }
    }

    /**
     * Draws what the bubble draws over its media on the flying media, over the frame the last [draw] followed: at its
     * place in the media, scaled with it, at the opposite of the flight's own scrim (`MediaOriginOverlayNode`).
     */
    fun DrawScope.ride(flight: MediaFlight) {
        val alpha = flight.ride
        val bubble = flight.awayOrigin
        if (alpha <= 0f || bubble == null || !flight.frame(frame)) return
        translate(-origin.x, -origin.y) {
            with(bubble) { ride(frame.origin, frame.visible, alpha) }
        }
    }

    /** Sets [path] to [visible] rounded by [radius]. */
    fun round(
        visible: MutableRect,
        radius: Float,
    ) {
        path.rewind()
        path.asAndroidPath().addRoundRect(
            visible.left,
            visible.top,
            visible.right,
            visible.bottom,
            radius,
            radius,
            AndroidPath.Direction.CW,
        )
    }
}
