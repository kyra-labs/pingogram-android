package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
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
 * A video in the viewer's flight (`docs/adr/0053-media-viewer-flight.md`, decision 3): its surface, drawn here in a
 * colour of its own, lies under the cover until the first frame and flies with the picture both ways.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerVideoFlightTest : MediaViewerFlightScene() {
    private var content by mutableStateOf(MediaPreviewData.video)
    private var surfaces = 0

    private fun show(showsFrame: Boolean) {
        val video = MediaPreviewData.video
        content =
            video.copy(
                items =
                    persistentListOf(
                        video.items[0].copy(messageId = BEFORE),
                        video.items[1].copy(messageId = MESSAGE),
                        video.items[2],
                    ),
                playback = VideoPlayback(MESSAGE, isPlaying = true, showsFrame = showsFrame, progress = { 0f }),
            )
        showOverlay(
            viewer = {
                MediaViewerScreen(
                    state = content,
                    onEvent = {},
                    onBack = {},
                    videoSurface = { modifier ->
                        DisposableEffect(Unit) {
                            surfaces++
                            onDispose { surfaces-- }
                        }
                        Box(modifier.drawBehind { drawRect(SURFACE_COLOUR) }.testTag(SURFACE))
                    },
                )
            },
        )
    }

    private fun showFirstFrame() {
        composeRule.runOnUiThread {
            content = content.copy(playback = content.playback?.copy(showsFrame = true))
        }
    }

    private fun surfaceExists() =
        composeRule
            .onAllNodes(hasTestTag(SURFACE), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    /** Where the surface is laid out: the viewer's rest rectangle, whatever the flight draws it at. */
    private fun restRect(): Rect =
        composeRule
            .onNode(hasTestTag(SURFACE), useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    private fun bubbleRect(): Rect =
        with(composeRule.density) {
            val start = BUBBLE_OFFSET * density
            val side = BUBBLE_SIZE * density
            Rect(start, start, start + side, start + side)
        }

    private fun PixelMap.isAt(
        point: Offset,
        colour: Color,
    ): Boolean {
        val actual = this[point.x.toInt(), point.y.toInt()]
        return maxOf(
            abs(actual.red - colour.red),
            abs(actual.green - colour.green),
            abs(actual.blue - colour.blue),
        ) < TOLERANCE
    }

    /** The bounds of every pixel drawn in the surface's colour; null without one. */
    private fun PixelMap.surfaceRect(): Rect? {
        var left = width
        var top = height
        var right = 0
        var bottom = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (this[x, y] == SURFACE_COLOUR) {
                    left = minOf(left, x)
                    top = minOf(top, y)
                    right = maxOf(right, x + 1)
                    bottom = maxOf(bottom, y + 1)
                }
            }
        }
        if (right == 0) return null
        return Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
    }

    /**
     * Whether the picture in [rect] is the surface, asked near its two top corners: a cover would hide the whole
     * picture, and the viewer's controls lie across its middle and lower part.
     */
    private fun PixelMap.isSurfaceAcross(rect: Rect): Boolean =
        listOf(INSET, 1f - INSET).all { x ->
            isAt(Offset(rect.left + rect.width * x, rect.top + rect.height * INSET), SURFACE_COLOUR)
        }

    /** Opens the viewer and steps until its page has taken the still over, the flight still on its way. */
    private fun openUntilTakenOver() {
        openViewer()
        framesUntil { flight.still == null }
        assertEquals("open before the page took over", MediaFlightPhase.Opening, flight.phase)
    }

    private fun openToRest() {
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(FRAMES_AFTER_OPEN) { frame() }
    }

    /** Pops the viewer and calls [check] with the capture of every frame of the way back until it has landed. */
    private fun closeUntilLanded(check: (Int, PixelMap) -> Unit) {
        composeRule.runOnUiThread { navController.popBackStack() }
        var frames = 0
        var closing = 0
        while (!flight.landed && frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            val pixels = pixels()
            frames++
            if (flight.phase == MediaFlightPhase.Closing && !flight.landed) check(++closing, pixels)
        }
        assertTrue("never landed", flight.landed)
        assertTrue("only $closing frames on the way back", closing >= CLOSING_FRAMES)
    }

    @Test
    fun `a video's surface is under its cover until the first frame`() {
        show(showsFrame = false)

        openViewer()
        var covered = 0
        var frames = 0
        while (flight.phase != MediaFlightPhase.Open && frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            val pixels = pixels()
            frames++
            assertNull("the surface shows in frame $frames", pixels.surfaceRect())
            if (flight.phase == MediaFlightPhase.Opening && flight.still == null) {
                covered++
                assertEquals("frame $frames", 1, surfaces)
                assertTrue("no surface in frame $frames", surfaceExists())
            }
        }

        assertTrue("the page never flew with its cover", covered > 0)
    }

    @Test
    fun `the cover goes in the frame the first frame shows, while the video is still flying in`() {
        show(showsFrame = false)
        openUntilTakenOver()
        assertNull(pixels().surfaceRect())

        showFirstFrame()
        composeRule.mainClock.advanceTimeByFrame()
        val pixels = pixels()

        assertEquals(MediaFlightPhase.Opening, flight.phase)
        val drawn = pixels.surfaceRect()
        assertNotNull("still covered a frame after the first frame", drawn)
        assertTrue("not all uncovered at $drawn", pixels.isSurfaceAcross(requireNotNull(drawn)))
        assertTrue("not in flight: $drawn in ${restRect()}", drawn.width < restRect().width)
    }

    @Test
    fun `a video that already shows its frame flies in as the surface, with no cover`() {
        show(showsFrame = true)

        openUntilTakenOver()

        var flying = 0
        while (flight.phase == MediaFlightPhase.Opening && flying < MAX_FRAMES) {
            val pixels = pixels()
            val drawn = requireNotNull(pixels.surfaceRect()) { "no surface, $flying frames after the take-over" }
            assertTrue("covered at $drawn", pixels.isSurfaceAcross(drawn))
            if (flying == 0) assertTrue("not in flight: $drawn", drawn.width < restRect().width)
            frame()
            flying++
        }
        assertTrue("the flight was over at the take-over", flying > 0)
    }

    @Test
    fun `on the way back the surface flies with the photo`() {
        show(showsFrame = true)
        openToRest()
        val rest = restRect()
        val bubble = bubbleRect()
        // Inside the rest rectangle and far from the bubble: a surface left behind would still be drawn here.
        val behind = Offset(rest.right - rest.width / EDGE, rest.bottom - rest.height / EDGE)
        assertTrue("the surface is not at rest", pixels().isAt(behind, SURFACE_COLOUR))
        var last = rest
        var left = false

        closeUntilLanded { frame, pixels ->
            assertEquals("frame $frame", 1, surfaces)
            val drawn = requireNotNull(pixels.surfaceRect()) { "no surface in frame $frame" }
            assertTrue("frame $frame grew: $drawn after $last", drawn.width <= last.width + SLACK)
            assertTrue("frame $frame grew: $drawn after $last", drawn.height <= last.height + SLACK)
            // The bubble is above and toward the start of the rest rectangle's end corner: the picture only goes up.
            assertTrue("frame $frame turned back: $drawn after $last", drawn.top <= last.top + SLACK)
            if (!drawn.contains(behind)) {
                left = true
                assertTrue("left behind in frame $frame", !pixels.isAt(behind, SURFACE_COLOUR))
            }
            last = drawn
        }

        assertTrue("the surface never left the far corner", left)
        assertTrue("$last did not come near $bubble", last.width < (rest.width + bubble.width) / 2)
    }

    @Test
    fun `on the way back the cover does not come back`() {
        show(showsFrame = true)
        openToRest()
        var checked = 0

        closeUntilLanded { frame, pixels ->
            val drawn = requireNotNull(pixels.surfaceRect()) { "no surface in frame $frame" }
            assertTrue("covered in frame $frame at $drawn", pixels.isSurfaceAcross(drawn))
            if (frame == 1) checked++
        }

        assertEquals("the first frame of the way back was not seen", 1, checked)
    }

    @Test
    fun `once landed the bubble's picture shows and the surface is gone with the viewer`() {
        show(showsFrame = true)
        openToRest()
        closeUntilLanded { _, _ -> }
        // The scene's bubble hands its picture over but draws none itself: what shows there is the flight's.
        val landing = pixels()
        assertTrue("the bubble's picture does not show as it lands", landing.isAt(bubbleRect().center, Color.Red))
        assertNull("the surface is drawn once landed", landing.surfaceRect())

        framesUntil { flight.phase == MediaFlightPhase.Idle }
        repeat(FRAMES_AFTER_OPEN) { frame() }

        assertEquals(0, surfaces)
        assertTrue("the surface is still there", !surfaceExists())
        assertNull("the surface is still drawn", pixels().surfaceRect())
    }

    private companion object {
        const val SURFACE = "video_surface"

        /** A message other than the scene's, for the page before the video. */
        const val BEFORE = 900L

        /** Nothing else in the scene draws it. */
        val SURFACE_COLOUR = Color.Green
        const val TOLERANCE = 0.02f
        const val INSET = 0.1f

        /** A point this fraction of the rectangle in from its bottom end corner. */
        const val EDGE = 10
        const val SLACK = 2f
        const val FRAMES_AFTER_OPEN = 2
        const val CLOSING_FRAMES = 3
    }
}
