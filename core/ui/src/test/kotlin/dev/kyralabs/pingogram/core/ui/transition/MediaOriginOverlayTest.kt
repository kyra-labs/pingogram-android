package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a bubble draws over its media ([mediaOriginOverlay], `docs/adr/0053-media-viewer-flight.md`, decisions 2 and
 * 4), in pixels on the test clock: drawn in place while nothing is away, recorded while its media is away and drawn on
 * the flying media at its place in it, scaled with its width, at the opposite of the flight's own scrim. Every colour
 * is solid and different; a colour is "near" another within [TOLERANCE] per channel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaOriginOverlayTest : MediaFlightSceneTest() {
    private val overlayRect get() = overlayAt.translate(BUBBLE.topLeft)

    /** The scene, its overlay, a frame drawn and the pixels of that frame: what the bubble shows at rest. */
    private fun rest(
        colour: Color? = OVERLAY,
        at: Rect = OVERLAY_START,
    ): PixelMap {
        overlayColour = colour
        overlayAt = at
        show()
        return step()
    }

    /** The scene, its media flown to the page and at rest there. */
    private fun restOpen(): PixelMap {
        rest()
        depart()
        repeat(FRAMES_IN) { step() }
        pageShown = true
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        return step().also { assertEquals(MediaFlightPhase.Open, flight.phase) }
    }

    /** Where the overlay is drawn in the flight's frame now: its centre at the media's fractions, scaled with it. */
    private fun riding(): Rect {
        val frame = MediaFlightFrame()
        assertTrue("no flight to follow", flight.frame(frame))
        val from = frame.origin.rect().translate(-origin)
        val to = frame.visible.rect().translate(-origin)
        val scale = to.width / from.width
        val at = overlayRect
        val centre =
            Offset(
                to.left + (at.center.x - from.left) / from.width * to.width,
                to.top + (at.center.y - from.top) / from.height * to.height,
            )
        return Rect(
            centre.x - at.width * scale / 2f,
            centre.y - at.height * scale / 2f,
            centre.x + at.width * scale / 2f,
            centre.y + at.height * scale / 2f,
        )
    }

    private fun androidx.compose.ui.geometry.MutableRect.rect() = Rect(left, top, right, bottom)

    /** [colour] at the centre of [rect] and just inside each of its corners. */
    private fun PixelMap.assertFilled(
        rect: Rect,
        colour: Color,
    ) {
        corners(rect).forEach { (x, y) -> assertAt(x, y, colour) }
    }

    private fun corners(rect: Rect): List<Pair<Int, Int>> =
        listOf(
            rect.center.x to rect.center.y,
            rect.left + INSET to rect.top + INSET,
            rect.right - INSET to rect.top + INSET,
            rect.left + INSET to rect.bottom - INSET,
            rect.right - INSET to rect.bottom - INSET,
        ).map { (x, y) -> x.toInt() to y.toInt() }

    private fun PixelMap.equalsOver(
        other: PixelMap,
        rect: Rect,
    ): Boolean =
        (rect.top.toInt() until rect.bottom.toInt()).all { y ->
            (rect.left.toInt() until rect.right.toInt()).all { x -> this[x, y] == other[x, y] }
        }

    /** Steps until the flying media no longer covers the overlay's place in the bubble. */
    private fun stepUntilUncovered(): PixelMap {
        var pixels = step()
        var frames = 0
        while (frames++ < MAX_FRAMES && flyingVisible().overlaps(overlayRect.deflate(INSET))) pixels = step()
        assertFalse("the flying media still covers the bubble", flyingVisible().overlaps(overlayRect.deflate(INSET)))
        return pixels
    }

    private fun flyingVisible(): Rect {
        val frame = MediaFlightFrame().also { flight.frame(it) }
        return frame.visible.rect().translate(-origin)
    }

    private fun land(onLanded: () -> Unit = {}): Boolean = composeRule.runOnIdle { flight.land(onLanded) }

    @Test
    fun `with no flight under way the overlay is drawn in place over the bubble`() {
        val pixels = rest()

        pixels.assertFilled(overlayRect, OVERLAY)
        pixels.assertAt((overlayRect.right + INSET).toInt(), overlayRect.center.y.toInt(), BUBBLE_OWN)
        pixels.assertAt(overlayRect.center.x.toInt(), (overlayRect.bottom + INSET).toInt(), BUBBLE_OWN)
    }

    @Test
    fun `an overlay outside any origin is drawn in place before, during and after a flight`() {
        outsideOverlayColour = OUTSIDE_OVERLAY
        val before = rest()
        before.assertFilled(OUTSIDE, OUTSIDE_OVERLAY)

        depart()
        repeat(FRAMES_IN) { step().assertFilled(OUTSIDE, dimmed(OUTSIDE_OVERLAY)) }
        composeRule.runOnIdle { flight.drop() }
        stepUntil({ flight.away == null })
        step().assertFilled(OUTSIDE, OUTSIDE_OVERLAY)
    }

    @Test
    fun `an overlay with no flight in the composition is drawn in place`() {
        composeRule.setContent {
            val density = LocalDensity.current

            fun Number.px() = with(density) { toInt().toDp() }
            PingogramTheme(dynamicColor = false) {
                Box(Modifier.size(SCENE_WIDTH.px(), SCENE_HEIGHT.px()).background(BACKGROUND).testTag(SCENE)) {
                    Box(
                        Modifier
                            .offset { IntOffset(BUBBLE.left.toInt(), BUBBLE.top.toInt()) }
                            .size(BUBBLE.width.px(), BUBBLE.height.px())
                            .mediaOrigin(MESSAGE, RoundedCornerShape(0))
                            .background(BUBBLE_OWN),
                    ) {
                        Box(
                            Modifier
                                .offset { IntOffset(OVERLAY_START.left.toInt(), OVERLAY_START.top.toInt()) }
                                .size(OVERLAY_START.width.px(), OVERLAY_START.height.px())
                                .mediaOriginOverlay()
                                .background(OVERLAY),
                        )
                    }
                    Box(
                        Modifier
                            .offset { IntOffset(OUTSIDE.left.toInt(), OUTSIDE.top.toInt()) }
                            .size(OUTSIDE.width.px(), OUTSIDE.height.px())
                            .mediaOriginOverlay()
                            .background(OUTSIDE_OVERLAY),
                    )
                }
            }
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeByFrame()

        val pixels = composeRule.onNodeWithTag(SCENE).captureToImage().toPixelMap()

        pixels.assertFilled(OVERLAY_START.translate(BUBBLE.topLeft), OVERLAY)
        pixels.assertFilled(OUTSIDE, OUTSIDE_OVERLAY)
    }

    @Test
    fun `in the first frame of an opening the overlay is where it was and the media itself draws nothing in place`() {
        val before = rest()
        depart()

        val first = step()

        assertTrue("the flight is not at the bubble yet: ${flyingNow()}", flyingNow().overlaps(BUBBLE))
        // Where it was: the same colour at its centre and corners (the flight's first frame is the bubble's own).
        first.assertFilled(overlayRect, before[overlayRect.center.x.toInt(), overlayRect.center.y.toInt()])
        assertEquals(1f, flight.ride, FIRST_FRAME_RIDE_DELTA)
        assertTrue(before.equalsOver(first, overlayRect.deflate(INSET)))
        // Later, with the flying media gone from the bubble's place, the bubble's rectangle holds neither the
        // bubble's media nor the overlay: what is behind it, under the scrim.
        val away = stepUntilUncovered()
        away.assertBackdrop(overlayRect.center.x.toInt(), overlayRect.center.y.toInt())
        away.assertBackdrop((overlayRect.right + INSET).toInt(), overlayRect.center.y.toInt())
        away.assertNotAt(overlayRect.center.x.toInt(), overlayRect.center.y.toInt(), OVERLAY)
        away.assertNotAt((overlayRect.right + INSET).toInt(), overlayRect.center.y.toInt(), BUBBLE_OWN)
    }

    @Test
    fun `mid-opening the overlay is on the flying media, at its place in it, scaled with its width and fading out`() {
        rest()
        depart()
        val rides = mutableListOf<Float>()
        val scales = mutableListOf<Float>()

        stepUntil({ flight.phase != MediaFlightPhase.Opening }) { pixels ->
            val ride = flight.ride
            val rect = riding()
            val frame = MediaFlightFrame().also { flight.frame(it) }
            rides += ride
            scales += rect.width / OVERLAY_START.width
            assertEquals(frame.visible.width / frame.origin.width, rect.width / OVERLAY_START.width, SCALE_DELTA)
            // The flying picture's colour under it, towards the overlay's as the scrim comes in.
            pixels.assertAt(rect.center.x.toInt(), rect.center.y.toInt(), mix(BUBBLE_PICTURE, OVERLAY, ride))
            if (ride > FULL_ENOUGH) {
                pixels.assertFilled(rect, mix(BUBBLE_PICTURE, OVERLAY, ride))
                pixels.assertNotAt((rect.right + OUTSIDE_GAP).toInt(), rect.center.y.toInt(), OVERLAY)
            }
        }

        assertEquals("not falling: $rides", rides.sortedDescending(), rides)
        assertTrue("it never rode at full: $rides", rides.first() > FULL_ENOUGH)
        assertTrue("it never faded out: $rides", rides.last() < FADED_ENOUGH)
        assertTrue("it never grew: $scales", scales.max() > 1f + SCALE_DELTA)
        // The spring may overshoot its end: it grows until its peak.
        val growing = scales.take(scales.indexOf(scales.max()) + 1)
        assertEquals("not growing to its peak: $scales", growing.sorted(), growing)
    }

    @Test
    fun `an overlay centred in the media rides at the centre of the flying media`() {
        rest(at = OVERLAY_CENTRED)
        depart()

        repeat(FRAMES_IN) { step() }
        val pixels = step()

        val frame = MediaFlightFrame().also { flight.frame(it) }
        val visible = frame.visible.rect().translate(-origin)
        val rect = riding()
        assertEquals(visible.center.x, rect.center.x, CENTRE_DELTA)
        assertEquals(visible.center.y, rect.center.y, CENTRE_DELTA)
        pixels.assertAt(rect.center.x.toInt(), rect.center.y.toInt(), mix(BUBBLE_PICTURE, OVERLAY, flight.ride))
    }

    @Test
    fun `at rest open nothing of the overlay is drawn on the viewer's picture or in the bubble`() {
        val pixels = restOpen()

        val rect = riding()
        pixels.assertFilled(rect, PAGE_COLOUR)
        pixels.assertBackdrop(overlayRect.center.x.toInt(), overlayRect.center.y.toInt())
        assertEquals(0f, flight.ride, 0f)
    }

    @Test
    fun `held by the finger the open flight still draws no overlay, whatever the hold's scrim`() {
        restOpen()
        composeRule.runOnIdle { flight.hold = MediaFlightHold(Offset(0f, HOLD_DOWN), HOLD_SCALE, scrim = HELD_SCRIM) }

        val pixels = step()

        assertEquals(0f, flight.ride, 0f)
        assertEquals(HELD_SCRIM, flight.scrim, SCALE_DELTA)
        pixels.assertFilled(riding(), PAGE_COLOUR)
        pixels.assertBackdrop(overlayRect.center.x.toInt(), overlayRect.center.y.toInt())
    }

    @Test
    fun `closing brings the overlay back on the flying media at its place, fading in`() {
        restOpen()
        land()
        val rides = mutableListOf<Float>()

        stepUntil({ flight.landed || flight.phase == MediaFlightPhase.Idle }) { pixels ->
            // The frame that has landed is the next test's.
            if (flight.landed) return@stepUntil
            val ride = flight.ride
            val rect = riding()
            rides += ride
            pixels.assertAt(rect.center.x.toInt(), rect.center.y.toInt(), mix(PAGE_COLOUR, OVERLAY, ride))
            if (ride > FULL_ENOUGH) pixels.assertFilled(rect, mix(PAGE_COLOUR, OVERLAY, ride))
        }

        assertEquals("not rising: $rides", rides.sorted(), rides)
        assertTrue("it started shown: $rides", rides.first() < FADED_ENOUGH)
        assertTrue("it never came back: $rides", rides.last() > FULL_ENOUGH)
    }

    @Test
    fun `from the landing the overlay is drawn once, at the colour it had before the opening`() {
        // The bubble's picture is the one that flies, so the overlay is over the same pixels in flight and in place.
        bubblePicture = filled(BUBBLE_OWN)
        val before = rest(OVERLAY_GLASS)
        val inPlace = before[overlayRect.center.x.toInt(), overlayRect.center.y.toInt()]
        assertNotEquals(OVERLAY_GLASS, inPlace)
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
        land()
        var landedFrames = 0

        stepUntil({ flight.away == null }) { pixels ->
            if (flight.landed) {
                // It still rides, on the bubble's own picture, which the overshoot moves by less than the middle.
                landedFrames++
                assertEquals(1f, flight.ride, 0f)
                pixels.assertFilled(Rect(overlayRect.center, MIDDLE), inPlace)
            }
        }

        assertTrue("never landed", landedFrames > 0)
        // The same frame, after the flight: in place and once.
        step().assertFilled(overlayRect, inPlace)
    }

    @Test
    fun `after the flight the bubble's rectangle is drawn as it was before the opening, pixel for pixel`() {
        val before = rest()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
        land()
        stepUntil({ flight.away == null })

        val after = step()

        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertTrue("the bubble is drawn differently", before.equalsOver(after, BUBBLE))
    }

    @Test
    fun `it rides on the stand-in's still and, once the page has taken over, on the page, and is not lost between`() {
        rest()
        depart()
        repeat(FRAMES_IN) { step() }
        assertTrue(flight.still != null)
        val onStill = step()
        riding().let {
            onStill.assertAt(
                it.center.x.toInt(),
                it.center.y.toInt(),
                mix(BUBBLE_PICTURE, OVERLAY, flight.ride),
            )
        }

        pageShown = true
        var takeOver: PixelMap? = null
        var frames = 0
        while (takeOver == null && frames++ < MAX_FRAMES) {
            val pixels = step()
            if (flight.still == null) takeOver = pixels
        }

        val pixels = checkNotNull(takeOver) { "the page never took over" }
        val rect = riding()
        val ride = flight.ride
        assertTrue("faded out before the take-over: $ride", ride > FADED_ENOUGH)
        pixels.assertAt(rect.center.x.toInt(), rect.center.y.toInt(), mix(PAGE_COLOUR, OVERLAY, ride))
        pixels.assertFilled(rect, mix(PAGE_COLOUR, OVERLAY, ride))
        // And in the frames after it, on the page.
        val next = step()
        val nextRect = riding()
        next.assertAt(nextRect.center.x.toInt(), nextRect.center.y.toInt(), mix(PAGE_COLOUR, OVERLAY, flight.ride))
    }

    @Test
    fun `an overlay that enters the composition while the media is away records and rides without a crash`() {
        overlayColour = OVERLAY
        show()
        step()
        overlayAt = OVERLAY_START
        // The overlay is composed only now: its first draw is while the media is away.
        overlayColour = null
        depart()
        repeat(FRAMES_IN) { step() }
        overlayColour = OVERLAY

        val pixels = step()

        val rect = riding()
        assertTrue("it faded out already: ${flight.ride}", flight.ride > FADED_ENOUGH)
        pixels.assertAt(rect.center.x.toInt(), rect.center.y.toInt(), mix(BUBBLE_PICTURE, OVERLAY, flight.ride))
    }

    @Test
    fun `a bubble composed while its media is already away draws no overlay in place and survives a flight`() {
        overlayColour = OVERLAY
        composeRule.runOnIdle { flight.away = MESSAGE }
        show()

        val away = step()

        away.assertBackdrop(overlayRect.center.x.toInt(), overlayRect.center.y.toInt())
        away.assertNotAt(overlayRect.center.x.toInt(), overlayRect.center.y.toInt(), OVERLAY)
        composeRule.runOnIdle { flight.away = null }
        step().assertFilled(overlayRect, OVERLAY)
        depart()
        repeat(FRAMES_IN) { step() }
        step().assertNotAt(overlayRect.center.x.toInt(), overlayRect.center.y.toInt(), OVERLAY)
    }

    @Test
    fun `an overlay under a layer of its own is still drawn in the first frame of the opening`() {
        overlayLayered = true
        rest().assertFilled(overlayRect, OVERLAY)
        depart()

        step().assertFilled(overlayRect, OVERLAY)
    }

    @Test
    fun `an overlay under a layer of its own between the bubble and itself rides from the second frame on`() {
        overlayLayered = true
        rest()
        depart()
        step()

        repeat(FRAMES_IN) {
            val pixels = step()
            val rect = riding()
            assertTrue("it faded out already: ${flight.ride}", flight.ride > FADED_ENOUGH)
            pixels.assertFilled(rect, mix(BUBBLE_PICTURE, OVERLAY, flight.ride))
        }
        // The media is away: nothing of it in place either.
        stepUntilUncovered().assertBackdrop(overlayRect.center.x.toInt(), overlayRect.center.y.toInt())
    }

    /** [colour] under the flight's scrim now: the host's black at the scrim's alpha over the whole scene. */
    private fun dimmed(colour: Color) = mix(colour, Color.Black, flight.scrim)

    /** [over] drawn at [alpha] on [under], channel by channel in the framebuffer's colours (not a perceptual blend). */
    private fun mix(
        under: Color,
        over: Color,
        alpha: Float,
    ) = Color(
        under.red + (over.red - under.red) * alpha,
        under.green + (over.green - under.green) * alpha,
        under.blue + (over.blue - under.blue) * alpha,
    )

    private fun assertNotEquals(
        unexpected: Color,
        actual: Color,
    ) = assertTrue("$actual is $unexpected", unexpected != actual)

    private companion object {
        /** Half the side of the overlay's middle that a landing's overshoot leaves covered, in pixels. */
        const val MIDDLE = 3f

        const val FRAMES_IN = 5
        const val INSET = 3f
        const val OUTSIDE_GAP = 3f
        const val FULL_ENOUGH = 0.3f
        const val FADED_ENOUGH = 0.02f
        const val SCALE_DELTA = 0.001f
        const val CENTRE_DELTA = 0.01f
        const val FIRST_FRAME_RIDE_DELTA = 0.05f
        const val HOLD_DOWN = 200f
        const val HOLD_SCALE = 0.9f
        const val HELD_SCRIM = 0.5f
        val OVERLAY = Color.White
        val OVERLAY_GLASS = Color.White.copy(alpha = 0.5f)
        val OUTSIDE_OVERLAY = Color(0xFFFF8000)
    }
}
