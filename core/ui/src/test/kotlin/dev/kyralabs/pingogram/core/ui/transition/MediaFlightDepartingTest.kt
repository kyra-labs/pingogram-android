package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.ui.trace.OverlayTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * `flight.depart` while a media is still flying back, and a bubble that leaves the layout while its media flies, both
 * through a [MediaFlightHost]'s driver: the media that is away is finished with first, and a flight goes on to the
 * place its bubble last had.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightDepartingTest : MediaFlightSceneTest() {
    private var landed = 0

    @Before
    fun noTraceSections() = ShadowTrace.reset()

    /** The scene with both bubbles, its media flown to the page and at rest there. */
    private fun open() {
        pageShown = true
        otherBubbleShown = true
        show()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
    }

    private fun land(): Boolean = composeRule.runOnIdle { flight.land { landed++ } }

    /** The media on its way back, [HANDFUL] frames in: far from its bubble, with the close still to run. */
    private fun backHalfWay(): Rect {
        assertTrue(land())
        repeat(HANDFUL) { step() }
        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(0, landed)
        return flyingNow()
    }

    private fun exitTraced() = ShadowTrace.getCurrentAsyncSections().any { it.sectionName == OverlayTrace.EXIT }

    private fun Rect.distanceTo(other: Rect): Float = (center - other.center).getDistance()

    private fun keepsFlying(): Boolean = flight.frame(MediaFlightFrame())

    @Test
    fun `departing another media on its way back lands the first once and starts at the other bubble`() {
        open()
        val back = backHalfWay()
        assertTrue("the first media is not away from its bubble: $back", back.distanceTo(BUBBLE) > FAR_PX)
        assertTrue("the way back is not traced", exitTraced())

        assertTrue(depart(OTHER_MESSAGE))

        assertEquals("the first media's viewer was not told at once", 1, landed)
        assertFalse("the way back is still traced", exitTraced())
        assertEquals(OTHER_KEY, flight.away)
        assertSame(otherBubblePicture, flight.still)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        val first = step()
        val flying = flyingNow()
        assertEquals(OTHER_BUBBLE.center.x, flying.center.x, NEAR_PX)
        assertEquals(OTHER_BUBBLE.center.y, flying.center.y, NEAR_PX)
        assertEquals(OTHER_BUBBLE.width, flying.width, NEAR_PX)
        first.assertAt(OTHER_BUBBLE.center.x.toInt(), OTHER_BUBBLE.center.y.toInt(), OTHER_BUBBLE_PICTURE)
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        repeat(HANDFUL) { step() }
        assertEquals("the first media landed again", 1, landed)
        assertEquals(OTHER_KEY, flight.away)
    }

    @Test
    fun `departing the media that is on its way back turns it round from where it is`() {
        open()
        val back = backHalfWay()
        val awayFromBubble = back.distanceTo(BUBBLE)
        assertTrue("the media is not away from its bubble: $back", awayFromBubble > FAR_PX)

        assertTrue(depart())

        assertEquals("its viewer was not told at once", 1, landed)
        assertFalse("the way back is still traced", exitTraced())
        assertEquals(KEY, flight.away)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        step()
        val first = flyingNow()
        assertTrue(
            "the media jumped to its bubble: $first, it was at $back",
            first.distanceTo(BUBBLE) > awayFromBubble / 2,
        )
        assertTrue("the media jumped from $back to $first", first.distanceTo(back) < awayFromBubble / 2)
        var farthest = first.distanceTo(BUBBLE)
        stepUntil({ flight.phase == MediaFlightPhase.Open }) {
            farthest = maxOf(farthest, flyingNow().distanceTo(BUBBLE))
        }
        assertTrue("the media never went on from where it was: $farthest", farthest > awayFromBubble)
        assertEquals(1, landed)
    }

    @Test
    fun `a bubble that leaves while its media opens is still flown from`() {
        pageShown = true
        show()
        depart()
        repeat(HANDFUL) { step() }
        val before = flyingNow()

        bubbleShown = false
        // The removal is applied in the second frame after the write, on this clock.
        repeat(2) { step() }

        assertNull("the bubble is still an origin", flight.origin(KEY))
        assertTrue("the flight stopped with its bubble", keepsFlying())
        val after = flyingNow()
        assertTrue("the media went back from $before to $after", after.distanceTo(BUBBLE) > before.distanceTo(BUBBLE))
        assertTrue("the media jumped from $before to $after", after.distanceTo(before) < JUMP_PX)
        val reach = BUBBLE.inflate(OVERSHOOT_PX).union(PAGE.inflate(OVERSHOOT_PX))
        stepUntil({ flight.phase == MediaFlightPhase.Open }) {
            assertTrue("the flight stopped with its bubble", keepsFlying())
            assertTrue("the media left its way: ${flyingNow()}", reach.contains(flyingNow()))
        }
        assertEquals(PAGE.center.x, flyingNow().center.x, NEAR_PX)
        assertEquals(PAGE.center.y, flyingNow().center.y, NEAR_PX)
    }

    @Test
    fun `a bubble that leaves while its media flies back is landed on where it last was`() {
        open()
        assertTrue(land())
        repeat(HANDFUL) { step() }

        bubbleShown = false
        repeat(2) { step() }

        assertNull("the bubble is still an origin", flight.origin(KEY))
        var last = flyingNow()
        var frames = 0
        stepUntil({ landed > 0 }) {
            if (flight.phase == MediaFlightPhase.Closing) {
                assertTrue("the flight stopped with its bubble", keepsFlying())
                last = flyingNow()
                frames++
            }
        }

        assertTrue("no frame of the way back was seen", frames > 0)
        assertEquals(BUBBLE.center.x, last.center.x, NEAR_PX)
        assertEquals(BUBBLE.center.y, last.center.y, NEAR_PX)
        assertEquals(1, landed)
        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0f, flight.scrim, 0f)
    }

    @Test
    fun `once the flight has ended the place of a bubble that left is forgotten`() {
        pageShown = true
        show()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        bubbleShown = false
        repeat(2) { step() }
        assertTrue("the flight stopped with its bubble", keepsFlying())

        composeRule.runOnIdle { flight.drop() }
        step()

        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertFalse(depart())
        assertNull(flight.away)
        assertNull(flight.still)
        assertFalse(keepsFlying())
    }

    private fun Rect.union(other: Rect) =
        Rect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

    private fun Rect.contains(other: Rect) =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    private companion object {
        const val HANDFUL = 5
        const val NEAR_PX = 3f
        const val FAR_PX = 40f
        const val JUMP_PX = 150f
        const val OVERSHOOT_PX = 60f
    }
}
