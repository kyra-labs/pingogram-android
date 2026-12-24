package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableMap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a change of the player's state composes again (`docs/PERFORMANCE.md` §4): only the pages whose own playback
 * changed, not the pager and not the other composed pages. The pages are two videos and a photo, the second video
 * shown, so all three are composed. Bodies that run are counted through the composition tracer: the runtime's
 * composition observer also reports a call that then skips, which the pager's is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@OptIn(ExperimentalTestApi::class, InternalComposeTracingApi::class)
class MediaViewerPlaybackRecompositionTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val preview = MediaPreviewData.video
    private val photo = preview.items[0]
    private val videoB = preview.items[1]
    private val videoA = videoB.copy(messageId = VIDEO_A)
    private val content =
        preview.copy(items = persistentListOf(videoA, videoB, photo), currentIndex = 1, playback = null)

    // One instance, so two equal playbacks are equal.
    private val progress = { 0f }

    /** The composables whose bodies ran since it was last cleared, as the compiler names them in trace markers. */
    private val composed = mutableListOf<String>()
    private val events = mutableListOf<MediaViewerEvent>()
    private var state by mutableStateOf(content)

    // One instance each, as the route's are: a new lambda would compose the pager again by itself.
    private val onEvent: (MediaViewerEvent) -> Unit = { events += it }
    private val onBack: () -> Unit = {}

    // The tracer is global to the runtime: left off for the tests after this one.
    @After
    fun stopTracing() = Composer.setTracer(tracer(on = false))

    @Test
    fun `a playback that moves to the next video composes those two pages again, not the third nor the pager`() {
        showSettled(playbackOf(videoA, isPlaying = true, showsFrame = true))

        play(playbackOf(videoB, isPlaying = true, showsFrame = false))

        // The page of the video that left composes twice: as it leaves the player, keeping its surface, and as the
        // surface goes once its hold ends.
        assertComposedAgain(pages = 3)
    }

    @Test
    fun `a playback change of the shown video composes only its page again`() {
        showSettled(playbackOf(videoB, isPlaying = true, showsFrame = true))

        play(playbackOf(videoB, isPlaying = false, showsFrame = true))

        assertComposedAgain(pages = 1)
    }

    @Test
    fun `the Space key still plays or pauses the video shown after the playback changed`() {
        showSettled(playbackOf(videoA, isPlaying = true, showsFrame = true))
        play(playbackOf(videoB, isPlaying = true, showsFrame = false))

        pressSpace()
        assertEquals(1, events.count { it == MediaViewerEvent.PlayPause })

        play(null)
        pressSpace()
        assertEquals("Space with nothing in the player", 1, events.count { it == MediaViewerEvent.PlayPause })
    }

    private fun playbackOf(
        item: MediaItem,
        isPlaying: Boolean,
        showsFrame: Boolean,
    ) = VideoPlayback(item.messageId, isPlaying = isPlaying, showsFrame = showsFrame, progress = progress)

    private fun frames() = repeat(SETTLE_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }

    private fun play(playback: VideoPlayback?) {
        Snapshot.withMutableSnapshot { state = state.copy(playback = playback) }
        frames()
    }

    private fun pressSpace() {
        composeRule.onRoot().performKeyInput { pressKey(Key.Spacebar) }
        frames()
    }

    /** The kinds of the pages that hold their content: only such a page describes itself. */
    private fun composedPages(): List<String> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }
            .mapNotNull { PAGE_KIND.find(it)?.groupValues?.get(1) }
            .sorted()

    private fun tracer(on: Boolean) =
        object : CompositionTracer {
            override fun isTraceInProgress() = on

            override fun traceEventStart(
                key: Int,
                dirty1: Int,
                dirty2: Int,
                info: String,
            ) {
                composed += info
            }

            override fun traceEventEnd() = Unit
        }

    /** Shows the viewer with [playback] in the player, its pages composed and at rest, and starts counting. */
    private fun showSettled(playback: VideoPlayback) {
        composeRule.mainClock.autoAdvance = false
        state = content.copy(playback = playback)
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                MediaViewerScreen(state = state, onEvent = onEvent, onBack = onBack)
            }
        }
        frames()
        assertEquals("not all three pages composed", listOf("Photo", "Video", "Video"), composedPages())
        Composer.setTracer(tracer(on = true))
        // A change of the files must compose the pager and every page again: proof that the count would see them.
        val file = FileState.Downloaded("/files/$EXTRA_FILE.jpg", 1)
        Snapshot.withMutableSnapshot {
            state = state.copy(files = (state.files + (EXTRA_FILE to file)).toImmutableMap())
        }
        frames()
        assertComposedAgain(pages = 3, pager = 1)
        composed.clear()
    }

    private fun assertComposedAgain(
        pages: Int,
        pager: Int = 0,
    ) {
        val own = composed.filter { it.startsWith(OWN_PACKAGE) }
        val message = "composed again:\n" + own.joinToString("\n")
        assertEquals(message, pages, own.count { it.startsWith(PAGE) })
        assertEquals(message, pager, own.count { it.startsWith(PAGER) })
    }

    private companion object {
        const val VIDEO_A = 5L
        const val EXTRA_FILE = 901

        /** Enough for the neighbouring pages to come, one a frame, and for what a change starts to have composed. */
        const val SETTLE_FRAMES = 30

        const val OWN_PACKAGE = "dev.kyralabs.pingogram."
        const val PAGE = "dev.kyralabs.pingogram.feature.media.ui.MediaPage ("
        const val PAGER = "dev.kyralabs.pingogram.feature.media.ui.MediaPager ("
        val PAGE_KIND = Regex("""^(Video|Photo), """)
    }
}
