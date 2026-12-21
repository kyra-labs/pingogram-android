package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.max
import kotlin.math.min
import android.graphics.Path as AndroidPath

/**
 * Draws what follows a flight, clipped to the frame's visible part and its corners with no mask and no offscreen
 * layer: once per corner part, under that part's whole-pixel rectangle and a rounded rectangle of its one radius
 * ([MediaFlightCornerParts]), which the renderer clips to directly. It keeps one frame, one set of parts and one path,
 * rewritten in every draw.
 */
internal class MediaFlightFollower {
    /** Where the node that draws is in the window: a flight's rectangles are the window's. */
    var origin = Offset.Zero

    val frame = MediaFlightFrame()
    val parts = MediaFlightCornerParts()
    val path = Path()

    /** Draws [content] at [flight]'s frame, given the whole picture's rectangle; nothing while there is no flight. */
    inline fun DrawScope.draw(
        flight: MediaFlight,
        content: DrawScope.(picture: MutableRect) -> Unit,
    ) {
        if (!flight.frame(frame)) return
        parts.set(frame.visible, frame.corners)
        val visible = frame.visible
        translate(-origin.x, -origin.y) {
            for (part in 0 until parts.count) {
                val clip = parts.clips[part]
                val radius = parts.radii[part]
                if (radius > 0f) {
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
                    clipRect(clip.left, clip.top, clip.right, clip.bottom) { clipPath(path) { content(frame.picture) } }
                } else {
                    clipRect(
                        max(clip.left, visible.left),
                        max(clip.top, visible.top),
                        min(clip.right, visible.right),
                        min(clip.bottom, visible.bottom),
                    ) { content(frame.picture) }
                }
            }
        }
    }
}
