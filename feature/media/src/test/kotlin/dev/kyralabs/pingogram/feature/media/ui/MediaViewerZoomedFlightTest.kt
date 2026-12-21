package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.feature.media.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.max

/**
 * A zoomed photo on a flown viewer looks the same whichever draws it: the zoom's own layer while the flight rests open,
 * or the flight holding it at the zoom's scale and pan once a back gesture has begun (`docs/adr/0053-media-viewer-
 * flight.md`). A gesture that has hardly begun moves the photo by less than a pixel, so the frame it starts in differs
 * from the one before only along the photo's edges, and the frame a cancelled gesture's return ends in is the same
 * as the one before it began.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerZoomedFlightTest : MediaViewerFlightScene() {
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun photoPage() = composeRule.onNode(hasContentDescription("Photo, 3 of 120", substring = true))

    private fun SemanticsNodeInteraction.performCustomAction(label: String) {
        val action = fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        composeRule.runOnUiThread { action.action() }
    }

    private fun SemanticsNodeInteraction.assertStateDescription(expected: String?) {
        assertEquals(expected, fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    private fun snap(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return pixels()
    }

    /** The viewer resting open on its flight, its photo zoomed in and its zoom settled: two frames alike. */
    private fun restZoomedIn(): PixelMap {
        showOverlay()
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        frame()
        photoPage().performCustomAction(string(R.string.media_zoom_in))
        repeat(ZOOM_FRAMES) { frame() }
        photoPage().assertStateDescription(string(R.string.media_zoomed_in))
        val rest = snap()
        assertEquals("the zoom had not settled", 0, rest.differences(snap()))
        assertFalse("the flight holds a photo at rest: ${flight.hold}", flight.hold.moves)
        return rest
    }

    private fun startBack(progress: Float) {
        composeRule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT))
        }
    }

    @Test
    fun `a back gesture that has hardly begun draws a zoomed photo from the flight where its zoom layer drew it`() {
        val rest = restZoomedIn()
        assertTrue("not a gesture that hardly moves", 1f - predictiveBackScale(HARDLY) < 1e-3f)

        startBack(HARDLY)
        val held = snap()

        assertTrue("the flight does not hold the photo: ${flight.hold}", flight.hold.moves)
        assertTrue("the hold has no zoom: ${flight.hold}", flight.hold.scale > ZOOMED_AT_LEAST)
        // Under a pixel's move only the antialiased pixels of the photo's edges change, along the page's edges at most.
        val budget = 2 * (held.width + held.height)
        val differing = rest.differences(held)
        assertTrue("$differing pixels differ, over a budget of $budget: the photo jumped", differing <= budget)
    }

    @Test
    fun `the frame a cancelled back gesture's return ends in is the frame before the gesture, pixel for pixel`() {
        val rest = restZoomedIn()
        startBack(HARDLY)
        snap()
        assertTrue(flight.hold.moves)

        composeRule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        framesUntil { flight.hold == MediaFlightHold.None }
        frame()
        val returned = snap()

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(0, rest.differences(returned, tolerance = 0f))
    }

    /** How many pixels of this frame differ from [other] by more than [tolerance] in any channel. */
    private fun PixelMap.differences(
        other: PixelMap,
        tolerance: Float = TOLERANCE,
    ): Int {
        var count = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val a = this[x, y]
                val b = other[x, y]
                val diff = max(abs(a.red - b.red), max(abs(a.green - b.green), abs(a.blue - b.blue)))
                if (diff > tolerance) count++
            }
        }
        return count
    }

    private companion object {
        const val ZOOM_FRAMES = 90

        /** A gesture's progress at which the photo has scaled by less than a thousandth. */
        const val HARDLY = 0.002f
        const val ZOOMED_AT_LEAST = 1.5f

        /** A channel's change a sub-pixel move and a scrim a thousandth thinner make at an edge's pixel: 2/255. */
        const val TOLERANCE = 0.008f
    }
}
