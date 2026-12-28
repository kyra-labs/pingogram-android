package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A flying media's corner radii in pixels, as the window sees them: already mirrored in right-to-left layouts. */
@Immutable
data class MediaFlightCorners(
    val topLeft: Float,
    val topRight: Float,
    val bottomRight: Float,
    val bottomLeft: Float,
) {
    companion object {
        /** No rounding: the viewer's end. */
        val Square = all(0f)

        /** The same [radius] at every corner. */
        fun all(radius: Float) = MediaFlightCorners(radius, radius, radius, radius)
    }
}

/**
 * One end of a media's flight between its bubble and the viewer, in the window's pixels: the whole [picture]'s
 * rectangle, and the part of it that shows ([visible]) under [corners]. A bubble that crops its picture has a
 * [picture] larger than its [visible] box; the viewer shows all of it. [dim] is how much of its brightness this end
 * takes from the picture (a bubble in dark theme).
 *
 * With [relativeCorners] the [corners] are no pixels but a share of the largest radius [visible] has room for: 1 is a
 * circle and 0 a square at any size, so a circle that grows stays one ([MediaFlightFrame]).
 */
@Immutable
data class MediaFlightEnd(
    val picture: Rect,
    val visible: Rect = picture,
    val corners: MediaFlightCorners = MediaFlightCorners.Square,
    val dim: Float = 0f,
    val relativeCorners: Boolean = false,
)

/**
 * The finger's hold on the viewer's photo in a back gesture or a swipe: moved by [offset], scaled by [scale], with
 * the scrim and what fades with it at [scrim] of their alpha. [velocity] is the finger's as it lets go, in pixels per
 * second: a closing flight leaves with it. [roundness] rounds a profile picture on its way out, as a share of the
 * largest radius ([MediaFlightEnd.relativeCorners]).
 */
@Immutable
data class MediaFlightHold(
    val offset: Offset,
    val scale: Float,
    val scrim: Float = 1f,
    val velocity: Offset = Offset.Zero,
    val roundness: Float = 0f,
) {
    /** Whether the photo is anywhere but where the viewer lays it out. */
    val moves: Boolean get() = offset != Offset.Zero || scale != 1f

    /** This much, 0–1, of the hold: none of it at 0. */
    internal fun at(share: Float): MediaFlightHold =
        if (share == 0f) {
            None
        } else {
            MediaFlightHold(
                offset = offset * share,
                scale = lerp(1f, scale, share),
                scrim = lerp(1f, scrim, share),
                roundness = roundness * share,
            )
        }

    companion object {
        /** The photo as the viewer lays it out. */
        val None = MediaFlightHold(Offset.Zero, 1f)
    }
}

/**
 * The velocity a flight back from [held] to [bubble] starts at, in progress per second, for a finger that let go at
 * [MediaFlightHold.velocity]: its part along the way to the bubble. Never away from the bubble: a throw the other way
 * starts the flight at rest, so the progress does not pass the viewer's end.
 */
internal fun MediaFlightHold.thrownTowards(
    bubble: MediaFlightEnd,
    held: MediaFlightEnd,
): Float {
    val way = bubble.picture.center - held.picture.center
    val length = way.getDistanceSquared()
    return if (length <= 0f) 0f else min(0f, -(velocity.x * way.x + velocity.y * way.y) / length)
}

/**
 * This end as the finger holds it: scaled about the picture's centre, then moved, and rounded where [hold] rounds it.
 */
internal fun MediaFlightEnd.held(hold: MediaFlightHold): MediaFlightEnd {
    if (hold == MediaFlightHold.None) return this
    val centre = picture.center

    fun Rect.held() =
        Rect(
            left = centre.x + (left - centre.x) * hold.scale + hold.offset.x,
            top = centre.y + (top - centre.y) * hold.scale + hold.offset.y,
            right = centre.x + (right - centre.x) * hold.scale + hold.offset.x,
            bottom = centre.y + (bottom - centre.y) * hold.scale + hold.offset.y,
        )
    val held = copy(picture = picture.held(), visible = visible.held())
    return if (hold.roundness > 0f) {
        held.copy(corners = MediaFlightCorners.all(hold.roundness), relativeCorners = true)
    } else {
        held
    }
}

/**
 * Where this end's whole picture rests when it fits [bounds] from their centre, with square corners: where a flight
 * heads until the viewer's page is laid out. Null without a picture or bounds to fit.
 */
internal fun MediaFlightEnd.fittedIn(bounds: Rect): MediaFlightEnd? =
    if (picture.isEmpty || bounds.isEmpty) {
        null
    } else {
        val scale = min(bounds.width / picture.width, bounds.height / picture.height)
        val halfWidth = picture.width * scale / 2f
        val halfHeight = picture.height * scale / 2f
        val center = bounds.center
        MediaFlightEnd(Rect(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight))
    }

/** The farthest any edge of the picture or of its visible part moves between [bubble] and [viewer], in pixels. */
internal fun mediaFlightTravel(
    bubble: MediaFlightEnd,
    viewer: MediaFlightEnd,
): Float {
    fun travel(
        from: Rect,
        to: Rect,
    ) = max(
        max(abs(to.left - from.left), abs(to.top - from.top)),
        max(abs(to.right - from.right), abs(to.bottom - from.bottom)),
    )
    return max(travel(bubble.picture, viewer.picture), travel(bubble.visible, viewer.visible))
}
