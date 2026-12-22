package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * In which frames the pages beside the shown one get their content: none while the media flies, then one frame each
 * beside a flown media, and both in one frame where nothing flew.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerNeighbourFramesTest : MediaViewerFlightScene() {
    private val preview = MediaPreviewData.photo
    private val photoItem = preview.items[0]
    private val videoItem = preview.items[1]
    private val gifItem = preview.items[2]

    /** The scene's photo between a video and a GIF, so each page tells by its kind which it is. */
    private val middle = preview.copy(items = persistentListOf(videoItem, photoItem, gifItem), currentIndex = 1)

    private fun show(state: MediaViewerUiState) {
        showOverlay(viewer = { MediaViewerScreen(state = state, onEvent = {}, onBack = {}) })
    }

    /**
     * The kinds of the pages that hold their content: only such a page describes itself, a page held back composes
     * nothing. By kind, because without a flight the shown page has no position until the enter has settled.
     */
    private fun held(): List<String> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }
            .mapNotNull { PAGE_KIND.find(it)?.groupValues?.get(1) }
            .sortedBy { KINDS.indexOf(it) }

    /** Opens the viewer and records each frame up to and including the one in which the flight is open. */
    private fun recordFlight(): List<List<String>> {
        openViewer()
        val record = mutableListOf<List<String>>()
        do {
            frame()
            record += held()
        } while (flight.phase != MediaFlightPhase.Open && record.size < MAX_FRAMES)
        assertEquals("the flight did not open: $record", MediaFlightPhase.Open, flight.phase)
        return record
    }

    private fun recordFrames(count: Int): List<List<String>> =
        List(count) {
            frame()
            held()
        }

    /** The record from the first frame with more than the shown page. */
    private fun List<List<String>>.fromFirstNeighbour() = dropWhile { it.size <= 1 }

    @Test
    fun `until the media rests open only the shown page holds its content`() {
        show(middle)

        val record = recordFlight()

        assertTrue("the flight was too short to tell: $record", record.size > PLACED_FRAME)
        record.forEachIndexed { index, pages ->
            assertTrue("a neighbour in frame ${index + 1}: $record", pages.all { it == SHOWN })
        }
        assertEquals("no shown page once placed: $record", listOf(SHOWN), record[PLACED_FRAME - 1])
    }

    @Test
    fun `after the media rests the page after and then the page before come in frames of their own`() {
        show(middle)
        val flying = recordFlight()

        val record = listOf(flying.last()) + recordFrames(FRAMES_AFTER_REST)

        assertEquals("not only the shown page as it rests: $record", listOf(SHOWN), record.first())
        assertEquals(
            "not one page a frame, the one after first: $record",
            listOf(listOf(SHOWN, AFTER), listOf(BEFORE, SHOWN, AFTER)),
            record.fromFirstNeighbour().take(2),
        )
    }

    @Test
    fun `both neighbouring pages stay composed`() {
        show(middle)
        recordFlight()
        framesUntil { held().size == ALL_PAGES }

        val record = recordFrames(FRAMES_AFTER_REST)

        assertTrue("a page left: $record", record.all { it == listOf(BEFORE, SHOWN, AFTER) })
    }

    @Test
    fun `a first item gets the page after it once the media rests`() {
        show(preview.copy(items = persistentListOf(photoItem, gifItem), currentIndex = 0))
        recordFlight()

        val record = recordFrames(FRAMES_AFTER_REST)

        val composed = record.fromFirstNeighbour()
        assertTrue("no page after: $record", composed.isNotEmpty())
        assertTrue("the pages changed: $record", composed.all { it == listOf(SHOWN, AFTER) })
    }

    @Test
    fun `a last item gets the page before it by the second frame after the media rests`() {
        show(preview.copy(items = persistentListOf(videoItem, photoItem), currentIndex = 1))
        recordFlight()

        val record = recordFrames(FRAMES_AFTER_REST)

        // The first frame after rest is the one that would take a page after; the page before has the next.
        val expected = listOf(BEFORE, SHOWN)
        assertTrue("no page before in time: $record", record.take(LAST_PAGE_FRAMES).contains(expected))
        assertTrue("the page before left: $record", record.dropWhile { it != expected }.all { it == expected })
    }

    @Test
    fun `without a flight both neighbouring pages come in the same frame once the enter has settled`() {
        composeRule.mainClock.autoAdvance = false
        val enter = MutableTransitionState(false).apply { targetState = true }
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                AnimatedVisibility(visibleState = enter) {
                    ProvideNavAnimatedVisibilityScope(this) {
                        MediaViewerScreen(state = middle, onEvent = {}, onBack = {})
                    }
                }
            }
        }

        val record = mutableListOf<List<String>>()
        while (record.lastOrNull()?.size != ALL_PAGES && record.size < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            record += held()
        }

        assertEquals("the neighbours never came: $record", listOf(BEFORE, SHOWN, AFTER), record.last())
        assertTrue("there before the enter settled: $record", record.size > 1)
        assertTrue("not in one frame: $record", record.dropLast(1).all { it == listOf(SHOWN) })
    }

    private companion object {
        // The kinds of the middle fixture's pages, in the pager's order.
        const val BEFORE = "Video"
        const val SHOWN = "Photo"
        const val AFTER = "GIF"
        val KINDS = listOf(BEFORE, SHOWN, AFTER)
        val PAGE_KIND = Regex("""^(Video|Photo|GIF), """)
        const val ALL_PAGES = 3

        /** Composed in the first frame, measured ahead in the second, placed in the third. */
        const val PLACED_FRAME = 3
        const val FRAMES_AFTER_REST = 6
        const val LAST_PAGE_FRAMES = 2
    }
}
