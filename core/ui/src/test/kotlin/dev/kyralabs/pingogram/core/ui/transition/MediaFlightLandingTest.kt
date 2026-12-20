package dev.kyralabs.pingogram.core.ui.transition

import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.abs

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
                // From the landing on, the bubble's own picture flies in the page's place.
                val flown = if (flight.landed) BUBBLE_PICTURE else PAGE_COLOUR
                pixels.assertAt(flying.center.x.toInt(), flying.center.y.toInt(), flown)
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

    /** What one frame of a closing flight showed: its pixels, the flight's state after it, and its rectangle. */
    private class ClosingFrame(
        val pixels: PixelMap,
        val landed: Boolean,
        val still: ImageBitmap?,
        val flying: Rect?,
    )

    /** Every frame from the call of `land` to the one in which the flight ended, the last. */
    private fun closingFrames(): List<ClosingFrame> {
        val frames = mutableListOf<ClosingFrame>()
        stepUntil({ landed > 0 }) {
            val closing = flight.phase == MediaFlightPhase.Closing
            frames += ClosingFrame(it, flight.landed, flight.still, if (closing) flyingNow() else null)
        }
        return frames
    }

    /** The index of the first frame in which the flight had reached the bubble, with a frame before and after it. */
    private fun List<ClosingFrame>.landingIndex(): Int {
        val index = indexOfFirst { it.landed }
        assertTrue("never landed: ${map { it.landed }}", index > 0)
        assertTrue("no frame between the landing and the end", index < size - 1)
        return index
    }

    private fun PixelMap.assertNoneOf(colour: Color) {
        for (x in 0 until SCENE_WIDTH step GRID) {
            for (y in 0 until SCENE_HEIGHT step GRID) assertNotAt(x, y, colour)
        }
    }

    @Test
    fun `when the page has flown the bubble's picture becomes the still in the frame it lands and stays to the end`() {
        open()
        land()

        val frames = closingFrames()
        val first = frames.landingIndex()

        assertTrue(frames.subList(0, first).all { it.still == null })
        val picture = checkNotNull(flight.originPicture(MESSAGE))
        assertSame(bubblePicture, picture)
        frames.subList(first, frames.size - 1).forEach { assertSame(picture, it.still) }
        assertNull(frames.last().still)
        assertNull(flight.still)
        assertFalse(flight.landed)
    }

    @Test
    fun `from the landing the bubble's picture is drawn at the flight's rectangle and nothing of the page is`() {
        open()
        land()

        val frames = closingFrames()
        val first = frames.landingIndex()

        frames.subList(0, first).forEach { frame ->
            val centre = checkNotNull(frame.flying).center
            frame.pixels.assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR)
        }
        frames.subList(first, frames.size - 1).forEach { frame ->
            val centre = checkNotNull(frame.flying).center
            frame.pixels.assertAt(centre.x.toInt(), centre.y.toInt(), BUBBLE_PICTURE)
            frame.pixels.assertNoneOf(PAGE_COLOUR)
        }
        frames.last().pixels.assertNoneOf(BUBBLE_PICTURE)
    }

    @Test
    fun `at the hand-over the picture's edges move on by no more than the frames before them did`() {
        open()
        land()

        val frames = closingFrames()
        val first = frames.landingIndex()

        val earlier = checkNotNull(frames[first - 2].pixels.boundsOf(PAGE_COLOUR))
        val before = checkNotNull(frames[first - 1].pixels.boundsOf(PAGE_COLOUR))
        val at = checkNotNull(frames[first].pixels.boundsOf(BUBBLE_PICTURE))
        // The page and the still are clipped to the same visible part, so their edges are those of the same picture.
        val lastMove =
            listOf(
                abs(before.left - earlier.left),
                abs(before.top - earlier.top),
                abs(before.right - earlier.right),
                abs(before.bottom - earlier.bottom),
            )
        val handOver =
            listOf(
                abs(at.left - before.left),
                abs(at.top - before.top),
                abs(at.right - before.right),
                abs(at.bottom - before.bottom),
            )
        handOver.zip(lastMove).forEach { (jump, move) ->
            assertTrue("edges jumped $handOver after moving $lastMove", jump <= move + NEAR_PX)
        }
    }

    @Test
    fun `a bubble without a picture leaves the still null and the page flying to the end`() {
        open()
        bubblePicture = null
        land()

        val frames = closingFrames()
        val first = frames.landingIndex()

        assertTrue(frames.all { it.still == null })
        frames.subList(0, frames.size - 1).forEach { frame ->
            val centre = checkNotNull(frame.flying).center
            frame.pixels.assertAt(centre.x.toInt(), centre.y.toInt(), PAGE_COLOUR)
        }
        assertTrue(first < frames.size - 1)
        frames.last().pixels.assertAt(BUBBLE.center.x.toInt(), BUBBLE.center.y.toInt(), BUBBLE_OWN)
    }

    @Test
    fun `landing on another message's bubble the still is that bubble's picture`() {
        otherBubbleShown = true
        open()
        composeRule.runOnIdle {
            pageId = OTHER_MESSAGE
            flight.away = OTHER_MESSAGE
        }
        step()
        land()

        val frames = closingFrames()
        val first = frames.landingIndex()

        val picture = checkNotNull(flight.originPicture(OTHER_MESSAGE))
        assertSame(otherBubblePicture, picture)
        assertTrue(picture !== bubblePicture)
        assertSame(picture, frames[first].still)
        frames.subList(first, frames.size - 1).forEach { assertSame(picture, it.still) }
        assertNull(frames.last().still)
        val centre = checkNotNull(frames[first].flying).center
        frames[first].pixels.assertAt(centre.x.toInt(), centre.y.toInt(), OTHER_BUBBLE_PICTURE)
    }

    /** The box of the pixels that are [colour] (coarsely, every other pixel), null without one. */
    private fun PixelMap.boundsOf(colour: Color): Rect? {
        val xs = (0 until width step 2).filter { x -> (0 until height step 2).any { this[x, it].isNear(colour) } }
        val ys = (0 until height step 2).filter { y -> (0 until width step 2).any { this[it, y].isNear(colour) } }
        return if (xs.isEmpty() || ys.isEmpty()) {
            null
        } else {
            Rect(xs.first().toFloat(), ys.first().toFloat(), xs.last() + 1f, ys.last() + 1f)
        }
    }

    private fun Color.isNear(other: Color) =
        maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) <= COLOUR_TOLERANCE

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
        const val GRID = 8
        const val COLOUR_TOLERANCE = 2f / 255f
    }
}
