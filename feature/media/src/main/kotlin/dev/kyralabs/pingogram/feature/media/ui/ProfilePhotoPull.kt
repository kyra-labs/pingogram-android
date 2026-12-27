package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * The finger's pull on a profile photo, which closes the viewer (`docs/DESIGN_SYSTEM.md` §5.1): the photo follows in
 * every direction and gets smaller and rounder on the way, and the point under the finger stays under it. Snapshot
 * state, read in the draw phase. Chat media and stories have [DismissState.dragOffset] instead.
 */
@Stable
internal class ProfilePhotoPull {
    /** The page's height in pixels, which every distance here is a share of. */
    private var height = 0f

    /** How far the finger has pulled, in pixels: the size, the roundness and the scrim follow from it. */
    private var way by mutableStateOf(Offset.Zero)

    /** Where the photo's centre is from the page's, in pixels. */
    var offset by mutableStateOf(Offset.Zero)
        private set

    /** The photo's size as a share of its own. */
    val scale: Float get() = scaleAt(way)

    /** How much of the scrim the pull has taken, 0–1: up and down only. */
    val fraction: Float
        get() = if (height > 0f) (abs(way.y) / (height * SCRIM_GONE_HEIGHTS)).coerceAtMost(1f) else 0f

    /** How round the photo is, 0–1, when it goes home to [place]: a circle in the header, a card in the carousel. */
    fun roundness(place: MediaFlightPlace): Float =
        reach(way) *
            when (place) {
                MediaFlightPlace.Message -> 0f
                MediaFlightPlace.ProfileHeader -> HEADER_ROUNDNESS
                MediaFlightPlace.ProfileCarousel -> CAROUSEL_ROUNDNESS
            }

    /**
     * The finger moved by [delta] to [touch], from the centre of a page [height] pixels tall. It may take over a photo
     * that is springing back, wherever that is.
     */
    fun follow(
        touch: Offset,
        delta: Offset,
        height: Float,
    ) {
        this.height = height
        val underFinger = (touch - delta - offset) / scale
        way += delta
        offset = touch - underFinger * scale
    }

    /**
     * Whether a finger that lets go at [velocity] (pixels per second) closes the viewer: from far enough up or down, or
     * with a fling that way. A pull or a throw aside never does.
     */
    fun closesAt(velocity: Offset): Boolean {
        val farEnough = abs(way.y) > height * CLOSE_HEIGHTS
        val flung = abs(velocity.y) > height * FLING_HEIGHTS_PER_SECOND && sign(velocity.y) == sign(way.y)
        return farEnough || flung
    }

    /** Springs the photo back to the page on [spec] from the finger's [velocity], calling [onMoved] in every frame. */
    suspend fun settle(
        velocity: Offset,
        spec: AnimationSpec<Offset>,
        onMoved: () -> Unit,
    ) {
        // What the shrinking about the finger added to the way goes with the size.
        val reached = reach(way)
        val lean = if (reached > 0f) (offset - way) / reached else Offset.Zero
        animate(Offset.VectorConverter, way, Offset.Zero, velocity, spec) { value, _ ->
            way = value
            offset = value + lean * reach(value)
            onMoved()
        }
    }

    /** How far [way] is towards the smallest and roundest, 0–1; aside counts half. */
    private fun reach(way: Offset): Float =
        if (height > 0f) (hypot(way.x * ASIDE_SHARE, way.y) / (height * FULL_HEIGHTS)).coerceAtMost(1f) else 0f

    private fun scaleAt(way: Offset): Float = 1f - SHRINK * reach(way)

    private companion object {
        /** The pull (of the page's height) at which the photo is at its smallest and roundest. */
        const val FULL_HEIGHTS = 0.29f
        const val ASIDE_SHARE = 0.5f
        const val SHRINK = 0.34f
        const val HEADER_ROUNDNESS = 0.62f
        const val CAROUSEL_ROUNDNESS = 0.42f

        /** The scrim is gone once the photo is pulled this far (of the page's height) up or down. */
        const val SCRIM_GONE_HEIGHTS = 0.42f

        /** A pull this far (of the page's height) up or down closes the viewer. */
        const val CLOSE_HEIGHTS = 0.13f

        /** A fling this fast (page heights per second) the way of the pull closes it from anywhere. */
        const val FLING_HEIGHTS_PER_SECOND = 1.1f
    }
}
