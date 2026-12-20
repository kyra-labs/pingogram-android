package dev.kyralabs.pingogram.core.ui.transition

import android.os.Looper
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

/** `flight.depart` and `drop` through a [MediaFlightHost]'s driver, with a bubble's origin in the layout. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightDriverTest : MediaFlightSceneTest() {
    @After
    fun animationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `departing returns true and the flight is on its way before any frame`() {
        val picture = checkNotNull(bubblePicture)
        show()

        assertTrue(depart())

        assertEquals(MESSAGE, flight.away)
        assertSame(picture, flight.still)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
    }

    @Test
    fun `departing for a message without a bubble changes nothing`() {
        show()

        assertFalse(depart(OTHER_MESSAGE))

        assertNull(flight.away)
        assertNull(flight.still)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
    }

    @Test
    fun `departing without a host composed changes nothing`() {
        show(host = false)

        assertFalse(depart())

        assertNull(flight.away)
        assertNull(flight.still)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
    }

    @Test
    fun `departing with reduced motion changes nothing`() {
        setAnimatorDurationScale(0f)
        shadowOf(Looper.getMainLooper()).idle()
        show()

        assertFalse(depart())

        assertNull(flight.away)
        assertNull(flight.still)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
    }

    @Test
    fun `the flight reaches open with the scrim at one, and the scrim never goes back`() {
        show()
        depart()
        val scrims = mutableListOf(flight.scrim)

        stepUntil({ flight.phase == MediaFlightPhase.Open }) { scrims += flight.scrim }

        assertEquals(1f, flight.scrim, 0f)
        assertEquals("not monotonic: $scrims", scrims.sorted(), scrims)
    }

    @Test
    fun `the controls fade with the scrim while the media is away, and are whole when it is not`() {
        show()
        assertEquals(1f, flight.fade, 0f)
        depart()

        stepUntil({ flight.phase == MediaFlightPhase.Open }) { assertEquals(flight.scrim, flight.fade, 0f) }

        flight.drop()
        assertEquals(1f, flight.fade, 0f)
    }

    @Test
    fun `dropping clears the media at once and, a frame later, the flight and the scrim`() {
        show()
        depart()
        repeat(HANDFUL) { step() }

        composeRule.runOnIdle { flight.drop() }

        assertNull(flight.away)
        assertNull(flight.still)
        step()
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0f, flight.scrim, 0f)
    }

    @Test
    fun `departing again while a flight runs starts it over cleanly`() {
        show()
        depart()
        repeat(HANDFUL) { step() }
        assertTrue(flight.scrim > 0f)

        assertTrue(depart())

        assertEquals(MESSAGE, flight.away)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        assertEquals(1f, flight.scrim, 0f)
    }

    private companion object {
        const val HANDFUL = 5
    }
}
