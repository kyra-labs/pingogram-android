package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import dev.kyralabs.pingogram.feature.media.ui.preview.PreviewImages
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pulling a user's profile photo in the viewer ([pullsProfilePhoto]), opened from the round picture of a profile's
 * header: the finger moves it in every direction once it started up or down, and a swipe aside still turns the page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class ProfilePhotoPullSceneTest : MediaViewerFlightScene() {
    private var backs = 0
    private val events = mutableListOf<MediaViewerEvent>()

    /** The viewer at rest on the first of two photos, which the header shows. */
    private fun restOpen() {
        showOverlay(MediaFlightPlace.ProfileHeader, CircleShape) {
            MediaViewerScreen(
                photos(),
                onEvent = { events += it },
                onBack = {
                    backs++
                    navController.popBackStack()
                },
            )
        }
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(2) { frame() }
        events.clear()
    }

    private val center get() =
        composeRule
            .onRoot()
            .fetchSemanticsNode()
            .boundsInRoot.center

    /** Where the photo in the finger's hold is, in the row through its middle. */
    private fun PixelMap.photoRow(): List<Int> {
        val (x, y) = center + flight.hold.offset
        return (0 until width).filter { this[it, y.toInt()] == this[x.toInt(), y.toInt()] }
    }

    /** Moves the finger by [way] of the page's height, slowly enough not to be a fling. */
    private fun TouchInjectionScope.pull(way: Offset) {
        down(center)
        repeat(STEPS) { moveBy(way * height.toFloat() / STEPS.toFloat(), delayMillis = STEP_MILLIS) }
    }

    @Test
    fun `a photo pulled down follows the finger aside too, and gets smaller`() {
        restOpen()

        composeRule.onRoot().performTouchInput { pull(Offset(0.02f, 0.2f)) }
        frame()

        val hold = flight.hold
        assertTrue("not aside and down: $hold", hold.offset.x > 0f && hold.offset.y > hold.offset.x)
        assertTrue("as large as before: $hold", hold.scale < 1f)
        assertTrue("the scrim did not fade: $hold", hold.scrim < 1f)
        val held = pixels()
        assertEquals(hold.scale * held.width, held.photoRow().size.toFloat(), 2f)
    }

    @Test
    fun `a swipe aside turns the page and pulls nothing`() {
        restOpen()

        composeRule.onRoot().performTouchInput { swipe(center, center - Offset(width * 0.4f, 0f), SWIPE_MILLIS) }
        framesUntil { events.isNotEmpty() }

        assertEquals(listOf<MediaViewerEvent>(MediaViewerEvent.PageSettled(MESSAGE + 1)), events)
        assertEquals(MediaFlightHold.None, flight.hold)
        assertEquals(0, backs)
    }

    @Test
    fun `a second finger ends the pull and zooms, without a jump, and never closes the viewer`() {
        restOpen()
        composeRule.onRoot().performTouchInput { pull(Offset(0.02f, 0.2f)) }
        frame()
        val held = flight.hold

        composeRule.onRoot().performTouchInput { down(1, center + Offset(width * 0.1f, 0f)) }
        frame()
        val taken = flight.hold
        assertTrue("it jumped: $held, then $taken", (taken.offset - held.offset).getDistance() < A_FRAMES_WAY)
        assertEquals(held.scale, taken.scale, 0.02f)
        repeat(STEPS) {
            composeRule.onRoot().performTouchInput { moveBy(1, Offset(width * 0.03f, 0f), delayMillis = 0) }
            frame()
        }
        framesUntil { flight.hold == MediaFlightHold.None }

        assertZoomedIn()
        assertEquals(0, backs)
    }

    private fun assertZoomedIn() {
        val zoomedIn = composeRule.activity.getString(R.string.media_zoomed_in)
        composeRule.onNode(hasStateDescription(zoomedIn)).assertExists()
    }

    @Test
    fun `a photo thrown aside comes back and the viewer stays open`() {
        restOpen()

        composeRule.onRoot().performTouchInput {
            pull(Offset(0f, 0.05f))
            repeat(THROW_STEPS) { moveBy(Offset(width * 0.1f, 0f), delayMillis = THROW_STEP_MILLIS) }
            up()
        }
        frame()
        assertTrue("never held: ${flight.hold}", flight.hold.offset.x > 0f)
        framesUntil { flight.hold == MediaFlightHold.None }

        assertEquals(0, backs)
        assertEquals(MediaFlightPhase.Open, flight.phase)
    }

    @Test
    fun `a photo pulled up far enough closes the viewer once and flies home from where the finger left it`() {
        restOpen()
        composeRule.onRoot().performTouchInput { pull(Offset(0.02f, -0.2f)) }
        frame()
        val held = pixels().photoRow()

        composeRule.onRoot().performTouchInput { up() }
        frame()

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        val leaving = pixels().photoRow()
        assertTrue("it jumped: $held, then $leaving", leaving.size in held.size * 9 / 10..held.size)
        framesUntil { flight.phase == MediaFlightPhase.Idle }
        assertEquals(1, backs)
    }

    @Test
    fun `a photo that is zoomed in is moved about, not pulled`() {
        restOpen()
        composeRule.onRoot().performTouchInput { doubleClick(center) }
        repeat(ZOOM_FRAMES) { frame() }
        assertZoomedIn()

        composeRule.onRoot().performTouchInput {
            pull(Offset(0f, 0.2f))
            up()
        }
        frame()

        assertEquals(MediaFlightHold.None, flight.hold)
        assertEquals(0, backs)
    }

    private companion object {
        const val STEPS = 10
        const val STEP_MILLIS = 60L
        const val THROW_STEPS = 4
        const val THROW_STEP_MILLIS = 8L
        const val SWIPE_MILLIS = 120L
        const val ZOOM_FRAMES = 60

        /** More than a photo that springs back moves in its first frame, in pixels. */
        const val A_FRAMES_WAY = 40f
    }
}

/** Two profile photos of a user, the viewer on the first. */
private fun photos(): MediaViewerUiState.Content {
    val content = MediaPreviewData.profilePhoto
    return content.copy(
        items = List(2) { content.items.first().copy(messageId = 1L + it) }.toImmutableList(),
        currentIndex = 0,
    )
}
