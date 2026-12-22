package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What a flown viewer shows during its flight: everything the opened item needs from the frame it is first placed, and
 * the pages beside it only once the media rests open (`docs/adr/0053-media-viewer-flight.md`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerFlightEnterTest : MediaViewerFlightScene() {
    private val preview = MediaPreviewData.photo

    /** The scene's photo between a video and a GIF: 4 of 120, its neighbours 3 and 5. */
    private val photo =
        preview.copy(
            items = persistentListOf(preview.items[1], preview.items[0], preview.items[2]),
            currentIndex = 1,
        )

    private var surfaces = 0

    private fun show(state: MediaViewerUiState) {
        showOverlay(
            viewer = {
                MediaViewerScreen(
                    state = state,
                    onEvent = {},
                    onBack = {},
                    videoSurface = { modifier ->
                        DisposableEffect(Unit) {
                            surfaces++
                            onDispose { surfaces-- }
                        }
                        Box(modifier.testTag(SURFACE))
                    },
                )
            },
        )
    }

    private fun nodes(matcher: SemanticsMatcher) =
        composeRule
            .onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes()

    private fun exists(matcher: SemanticsMatcher) = nodes(matcher).isNotEmpty()

    private fun placed(matcher: SemanticsMatcher) = nodes(matcher).any { it.layoutInfo.isPlaced }

    private fun moreButton() = hasContentDescription(RuntimeEnvironment.getApplication().getString(R.string.media_more))

    private fun positionText() = hasText("4 of 120")

    private fun page(text: String) = hasContentDescription(text, substring = true)

    /** Opens the viewer and steps to the frame it is first placed in, the flight still on its way. */
    private fun openToPlacedFrame() {
        openViewer()
        repeat(PLACED_FRAME - 1) {
            frame()
            assertFalse("placed before frame $PLACED_FRAME", placed(page("Photo, ")))
        }
        frame()
        assertEquals(MediaFlightPhase.Opening, flight.phase)
    }

    @Test
    fun `a flown viewer has its bottom bar and its position in the frame it is first placed`() {
        show(photo)

        openToPlacedFrame()

        assertTrue("no bottom bar", placed(moreButton()))
        assertTrue("no position", placed(positionText()))
    }

    @Test
    fun `a flown viewer's pager holds the whole list from the start`() {
        show(photo)

        openToPlacedFrame()

        assertTrue("the page does not say its place", placed(page("Photo, 4 of 120")))
    }

    @Test
    fun `a flown viewer's player surface is composed with the screen, not after the flight`() {
        val video = MediaPreviewData.video
        show(
            video.copy(
                items =
                    persistentListOf(
                        video.items[0].copy(messageId = BEFORE),
                        video.items[1].copy(messageId = MESSAGE),
                        video.items[2],
                    ),
                playback = VideoPlayback(MESSAGE, isPlaying = true, showsFrame = false, progress = { 0f }),
            ),
        )

        openViewer()
        repeat(PLACED_FRAME) { frame() }

        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertEquals(1, surfaces)
        assertTrue("no surface", exists(hasTestTag(SURFACE)))
    }

    @Test
    fun `the pages beside the shown one are composed once the media rests open, not in the flight's frames`() {
        show(photo)

        openViewer()
        var flying = 0
        do {
            frame()
            if (flight.phase != MediaFlightPhase.Open) {
                flying++
                assertFalse("the page before, in frame $flying", exists(page("Video, ")))
                assertFalse("the page after, in frame $flying", exists(page("5 of 120")))
            }
        } while (flight.phase != MediaFlightPhase.Open && flying < MAX_FRAMES)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertTrue("the flight was over before the viewer was placed", flying > PLACED_FRAME)
        repeat(FRAMES_AFTER_OPEN) { frame() }

        assertTrue("no page before", exists(page("Video, 3 of 120")))
        assertTrue("no page after", exists(page("5 of 120")))
    }

    @Test
    fun `the pages beside the shown one stay composed while the media flies back`() {
        // The video beside the photo is in the player: its surface tells whether its page is composed, which the
        // semantics cannot once the viewer is on its way out.
        show(
            photo.copy(
                files = persistentMapOf(),
                playback =
                    VideoPlayback(
                        photo.items[0].messageId,
                        isPlaying = false,
                        showsFrame = false,
                        progress = { 0f },
                    ),
            ),
        )
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(FRAMES_AFTER_OPEN) { frame() }
        assertEquals("the page beside is not composed", 1, surfaces)

        composeRule.runOnUiThread { navController.popBackStack() }
        framesUntil { flight.phase == MediaFlightPhase.Closing }
        var closing = 0
        while (flight.phase == MediaFlightPhase.Closing && closing < CLOSING_FRAMES) {
            assertEquals("the page beside left, $closing frames into the way back", 1, surfaces)
            frame()
            closing++
        }

        assertEquals("the flight back was too short to tell", CLOSING_FRAMES, closing)
    }

    private companion object {
        const val SURFACE = "video_surface"

        /** A message other than the scene's, for the page before the video. */
        const val BEFORE = 900L

        /** Composed in the first frame, measured ahead in the second, placed in the third. */
        const val PLACED_FRAME = 3
        const val FRAMES_AFTER_OPEN = 2
        const val CLOSING_FRAMES = 5
    }
}
