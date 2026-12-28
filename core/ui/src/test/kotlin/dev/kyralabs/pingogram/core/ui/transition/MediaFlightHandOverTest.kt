package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * What the viewer's page does with the still while its media flies back and lands (`docs/adr/0053`, decision 4): the
 * page whose picture arrives at any frame of the way back, even the one before the landing, never takes the bubble's
 * own picture from the flight once it has landed, and draws nothing of its own from then.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightHandOverTest : MediaFlightSceneTest() {
    private var landed = 0

    /** What one frame of the way back showed: its pixels, the flight's state after it, and its rectangle. */
    private class Frame(
        val pixels: PixelMap,
        val landed: Boolean,
        val still: ImageBitmap?,
        val flying: Rect?,
    )

    /** The flight at rest open, its page with no picture yet: the still is what flies and what is held. */
    private fun openWithoutPagePicture() {
        pageShown = false
        show()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
        assertSame("the page took the still over without a picture", bubblePicture, flight.still)
    }

    /**
     * Sends the media back and steps to the end of the flight. The page gets its picture in the first frame in which
     * the flight is within [nearPx] of the bubble's width, before it has landed; never if [nearPx] is null.
     */
    private fun flyBack(nearPx: Float?): List<Frame> {
        composeRule.runOnIdle { flight.land { landed++ } }
        val frames = mutableListOf<Frame>()
        stepUntil({ landed > 0 }) { pixels ->
            val closing = flight.phase == MediaFlightPhase.Closing
            val flying = if (closing) flyingNow() else null
            frames += Frame(pixels, flight.landed, flight.still, flying)
            val near = flying != null && nearPx != null && abs(flying.width - BUBBLE.width) <= nearPx
            if (near && !flight.landed) pageShown = true
        }
        return frames
    }

    /** Every frame from the one the media landed in to the one before the flight ended has the bubble's picture. */
    private fun List<Frame>.assertLandedWithTheBubblesPicture() {
        val first = indexOfFirst { it.landed }
        assertTrue("never landed: ${map { it.landed }}", first > 0)
        assertTrue("no frame between the landing and the end: ${map { it.landed }}", first < size - 1)
        subList(first, size - 1).forEachIndexed { at, frame ->
            assertSame("frame ${first + at}: not the bubble's picture", bubblePicture, frame.still)
            val centre = checkNotNull(frame.flying).center
            frame.pixels.assertAt(centre.x.toInt(), centre.y.toInt(), BUBBLE_PICTURE)
            frame.pixels.assertNotAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR)
        }
        assertNull(last().still)
        assertNull(flight.still)
        assertEquals(1, landed)
    }

    @Test
    fun `a page with no picture leaves the bubble's picture flying to the landing and from it`() {
        openWithoutPagePicture()

        val frames = flyBack(nearPx = null)

        frames.assertLandedWithTheBubblesPicture()
        val first = frames.indexOfFirst { it.landed }
        frames.subList(0, first).forEachIndexed { at, frame ->
            assertSame("frame $at: the still went before the page had a picture", bubblePicture, frame.still)
        }
    }

    @Test
    fun `a page whose picture comes in as the media starts back takes the still over and the landing gives it back`() {
        openWithoutPagePicture()

        val frames = flyBack(nearPx = Float.MAX_VALUE)

        frames.assertLandedWithTheBubblesPicture()
        val first = frames.indexOfFirst { it.landed }
        assertTrue(
            "the page never took the still over before the landing: ${frames.map { it.still != null }}",
            frames.subList(0, first).any { it.still == null },
        )
    }

    @Test
    fun `a page whose picture comes in half way back does not take the bubble's picture once it has landed`() {
        openWithoutPagePicture()
        val frames = flyBack(nearPx = (BUBBLE.width + PAGE.width) / 4)

        frames.assertLandedWithTheBubblesPicture()
    }

    @Test
    fun `a page whose picture comes in just before the landing does not take the bubble's picture`() {
        openWithoutPagePicture()

        val frames = flyBack(nearPx = NEAR_LANDING_PX)

        frames.assertLandedWithTheBubblesPicture()
    }

    /**
     * A profile picture floats free, so its place draws nothing while it bounces. What bounces is the place's own
     * picture all the same: the page never draws again after the first arrival, and the end changes no pixel.
     */
    @Test
    fun `from its first arrival a profile picture bounces with its place's picture over an empty place`() {
        bubblePlace = MediaFlightPlace.ProfileHeader
        pageShown = true
        show()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
        assertNull("the page did not take the still over", flight.still)

        val frames = flyBack(nearPx = null)

        val first = frames.indexOfFirst { it.still != null }
        assertTrue("no frame between the arrival and the end: ${frames.map { it.still != null }}", first > 0)
        val bouncing = frames.subList(first, frames.size - 1)
        assertTrue("only ${bouncing.size} frames", bouncing.size > 1)
        bouncing.forEachIndexed { at, frame ->
            assertSame("frame ${first + at}: not the place's picture", bubblePicture, frame.still)
            val centre = checkNotNull(frame.flying).center
            frame.pixels.assertAt(centre.x.toInt(), centre.y.toInt(), BUBBLE_PICTURE)
        }
        // Past its place the picture is smaller than it, so the place shows beside it.
        val uncovered = bouncing.filter { checkNotNull(it.flying).run { right < CORNER.x && bottom < CORNER.y } }
        assertTrue("the picture never uncovered its place", uncovered.isNotEmpty())
        uncovered.forEach { it.pixels.assertAt(CORNER.x.toInt(), CORNER.y.toInt(), BACKGROUND) }
        assertNull(flight.still)
    }

    private companion object {
        const val NEAR_LANDING_PX = 6f

        /** Just inside the bottom right of the bubble, away from the page. */
        val CORNER = Offset(BUBBLE.right - 2f, BUBBLE.bottom - 2f)
    }
}
