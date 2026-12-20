package dev.kyralabs.pingogram.core.ui.transition

import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * `flight.land` through a [MediaFlightHost]'s driver (`docs/adr/0053-media-viewer-flight.md`, decision 4): the media
 * that is away flies back to the bubble of its message, and `onLanded` comes in the frame the flight ends.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightLandingTest : MediaFlightSceneTest() {
    private var landed = 0

    @After
    fun animationsOn() = setAnimatorDurationScale(1f)

    /** The scene, its media flown to the page and at rest there. */
    private fun open() {
        pageShown = true
        show()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
    }

    private fun land(): Boolean = composeRule.runOnIdle { flight.land { landed++ } }

    /** Steps until `onLanded` was called, handing each frame's pixels on; the last one is the landing frame. */
    private fun stepToLanding(each: (PixelMap) -> Unit = {}): PixelMap {
        var last: PixelMap? = null
        stepUntil({ landed > 0 }) {
            each(it)
            last = it
        }
        return checkNotNull(last) { "the flight had ended before the first frame" }
    }

    @Test
    fun `landing returns true, closes at once and calls back only in the frame the flight ends`() {
        open()

        assertTrue(land())

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(0, landed)
        stepUntil({ landed > 0 }) {
            if (landed == 0) {
                assertEquals(MediaFlightPhase.Closing, flight.phase)
                assertEquals(MESSAGE, flight.away)
            }
        }
        assertEquals(1, landed)
        assertNull(flight.away)
        assertNull(flight.still)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        repeat(HANDFUL) { step() }
        assertEquals(1, landed)
    }

    @Test
    fun `the scrim only falls to zero while landing and the bubble is landed on before the end`() {
        open()
        val scrims = mutableListOf(flight.scrim)
        val landedFlags = mutableListOf<Boolean>()
        land()

        stepToLanding {
            scrims += flight.scrim
            landedFlags += flight.landed
        }
        scrims += flight.scrim

        assertEquals("not non-increasing: $scrims", scrims.sortedDescending(), scrims)
        assertEquals(0f, flight.scrim, 0f)
        assertTrue("landed never became true before the end: $landedFlags", landedFlags.any { it })
        assertFalse("landed is already true in the first frame", landedFlags.first())
    }

    @Test
    fun `landing while the flight is still opening turns it around and ends idle`() {
        pageShown = true
        show()
        depart()
        repeat(HANDFUL) { step() }
        assertEquals(MediaFlightPhase.Opening, flight.phase)

        assertTrue(land())

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        stepToLanding()
        assertEquals(1, landed)
        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0f, flight.scrim, 0f)
    }

    @Test
    fun `landing with the media paged to another message lands on that message's bubble`() {
        otherBubbleShown = true
        open()
        composeRule.runOnIdle { flight.away = OTHER_MESSAGE }
        assertTrue(land())
        var last = flyingNow()

        val pixels = stepToLanding { if (flight.phase == MediaFlightPhase.Closing) last = flyingNow() }

        assertEquals(1, landed)
        // The last rectangle the flight drew is the other bubble's, within a pixel or two.
        assertEquals(OTHER_BUBBLE.center.x, last.center.x, NEAR_PX)
        assertEquals(OTHER_BUBBLE.center.y, last.center.y, NEAR_PX)
        assertEquals(OTHER_BUBBLE.width, last.width, NEAR_PX)
        val centre = OTHER_BUBBLE.center
        pixels.assertAt(centre.x.toInt(), centre.y.toInt(), OTHER_BUBBLE_OWN)
        pixels.assertAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), BUBBLE_OWN)
    }

    @Test
    fun `landing without a bubble for the message that is away ends the flight without a callback`() {
        open()
        bubbleShown = false
        // The removal is applied in the second frame after the write, on this clock.
        repeat(2) { step() }

        assertFalse(land())

        assertNull(flight.away)
        assertNull(flight.still)
        step()
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        repeat(HANDFUL) { step() }
        assertEquals(0, landed)
    }

    @Test
    fun `landing with reduced motion ends the flight without a callback`() {
        open()
        setAnimatorDurationScale(0f)
        shadowOf(Looper.getMainLooper()).idle()
        // The host hears of it a frame after the setting changed.
        repeat(2) { step() }

        assertFalse(land())

        assertNull(flight.away)
        step()
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0, landed)
    }

    @Test
    fun `landing with nothing away returns false and changes nothing`() {
        show()

        assertFalse(land())

        assertNull(flight.away)
        assertNull(flight.still)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        step()
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0, landed)
    }

    @Test
    fun `while closing the page is drawn at the flight's rectangle and not where it is laid out`() {
        open()
        land()
        var shrunk = 0

        stepToLanding { pixels ->
            if (flight.phase == MediaFlightPhase.Closing) {
                val flying = flyingNow()
                pixels.assertAt(flying.center.x.toInt(), flying.center.y.toInt(), PAGE_COLOUR)
                val outside = outsideFlying(flying)
                if (outside != null) {
                    pixels.assertNotAt(outside.first, outside.second, PAGE_COLOUR)
                    shrunk++
                }
            }
        }

        assertTrue("the page never drew smaller than its place", shrunk > 0)
    }

    @Test
    fun `the bubble draws nothing until it has landed and its own colour from then`() {
        open()
        land()
        var drawnOwn = 0

        val last =
            stepToLanding { pixels ->
                val spot = bubbleSpotOutside(flyingNow())
                if (landed == 0 && !flight.landed) {
                    pixels.assertNotAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), BUBBLE_OWN)
                    if (spot != null) pixels.assertNotAt(spot.first, spot.second, BUBBLE_OWN)
                } else if (landed == 0 && spot != null) {
                    pixels.assertAt(spot.first, spot.second, BUBBLE_OWN)
                    drawnOwn++
                }
            }

        assertTrue("the bubble's own colour was never seen under the flight", drawnOwn > 0)
        last.assertAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), BUBBLE_OWN)
    }

    @Test
    fun `after the end the bubble is drawn and nothing of the page remains`() {
        open()
        land()

        val last = stepToLanding()
        val next = step()

        listOf(last, next).forEach { pixels ->
            pixels.assertAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), BUBBLE_OWN)
            pixels.assertAt(BUBBLE.left.toInt() + 2, BUBBLE.top.toInt() + 2, BUBBLE_OWN)
            pixels.assertNotAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), PAGE_COLOUR)
            pixels.assertNotAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), BUBBLE_PICTURE)
        }
    }

    private fun outsideFlying(flying: Rect): Pair<Int, Int>? =
        listOf(
            PAGE.left + EDGE to PAGE.top + EDGE,
            PAGE.right - EDGE to PAGE.bottom - EDGE,
            PAGE.right - EDGE to PAGE.top + EDGE,
            PAGE.left + EDGE to PAGE.bottom - EDGE,
        ).firstOrNull { (x, y) -> x < flying.left || x > flying.right || y < flying.top || y > flying.bottom }
            ?.let { (x, y) -> x.toInt() to y.toInt() }

    /** A point of the bubble the flying rectangle does not cover, if there is one. */
    private fun bubbleSpotOutside(flying: Rect): Pair<Int, Int>? =
        listOf(
            BUBBLE.left + 1 to BUBBLE.top + 1,
            BUBBLE.right - 2 to BUBBLE.bottom - 2,
        ).firstOrNull { (x, y) -> x < flying.left || x > flying.right || y < flying.top || y > flying.bottom }
            ?.let { (x, y) -> x.toInt() to y.toInt() }

    private companion object {
        const val HANDFUL = 5
        const val EDGE = 6
        const val NEAR_PX = 3f
    }
}
