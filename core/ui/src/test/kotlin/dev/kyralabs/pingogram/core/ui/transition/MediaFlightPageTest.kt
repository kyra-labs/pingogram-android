package dev.kyralabs.pingogram.core.ui.transition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The viewer's page ([mediaFlightPage]) as the flight's end and follower, frame by frame, in pixels. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightPageTest : MediaFlightSceneTest() {
    private fun opening(): Boolean = flight.phase == MediaFlightPhase.Opening

    /** A point inside the page's laid out rectangle that is outside the flying one. */
    private fun outsideFlying(): Pair<Int, Int>? {
        val flying = flyingNow()
        val candidates =
            listOf(
                PAGE.left + EDGE to PAGE.top + EDGE,
                PAGE.right - EDGE to PAGE.bottom - EDGE,
                PAGE.right - EDGE to PAGE.top + EDGE,
                PAGE.left + EDGE to PAGE.bottom - EDGE,
            )
        return candidates
            .firstOrNull { (x, y) -> x < flying.left || x > flying.right || y < flying.top || y > flying.bottom }
            ?.let { (x, y) -> x.toInt() to y.toInt() }
    }

    @Test
    fun `in the first frame the bubble's picture is where the bubble was and the bubble draws nothing`() {
        show()
        depart()

        val pixels = step()

        val centre = BUBBLE.center
        pixels.assertAt(centre.x.toInt(), centre.y.toInt(), BUBBLE_PICTURE)
        // The hole: the bubble's own colour is nowhere in the scene, nor is the page's.
        pixels.assertNotAt(centre.x.toInt(), centre.y.toInt(), BUBBLE_OWN)
        pixels.assertNotAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR)
        // Nothing of the page where it is laid out but the flight is not.
        pixels.assertBackdrop(PAGE.center.x.toInt(), PAGE.bottom.toInt() - EDGE.toInt())
    }

    @Test
    fun `while the page has no picture its colour is nowhere and the still flies`() {
        show()
        depart()
        var flown = 0

        stepUntil({ !opening() || flown >= FRAMES_IN }) { pixels ->
            val centre = flyingNow().center
            pixels.assertAt(centre.x.toInt(), centre.y.toInt(), BUBBLE_PICTURE)
            outsideFlying()?.let { (x, y) -> pixels.assertNotAt(x, y, PAGE_COLOUR) }
            flown++
        }

        assertTrue("never flew", flown >= FRAMES_IN)
        assertNotNull(flight.still)
    }

    @Test
    fun `once the page has a picture it takes over in the next drawn frame and flies at the flight's rectangle`() {
        show()
        depart()
        repeat(FRAMES_IN) { step() }
        assertTrue("no longer opening", opening())
        assertNotNull(flight.still)

        pageShown = true
        val pixels = step()

        assertNull(flight.still)
        val flying = flyingNow()
        pixels.assertAt(flying.center.x.toInt(), flying.center.y.toInt(), PAGE_COLOUR)
        val outside = outsideFlying()
        if (outside != null) pixels.assertNotAt(outside.first, outside.second, PAGE_COLOUR)
    }

    @Test
    fun `the page keeps following the flight until it rests open at its own rectangle`() {
        show()
        depart()
        repeat(FRAMES_IN) { step() }
        pageShown = true
        var followed = 0

        stepUntil({ !opening() }) { pixels ->
            val flying = flyingNow()
            pixels.assertAt(flying.center.x.toInt(), flying.center.y.toInt(), PAGE_COLOUR)
            if (outsideFlying() != null) followed++
        }
        val pixels = step()

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertTrue("never smaller than its place", followed > 0)
        pixels.assertAt(PAGE.left.toInt() + EDGE.toInt(), PAGE.top.toInt() + EDGE.toInt(), PAGE_COLOUR)
        pixels.assertAt(PAGE.right.toInt() - EDGE.toInt(), PAGE.bottom.toInt() - EDGE.toInt(), PAGE_COLOUR)
        // The bubble's place outside the page is a hole no longer showing the bubble's own colour.
        pixels.assertNotAt(BUBBLE.left.toInt() + 2, BUBBLE.top.toInt() + 2, BUBBLE_OWN)
    }

    @Test
    fun `a page for another message draws normally throughout`() {
        pageId = OTHER_MESSAGE
        show()
        depart()
        val centre = PAGE.center

        step().assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR)
        stepUntil({ !opening() }) { it.assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR) }
        step().assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR)
        assertEquals(MESSAGE, flight.away)
    }

    @Test
    fun `a page whose origin picture is the very bitmap that flies takes over at once`() {
        pageOriginPicture = bubblePicture
        show(pageMarker = false)
        depart()

        val pixels = step()

        assertNull(flight.still)
        val flying = flyingNow()
        pixels.assertAt(flying.center.x.toInt(), flying.center.y.toInt(), PAGE_COLOUR)
    }

    @Test
    fun `a page whose origin picture is another bitmap does not take over`() {
        pageOriginPicture = filled(PAGE_COLOUR)
        show(pageMarker = false)
        depart()

        repeat(FRAMES_IN) { step() }

        assertNotNull(flight.still)
    }

    private companion object {
        const val FRAMES_IN = 4
        const val EDGE = 6f
    }
}
