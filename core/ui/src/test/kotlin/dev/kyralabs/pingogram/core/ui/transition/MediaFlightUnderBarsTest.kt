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
 * The flight under the conversation's bars (`docs/adr/0053-media-viewer-flight.md`, decision 6), in pixels: inside the
 * message area the media is at full opacity, over the bars it is at the scrim's alpha, so the bars show through as the
 * scrim goes; the scene's bars are grey strips under the host, above and below the message area.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightUnderBarsTest : MediaFlightSceneTest() {
    /** The frame's visible part in the scene's pixels. */
    private fun visibleNow(): Rect {
        val frame = MediaFlightFrame().also { flight.frame(it) }
        return Rect(frame.visible.left, frame.visible.top, frame.visible.right, frame.visible.bottom).translate(-origin)
    }

    private fun crossesTopBar(): Boolean {
        val visible = visibleNow()
        return visible.top < BAR_TOP - MARGIN && visible.bottom > BAR_TOP + MARGIN
    }

    private fun midScrimCrossing(): Boolean = flight.scrim in 0.2f..0.8f && crossesTopBar()

    /** Steps to a frame in the middle of the scrim's rise in which the flight crosses the top bar's edge. */
    private fun stepToCrossing(): PixelMap {
        var pixels = step()
        var frames = 0
        while (!midScrimCrossing() && frames < MAX_FRAMES) {
            pixels = step()
            frames++
        }
        assertTrue("no mid-scrim frame crosses the bar: scrim ${flight.scrim}, ${visibleNow()}", frames < MAX_FRAMES)
        return pixels
    }

    /** What [picture] at the scrim's alpha over a bar dimmed by the scrim looks like. */
    private fun blend(picture: Color): Color {
        val a = flight.scrim
        val keep = (1f - a) * (1f - a)
        return Color(
            picture.red * a + BAR.red * keep,
            picture.green * a + BAR.green * keep,
            picture.blue * a + BAR.blue * keep,
        )
    }

    private fun PixelMap.assertWithin(
        x: Int,
        y: Int,
        expected: Color,
        tolerance: Float,
    ) {
        val actual = this[x, y]
        val off =
            maxOf(
                abs(actual.red - expected.red),
                abs(actual.green - expected.green),
                abs(actual.blue - expected.blue),
            )
        assertTrue("($x, $y) is $actual, expected $expected within $tolerance", off <= tolerance)
    }

    /** The picture's colour exactly in the area, the blend over the top bar, and no seam or gap at the area's edge. */
    private fun PixelMap.assertUnderTopBar(picture: Color) {
        val visible = visibleNow()
        val x = visible.center.x.toInt()
        val barY = ((visible.top + BAR_TOP) / 2).toInt()
        val areaY = ((BAR_TOP + visible.bottom) / 2).toInt()
        assertAt(x, areaY, picture)
        val over = this[x, barY]
        assertNotAt(x, barY, picture)
        assertNotAt(x, barY, dimmedBar())
        assertWithin(x, barY, blend(picture), BLEND_TOLERANCE)
        // The seam: the last row over the bar is the blend, the first row of the area is the picture, nothing between.
        assertWithin(x, BAR_TOP - 1, blend(picture), BLEND_TOLERANCE)
        assertAt(x, BAR_TOP, picture)
        assertAt(x, BAR_TOP + 1, picture)
        assertWithin(x, BAR_TOP - 2, blend(picture), BLEND_TOLERANCE)
        assertTrue("blend is $over", over.alpha == 1f)
    }

    private fun dimmedBar(): Color {
        val keep = 1f - flight.scrim
        return Color(BAR.red * keep, BAR.green * keep, BAR.blue * keep)
    }

    @Test
    fun `mid-opening the stand-in is the picture in the message area and a blend over the bar`() {
        show(bars = true)
        depart()

        val pixels = stepToCrossing()

        assertNotNull(flight.still)
        pixels.assertUnderTopBar(BUBBLE_PICTURE)
    }

    @Test
    fun `mid-opening the page is the page in the message area and a blend over the bar`() {
        pageShown = true
        show(bars = true)
        depart()

        val pixels = stepToCrossing()

        assertNull(flight.still)
        pixels.assertUnderTopBar(PAGE_COLOUR)
    }

    @Test
    fun `at scrim 0 nothing of the picture is over the bottom bar and the part in the area is drawn`() {
        otherBubbleShown = true
        show(bars = true)
        depart(OTHER_MESSAGE)

        val pixels = step()

        assertEquals(0f, flight.scrim, 0f)
        val visible = visibleNow()
        assertTrue(
            "not across the bar: $visible",
            visible.top < SCENE_HEIGHT - BAR_BOTTOM - MARGIN && visible.bottom > SCENE_HEIGHT - BAR_BOTTOM + MARGIN,
        )
        val x = visible.center.x.toInt()
        pixels.assertAt(x, SCENE_HEIGHT - BAR_BOTTOM - MARGIN.toInt(), OTHER_BUBBLE_PICTURE)
        pixels.assertAt(x, SCENE_HEIGHT - BAR_BOTTOM - 1, OTHER_BUBBLE_PICTURE)
        pixels.assertAt(x, SCENE_HEIGHT - BAR_BOTTOM, BAR)
        pixels.assertAt(x, SCENE_HEIGHT - BAR_BOTTOM + MARGIN.toInt(), BAR)
    }

    @Test
    fun `at scrim 0 while closing nothing of the picture is over the bar`() {
        otherBubbleShown = true
        pageId = OTHER_MESSAGE
        pageShown = true
        show(bars = true)
        depart(OTHER_MESSAGE)
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
        composeRule.runOnIdle { flight.land {} }

        var checked = 0
        stepUntil({ flight.phase != MediaFlightPhase.Closing }) { pixels ->
            val visible = visibleNow()
            val edge = SCENE_HEIGHT - BAR_BOTTOM
            if (flight.scrim == 0f && visible.top < edge - MARGIN && visible.bottom > edge + MARGIN) {
                val x = visible.center.x.toInt()
                // The page follows the flight while it closes; from the landing on, the bubble's own picture does.
                val flown = if (flight.landed) OTHER_BUBBLE_PICTURE else PAGE_COLOUR
                pixels.assertAt(x, edge - MARGIN.toInt(), flown)
                pixels.assertAt(x, edge + MARGIN.toInt(), BAR)
                checked++
            }
        }
        assertTrue("no frame at scrim 0 crossed the bar", checked > 0)
    }

    @Test
    fun `without a message area the picture is at full opacity everywhere along the flight`() {
        show()
        depart()
        var over = 0

        stepUntil({ flight.phase != MediaFlightPhase.Opening }) { pixels ->
            val visible = visibleNow()
            if (visible.top < BAR_TOP - MARGIN) {
                val y = ((visible.top + minOf(visible.bottom, BAR_TOP.toFloat())) / 2).toInt()
                pixels.assertAt(visible.center.x.toInt(), y, BUBBLE_PICTURE)
                over++
            }
        }
        assertTrue("never over where a bar would be", over > 0)
    }

    @Test
    fun `a profile picture passes under no message area, though a conversation shows beside its page`() {
        show(bars = true)

        flight.away = KEY
        assertNotNull(flight.viewport)

        flight.away = KEY.copy(place = MediaFlightPlace.ProfileHeader)
        assertNull(flight.viewport)
    }

    @Test
    fun `while the flight rests open the page is drawn whole over the bars`() {
        pageShown = true
        show(bars = true)
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        val pixels = step()

        assertEquals(1f, flight.scrim, 0f)
        val x = PAGE.center.x.toInt()
        pixels.assertAt(x, BAR_TOP - 1, PAGE_COLOUR)
        pixels.assertAt(x, BAR_TOP, PAGE_COLOUR)
        pixels.assertAt(x, PAGE.top.toInt() + MARGIN.toInt(), PAGE_COLOUR)
        pixels.assertAt(PAGE.left.toInt() + MARGIN.toInt(), BAR_TOP - 1, PAGE_COLOUR)
    }

    private companion object {
        const val MARGIN = 6f
        const val BLEND_TOLERANCE = 3f / 255f
    }
}
