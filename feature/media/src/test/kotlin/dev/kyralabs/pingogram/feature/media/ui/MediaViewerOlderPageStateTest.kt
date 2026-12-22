package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What the shown page keeps when the viewer's list grows around it: its message, place, zoom and player surface.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerOlderPageStateTest : MediaViewerFlightScene() {
    private val photo = MediaPreviewData.photo.items[0].copy(messageId = MESSAGE)
    private val video = MediaPreviewData.video.items[1].copy(messageId = MESSAGE)

    private var state by mutableStateOf<MediaViewerUiState>(content(older = 0))
    private val events = mutableListOf<MediaViewerEvent>()
    private var surfaces = 0
    private var surfacesMade = 0

    /** The [shown] item with [older] photos in front of it, the oldest first, and [newer] ones behind it. */
    private fun content(
        older: Int,
        newer: Int = 0,
        shown: MediaItem = photo,
        playback: VideoPlayback? = null,
    ): MediaViewerUiState.Content {
        val front = List(older) { photo.copy(messageId = OLDEST - older + it + 1) }
        val behind = List(newer) { photo.copy(messageId = MESSAGE + it + 1) }
        return MediaPreviewData.photo.copy(
            items = (front + shown + behind).toImmutableList(),
            currentIndex = older,
            count = MediaCount(firstNumber = 1, total = TOTAL),
            playback = playback,
        )
    }

    private fun openToRest() {
        showOverlay(
            viewer = {
                MediaViewerScreen(
                    state = state,
                    onEvent = { events += it },
                    onBack = {},
                    videoSurface = { modifier ->
                        DisposableEffect(Unit) {
                            surfaces++
                            surfacesMade++
                            onDispose { surfaces-- }
                        }
                        Box(modifier.testTag(SURFACE))
                    },
                )
            },
        )
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(FRAMES_AFTER) { frame() }
    }

    /** Loads [next] and records [observe] in each of the frames that follow. */
    private fun <T> load(
        next: MediaViewerUiState.Content,
        observe: () -> T,
    ): List<T> {
        composeRule.runOnUiThread {
            state = next
            // Told now, as a state written by a coroutine is, so that the next frame is the one that composes it.
            Snapshot.sendApplyNotifications()
        }
        return List(FRAMES_AFTER) {
            frame()
            observe()
        }
    }

    /** Every composed page: its description, where it is and what it says of its state. */
    private fun pages(): List<Page> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                node.config[SemanticsProperties.ContentDescription]
                    .firstNotNullOfOrNull { PAGE.find(it) }
                    ?.let {
                        Page(
                            position = it.groupValues[1].toInt(),
                            // Unclipped, so that a page moved partly off the window shows as moved.
                            bounds = Rect(node.positionInRoot, node.size.toSize()),
                            state = node.config.getOrNull(SemanticsProperties.StateDescription),
                        )
                    }
            }.sortedBy { it.position }

    private fun page(position: Int): Page {
        val pages = pages()
        return requireNotNull(pages.singleOrNull { it.position == position }) { "no page $position: $pages" }
    }

    private fun settled() = events.filterIsInstance<MediaViewerEvent.PageSettled>().map { it.messageId }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun zoomIn() {
        val label = string(R.string.media_zoom_in)
        val action =
            composeRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .flatMap { it.config[SemanticsActions.CustomActions] }
                .single { it.label == label }
        composeRule.runOnUiThread { action.action() }
    }

    @Test
    fun `an older page leaves the shown page where it was, at its new position, and settles nothing`() {
        openToRest()
        val before = page(1)
        assertEquals(listOf(MESSAGE), settled())

        val record = load(content(older = PAGE_SIZE)) { pages() }

        val expected = before.copy(position = PAGE_SIZE + 1)
        assertTrue(
            "the shown page moved or changed from $expected: $record",
            record.all { pages -> expected in pages },
        )
        assertEquals("settled pages, with $record", listOf(MESSAGE), settled())
    }

    @Test
    fun `an older page leaves a zoomed photo zoomed`() {
        openToRest()
        zoomIn()
        val zoomedIn = string(R.string.media_zoomed_in)
        framesUntil { page(1).state == zoomedIn }
        repeat(FRAMES_AFTER) { frame() }

        val record = load(content(older = PAGE_SIZE)) { pages() }

        assertTrue(
            "the photo did not stay zoomed: $record",
            record.all { pages -> pages.singleOrNull { it.position == PAGE_SIZE + 1 }?.state == zoomedIn },
        )
        assertEquals("settled pages, with $record", listOf(MESSAGE), settled())
    }

    @Test
    fun `an older page keeps the playing video's surface`() {
        val playback = VideoPlayback(MESSAGE, isPlaying = true, showsFrame = true, progress = { 0f })
        state = content(older = 0, shown = video, playback = playback)
        openToRest()
        assertEquals("surfaces and surfaces ever made", 1 to 1, surfaces to surfacesMade)

        val record =
            load(content(older = PAGE_SIZE, shown = video, playback = playback)) {
                val placed =
                    composeRule
                        .onAllNodes(hasTestTag(SURFACE), useUnmergedTree = true)
                        .fetchSemanticsNodes()
                        .size
                Triple(surfaces, surfacesMade, placed)
            }

        assertTrue(
            "the surface was disposed or made again (live, ever made, in the tree): $record",
            record.all { it == Triple(1, 1, 1) },
        )
        val description = "Video, ${PAGE_SIZE + 1} of $TOTAL"
        assertTrue(
            "no page says $description",
            composeRule
                .onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
                .any { node ->
                    node.config[SemanticsProperties.ContentDescription].any { it.startsWith(description) }
                },
        )
    }

    @Test
    fun `newer items behind the shown page compose no more pages and settle nothing`() {
        state = content(older = 0, newer = 1)
        openToRest()
        val before = pages()
        assertEquals(listOf(1, 2), before.map { it.position })

        val record = load(content(older = 0, newer = 1 + PAGE_SIZE)) { pages() }

        assertTrue("the pages changed from $before: $record", record.all { it == before })
        assertEquals("settled pages, with $record", listOf(MESSAGE), settled())
    }

    private data class Page(
        val position: Int,
        val bounds: Rect,
        val state: String?,
    )

    private companion object {
        /** As many as the repository loads at once. */
        const val PAGE_SIZE = 40
        const val OLDEST = -1L
        const val TOTAL = 500
        const val FRAMES_AFTER = 6
        const val SURFACE = "video_surface"
        val PAGE = Regex("""^(?:Photo|Video), (\d+) of \d+""")
    }
}
