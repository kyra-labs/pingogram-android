package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The bubble's dim of its media along a flight, in pixels: the flying picture leaves as dim as the bubble drew it and
 * sheds the dim as the scrim comes in, on the stand-in, on the viewer's page and over the conversation's bars.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightDimTest : MediaFlightSceneTest() {
    private fun opening(): Boolean = flight.phase == MediaFlightPhase.Opening

    private fun departDimmed(
        dim: Float = DIM,
        bars: Boolean = false,
    ) {
        bubbleDim = dim
        bubblePicture = filled(Color.White)
        show(bars = bars)
        depart()
    }

    /** The frame's visible part in the scene's pixels. */
    private fun visibleNow(): Rect {
        val frame = MediaFlightFrame().also { flight.frame(it) }
        return Rect(frame.visible.left, frame.visible.top, frame.visible.right, frame.visible.bottom).translate(-origin)
    }

    /** How bright a picture is in the message area at the scrim of now. */
    private fun kept(): Float = 1f - DIM * (1f - flight.scrim)

    private fun PixelMap.atCentre(): Color {
        val centre = visibleNow().center
        return this[centre.x.toInt(), centre.y.toInt()]
    }

    private fun assertColour(
        expected: Color,
        actual: Color,
        tolerance: Float = TOLERANCE,
    ) {
        val off =
            maxOf(
                abs(actual.red - expected.red),
                abs(actual.green - expected.green),
                abs(actual.blue - expected.blue),
            )
        assertTrue("$actual, expected $expected within $tolerance at scrim ${flight.scrim}", off <= tolerance)
    }

    private fun Color.times(factor: Float) = Color(red * factor, green * factor, blue * factor)

    @Test
    fun `the flight departs as dim as the bubble and is at full brightness once open`() {
        departDimmed()

        val first = step()
        assertEquals(0f, flight.scrim, 0f)
        assertColour(Color.White.times(1f - DIM), first.atCentre())

        var last = first.atCentre().red
        var between = 0
        stepUntil({ !opening() }) { pixels ->
            val now = pixels.atCentre()
            assertColour(Color.White.times(kept()), now)
            assertTrue("darker than the frame before: $last to ${now.red}", now.red >= last)
            if (flight.scrim in PARTIAL) between++
            last = now.red
        }
        val open = step()

        assertTrue("no frame between departing and open", between > 0)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertNotNull("not the stand-in's pixels", flight.still)
        assertColour(Color.White, open.atCentre())
    }

    @Test
    fun `the dim stays within the flying picture`() {
        departDimmed()

        val pixels = step()

        val visible = visibleNow()
        pixels.assertBackdrop(visible.right.toInt() + OUTSIDE_BY, visible.center.y.toInt())
        pixels.assertBackdrop(visible.center.x.toInt(), visible.bottom.toInt() + OUTSIDE_BY)
    }

    @Test
    fun `without a dim the picture is its own colour from the first frame`() {
        departDimmed(dim = 0f)

        assertColour(Color.White, step().atCentre())
        stepUntil({ !opening() }) { assertColour(Color.White, it.atCentre()) }
    }

    @Test
    fun `on the way back the dim comes in again as the scrim goes`() {
        departDimmed()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
        var landed = false
        composeRule.runOnIdle { flight.land { landed = true } }
        var lowest = 1f

        stepUntil({ landed }) { pixels ->
            if (flight.phase == MediaFlightPhase.Closing) {
                assertColour(Color.White.times(kept()), pixels.atCentre())
                lowest = minOf(lowest, pixels.atCentre().red)
            }
        }

        assertTrue("never as dim as the bubble again: $lowest", lowest <= 1f - DIM + TOLERANCE)
    }

    @Test
    fun `the page that has taken the still over is dimmed by what the scrim has not yet shed`() {
        pageShown = true
        departDimmed()
        var dimmed = 0

        stepUntil({ !opening() }) { pixels ->
            if (flight.still == null) {
                val now = pixels.atCentre()
                assertColour(PAGE_COLOUR.times(kept()), now)
                if (flight.scrim in PARTIAL) {
                    assertTrue("not dimmed: $now", now.red < PAGE_COLOUR.red)
                    assertTrue("dimmed too far: $now", now.red >= (1f - DIM) * PAGE_COLOUR.red - TOLERANCE)
                    dimmed++
                }
            }
        }
        val open = step()

        assertTrue("the page never drew while the scrim was partial", dimmed > 0)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertNull(flight.still)
        assertColour(PAGE_COLOUR, open.atCentre())
    }

    private fun crossesTopBar(): Boolean {
        val visible = visibleNow()
        return visible.top < BAR_TOP - MARGIN && visible.bottom > BAR_TOP + MARGIN
    }

    /**
     * Steps to a frame in the middle of the scrim's rise that crosses the top bar, and checks both sides of its edge:
     * over the bar [picture] is at the scrim's alpha over the dimmed bar, and the dim is at that alpha too.
     */
    private fun assertDimUnderTopBar(picture: Color) {
        var pixels = step()
        var frames = 0
        while (!(flight.scrim in PARTIAL && crossesTopBar()) && frames < MAX_FRAMES) {
            pixels = step()
            frames++
        }
        assertTrue("no mid-scrim frame crosses the bar", frames < MAX_FRAMES)
        val visible = visibleNow()
        val x = visible.center.x.toInt()
        val alpha = flight.scrim
        val barKept = (1f - alpha) * (1f - alpha)
        val undimmed =
            Color(
                picture.red * alpha + BAR.red * barKept,
                picture.green * alpha + BAR.green * barKept,
                picture.blue * alpha + BAR.blue * barKept,
            )
        val over = pixels[x, ((visible.top + BAR_TOP) / 2).toInt()]
        assertColour(undimmed.times(1f - DIM * (1f - alpha) * alpha), over, BAND_TOLERANCE)
        assertTrue("darker than the bubble's dim: $over of $undimmed", over.red >= (1f - DIM) * undimmed.red)
        assertColour(picture.times(kept()), pixels[x, ((BAR_TOP + visible.bottom) / 2).toInt()], BAND_TOLERANCE)
    }

    @Test
    fun `over a bar the stand-in's dim is as faint as the picture there`() {
        departDimmed(bars = true)

        assertDimUnderTopBar(Color.White)

        assertNotNull(flight.still)
    }

    @Test
    fun `over a bar the page's dim is as faint as the picture there`() {
        pageShown = true
        departDimmed(bars = true)

        assertDimUnderTopBar(PAGE_COLOUR)

        assertNull(flight.still)
    }

    private companion object {
        const val DIM = 0.1f
        const val OUTSIDE_BY = 4
        const val MARGIN = 6f
        const val BAND_TOLERANCE = 3f / 255f
        val PARTIAL = 0.2f..0.8f
    }
}
