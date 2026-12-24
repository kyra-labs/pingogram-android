package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a page composes as its video leaves the player, frame by frame (`docs/PERFORMANCE.md` §4): the surface stays
 * while the page moves out of view. The surface is a fake in one colour, which counts how often it was composed anew
 * and disposed. What covers a surface (the minithumbnail's placeholder, without a minithumbnail, and the thumbnail
 * over it) is told by the pixel beside the page's centre: the surface's colour, or the placeholder's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MediaViewerLeavingSurfaceTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val preview = MediaPreviewData.video
    private val video = preview.items[1]

    private var playback by mutableStateOf<VideoPlayback?>(null)
    private val leaving = mutableStateOf(true)
    private var created = 0
    private var disposed = 0
    private var placeholder = Color.Unspecified

    private val videoSurface: @Composable (Modifier) -> Unit = { modifier ->
        DisposableEffect(Unit) {
            created++
            onDispose { disposed++ }
        }
        Box(modifier.background(SURFACE_COLOUR).testTag(SURFACE))
    }

    @Test
    fun `a video that leaves the player while its page moves out keeps its surface and shows no thumbnail`() {
        showPage(playing(showsFrame = true))

        play(null)

        repeat(HELD_FRAMES) {
            frame()
            assertSurface(created = 1, disposed = 0, covered = false)
        }
    }

    @Test
    fun `the surface goes and the thumbnail shows once the page is out of view`() {
        showPage(playing(showsFrame = true))
        play(null)
        frames(HELD_FRAMES)

        Snapshot.withMutableSnapshot { leaving.value = false }
        frames(2)

        assertSurface(created = 1, disposed = 1, covered = true)
    }

    @Test
    fun `a page already out of view still keeps the surface for two frames`() {
        leaving.value = false
        showPage(playing(showsFrame = true))

        play(null)

        // The frame that composes the page without the playback, then the one the hold waits for.
        repeat(2) {
            frame()
            assertSurface(created = 1, disposed = 0, covered = false)
        }
        frame()
        assertSurface(created = 1, disposed = 1, covered = true)
    }

    @Test
    fun `a playback that returns to the page while its surface is held gets a new surface under the thumbnail`() {
        showPage(playing(showsFrame = true))
        play(null)
        frames(HELD_FRAMES)

        play(playing(showsFrame = false))
        frame()

        assertSurface(created = 2, disposed = 1, covered = true)
        play(playing(showsFrame = true))
        frame()
        assertSurface(created = 2, disposed = 1, covered = false)
    }

    @Test
    fun `a video that showed no frame yet leaves with its surface at once`() {
        showPage(playing(showsFrame = false))
        assertSurface(created = 1, disposed = 0, covered = true)

        play(null)
        frame()

        assertSurface(created = 1, disposed = 1, covered = true)
    }

    @Test
    fun `without leaving the surface leaves at once, as in the old viewer`() {
        showPage(playing(showsFrame = true), leaving = null)

        play(null)
        frame()

        assertSurface(created = 1, disposed = 1, covered = true)
    }

    @Test
    fun `in the pager a page partly in view keeps its surface until the pager rests`() {
        val before = video.copy(messageId = BEFORE)
        val content =
            preview.copy(items = persistentListOf(before, video), currentIndex = 1, files = persistentMapOf())
        composeRule.mainClock.autoAdvance = false
        playback = playing(showsFrame = true, messageId = BEFORE)
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                MediaViewerScreen(
                    state = content.copy(playback = playback),
                    onEvent = {},
                    onBack = {},
                    videoSurface = videoSurface,
                )
            }
        }
        frames(SETTLE_FRAMES)
        assertEquals("the page before is not composed ahead", 1, created)

        // The finger stays down, the page before partly in view.
        composeRule.onRoot().performTouchInput {
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(width / 3f / DRAG_STEPS, 0f)) }
        }
        frames(SETTLE_FRAMES)
        play(null)
        frames(SETTLE_FRAMES)

        assertEquals("disposed while its page was in view", 0, disposed)
        assertEquals(1, created)

        // Back where the drag began, so the pager rests on the page it showed.
        composeRule.onRoot().performTouchInput {
            repeat(DRAG_STEPS) { moveBy(Offset(-width / 3f / DRAG_STEPS, 0f)) }
            advanceEventTime(REST_BEFORE_UP_MILLIS)
            up()
        }
        frames(SETTLE_FRAMES)

        assertEquals("kept after its page left the view", 1, disposed)
        assertEquals(1, created)
    }

    private fun showPage(
        first: VideoPlayback,
        leaving: State<Boolean>? = this.leaving,
    ) {
        composeRule.mainClock.autoAdvance = false
        playback = first
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                placeholder = MaterialTheme.colorScheme.surfaceContainerHigh
                MediaPage(
                    item = video,
                    files = persistentMapOf(),
                    playback = playback,
                    onTap = {},
                    onPlay = {},
                    videoSurface = videoSurface,
                    leaving = leaving,
                )
            }
        }
        frames(2)
    }

    private fun playing(
        showsFrame: Boolean,
        messageId: Long = video.messageId,
    ) = VideoPlayback(messageId, isPlaying = true, showsFrame = showsFrame, progress = NoProgress)

    /** Changes what is in the player; the next [frame] composes it. */
    private fun play(next: VideoPlayback?) = Snapshot.withMutableSnapshot { playback = next }

    private fun frame() = composeRule.mainClock.advanceTimeByFrame()

    private fun frames(count: Int) = repeat(count) { frame() }

    /** The fake surface's count, whether it is in the tree, and whether something is drawn over it. */
    private fun assertSurface(
        created: Int,
        disposed: Int,
        covered: Boolean,
    ) {
        assertEquals("surfaces composed", created, this.created)
        assertEquals("surfaces disposed", disposed, this.disposed)
        val nodes = composeRule.onAllNodes(hasTestTag(SURFACE), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("surfaces in the tree", created - disposed, nodes.size)
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        // Beside the centre, where the streaming indicator is.
        val drawn = pixels[pixels.width / 8, pixels.height / 2]
        assertEquals("drawn in the media's box", if (covered) placeholder else SURFACE_COLOUR, drawn)
    }

    private companion object {
        const val SURFACE = "surface"
        const val BEFORE = 5L

        /** Far more than a hold takes to end once its page is out of view. */
        const val HELD_FRAMES = 10

        /** Enough for the neighbouring page to be composed, and for the pager to rest. */
        const val SETTLE_FRAMES = 60

        const val DRAG_STEPS = 10

        /** The finger rests before it lifts, so no fling turns the page. */
        const val REST_BEFORE_UP_MILLIS = 500L

        val SURFACE_COLOUR = Color.Magenta

        // One instance, so two equal playbacks are equal.
        val NoProgress: () -> Float = { 0f }
    }
}
