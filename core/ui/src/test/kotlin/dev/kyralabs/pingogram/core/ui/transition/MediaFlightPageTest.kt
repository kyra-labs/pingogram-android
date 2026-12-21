package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The viewer's page ([mediaFlightPage]) as the flight's end and follower, frame by frame, in pixels: while the flight
 * rests open it draws where it is laid out, unless the finger's hold moves it, and then at the hold's rectangle.
 */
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

    /** Departs, shows the page's picture and rests the flight open; returns the last frame's pixels. */
    private fun restOpen(): PixelMap {
        show()
        depart()
        repeat(FRAMES_IN) { step() }
        pageShown = true
        stepUntil({ !opening() })
        return step().also { assertEquals(MediaFlightPhase.Open, flight.phase) }
    }

    private fun hold(hold: MediaFlightHold): PixelMap {
        composeRule.runOnIdle { flight.hold = hold }
        return step()
    }

    /** A point just inside the page's laid out corners: where the page is, unless a hold has moved it. */
    private fun PixelMap.assertLaidOut() {
        listOf(
            PAGE.left + EDGE to PAGE.top + EDGE,
            PAGE.right - EDGE to PAGE.top + EDGE,
            PAGE.left + EDGE to PAGE.bottom - EDGE,
            PAGE.right - EDGE to PAGE.bottom - EDGE,
            PAGE.center.x to PAGE.center.y,
        ).forEach { (x, y) -> assertAt(x.toInt(), y.toInt(), PAGE_COLOUR) }
    }

    @Test
    fun `a hold that moves the open flight draws the page at the held rectangle and not where it is laid out`() {
        restOpen().assertLaidOut()

        val pixels = hold(MediaFlightHold(Offset(0f, HOLD_DOWN), HOLD_SCALE))

        val held = held(Offset(0f, HOLD_DOWN), HOLD_SCALE)
        listOf(held.center, Offset(held.left + EDGE, held.top + EDGE), Offset(held.right - EDGE, held.bottom - EDGE))
            .forEach { pixels.assertAt(it.x.toInt(), it.y.toInt(), PAGE_COLOUR) }
        // Laid out and not held: the corners of the page's own rectangle.
        listOf(
            PAGE.left + EDGE to PAGE.top + EDGE,
            PAGE.right - EDGE to PAGE.top + EDGE,
            PAGE.left + EDGE to PAGE.bottom - EDGE,
        ).forEach { (x, y) -> pixels.assertNotAt(x.toInt(), y.toInt(), PAGE_COLOUR) }
        // Held down: the strip the held page has left at the top of its place is empty, and the one it moved into
        // below it is not.
        pixels.assertNotAt(held.center.x.toInt(), (PAGE.top + EDGE).toInt(), PAGE_COLOUR)
        pixels.assertAt(held.center.x.toInt(), (held.bottom - EDGE).toInt(), PAGE_COLOUR)
    }

    @Test
    fun `a hold that only moves the page sideways or only scales it moves it too`() {
        restOpen()

        val aside = hold(MediaFlightHold(Offset(ASIDE, 0f), 1f))
        aside.assertAt((PAGE.right + ASIDE - EDGE).toInt(), PAGE.center.y.toInt(), PAGE_COLOUR)
        aside.assertNotAt((PAGE.left + EDGE).toInt(), PAGE.center.y.toInt(), PAGE_COLOUR)

        val scaled = hold(MediaFlightHold(Offset.Zero, HOLD_SCALE))
        scaled.assertAt(PAGE.center.x.toInt(), PAGE.center.y.toInt(), PAGE_COLOUR)
        scaled.assertNotAt((PAGE.left + EDGE).toInt(), (PAGE.top + EDGE).toInt(), PAGE_COLOUR)
    }

    @Test
    fun `a hold that only changes the scrim draws the page where it is laid out`() {
        restOpen()

        hold(MediaFlightHold(Offset.Zero, 1f, scrim = 0.4f)).assertLaidOut()
        hold(MediaFlightHold(Offset.Zero, 1f, scrim = 0.4f, velocity = Offset(0f, 900f))).assertLaidOut()
    }

    @Test
    fun `no hold draws the page where it is laid out`() {
        restOpen().assertLaidOut()
        hold(MediaFlightHold.None).assertLaidOut()
    }

    @Test
    fun `when the hold returns to none the next frame is drawn laid out`() {
        restOpen()
        hold(MediaFlightHold(Offset(0f, HOLD_DOWN), HOLD_SCALE))
            .assertNotAt((PAGE.left + EDGE).toInt(), (PAGE.top + EDGE).toInt(), PAGE_COLOUR)

        hold(MediaFlightHold.None).assertLaidOut()
    }

    @Test
    fun `a held page that is held again at another place follows it`() {
        restOpen()
        hold(MediaFlightHold(Offset(0f, HOLD_DOWN), HOLD_SCALE))

        val pixels = hold(MediaFlightHold(Offset(0f, -HOLD_DOWN), HOLD_SCALE))

        val held = held(Offset(0f, -HOLD_DOWN), HOLD_SCALE)
        pixels.assertAt(held.center.x.toInt(), held.center.y.toInt(), PAGE_COLOUR)
        pixels.assertNotAt(held.center.x.toInt(), (PAGE.bottom - EDGE).toInt(), PAGE_COLOUR)
    }

    /** The page's rectangle scaled by [scale] about its centre and moved by [offset], in the scene's pixels. */
    private fun held(
        offset: Offset,
        scale: Float,
    ): Rect {
        val centre = PAGE.center + offset
        return Rect(
            centre.x - PAGE.width * scale / 2f,
            centre.y - PAGE.height * scale / 2f,
            centre.x + PAGE.width * scale / 2f,
            centre.y + PAGE.height * scale / 2f,
        )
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
    fun `once the page has a picture it takes over a frame later and flies at the flight's rectangle`() {
        show()
        depart()
        repeat(FRAMES_IN) { step() }
        assertTrue("no longer opening", opening())
        assertNotNull(flight.still)

        pageShown = true
        step()
        // The draw tells the flight after it, not inside it: the frame that follows has the hand-over.
        composeRule.mainClock.advanceTimeByFrame()
        assertNull(flight.still)
        val pixels = step()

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
        step()
        composeRule.mainClock.advanceTimeByFrame()
        assertNull(flight.still)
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
        assertEquals(KEY, flight.away)
    }

    @Test
    fun `a page whose origin picture is the very bitmap that flies takes over a frame after its first draw`() {
        pageOriginPicture = bubblePicture
        show(pageMarker = false)
        depart()

        step()
        composeRule.mainClock.advanceTimeByFrame()
        assertNull(flight.still)
        val pixels = step()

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

    @Test
    fun `a page of another chat than the flight's draws at rest and never becomes its page`() {
        pageChat = OTHER_CHAT
        show()
        depart()
        val centre = PAGE.center

        repeat(FRAMES_IN) { step().assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR) }
        stepUntil({ !opening() }) { it.assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR) }

        assertNull(flight.page)
        assertEquals(KEY, flight.away)
    }

    @Test
    fun `a page with no picture inside takes over, a frame after the draw that found it so`() {
        show(pageMarker = false, pageOriginMarker = false)
        depart()
        assertNotNull(flight.still)

        step()
        // The draw found no picture to wait for; what it says goes after the draw, not inside it.
        assertNotNull("the still was handed over inside the draw", flight.still)
        composeRule.mainClock.advanceTimeByFrame()

        assertNull(flight.still)
        val pixels = step()
        val flying = flyingNow()
        pixels.assertAt(flying.center.x.toInt(), flying.center.y.toInt(), PAGE_COLOUR)
    }

    @Test
    fun `the page's end is the same one while its box has not moved and another one after it has`() {
        show()
        depart()
        repeat(FRAMES_IN) { step() }
        val page = checkNotNull(flight.page)

        val first = checkNotNull(page.end())
        assertSame(first, page.end())
        step()
        assertSame(first, page.end())

        pageShift = IntOffset(SHIFT, 0)
        step()
        val moved = checkNotNull(page.end())

        assertNotSame(first, moved)
        assertEquals(first.visible.left + SHIFT, moved.visible.left, 0.5f)
        assertSame(moved, page.end())
    }

    private companion object {
        const val SHIFT = 20
        const val OTHER_CHAT = 2L
        const val FRAMES_IN = 4
        const val EDGE = 6f
        const val HOLD_DOWN = 100f
        const val HOLD_SCALE = 0.5f
        const val ASIDE = 30f
    }
}
