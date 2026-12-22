package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the viewer composes when a page of older media goes in front of its list: the shown page keeps its place
 * and only the pages beside it are composed, not every page that arrived.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerOlderPageTest : MediaViewerFlightScene() {
    private val preview = MediaPreviewData.photo
    private val opened = preview.items[0].copy(messageId = MESSAGE)

    private var state by mutableStateOf<MediaViewerUiState>(content(older = 0))

    /** The opened photo with [older] photos in front of it, the oldest first, and [newer] ones behind it. */
    private fun content(
        older: Int,
        newer: Int = 0,
    ): MediaViewerUiState.Content {
        val front = List(older) { opened.copy(messageId = OLDEST - older + it + 1) }
        val behind = List(newer) { opened.copy(messageId = MESSAGE + it + 1) }
        return preview.copy(
            items = (front + opened + behind).toImmutableList(),
            currentIndex = older,
            count = MediaCount(firstNumber = 1, total = TOTAL),
        )
    }

    /** The positions of the pages that hold their content: only such a page describes itself. */
    private fun pages(): List<Int> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }
            .mapNotNull {
                PAGE
                    .find(it)
                    ?.groupValues
                    ?.get(1)
                    ?.toInt()
            }.sorted()

    private fun load(next: MediaViewerUiState.Content) {
        composeRule.runOnUiThread {
            state = next
            // Told now, as a state written by a coroutine is, so that the next frame is the one that composes it.
            Snapshot.sendApplyNotifications()
        }
    }

    private fun grow(older: Int): List<List<Int>> {
        load(content(older))
        return List(FRAMES_AFTER) {
            frame()
            pages()
        }
    }

    private fun assertOnlyBeside(
        shown: Int,
        record: List<List<Int>>,
    ) {
        val beside = (shown - 1..shown + 1).toList()
        assertTrue("the shown page is gone: $record", record.all { shown in it })
        assertTrue("pages composed that are not beside the shown one: $record", record.all { beside.containsAll(it) })
    }

    @Test
    fun `an older page in front of a flown photo composes only the pages beside it`() {
        showOverlay(viewer = { MediaViewerScreen(state = state, onEvent = {}, onBack = {}) })
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(FRAMES_AFTER) { frame() }
        assertEquals(listOf(1), pages())

        assertOnlyBeside(shown = PAGE_SIZE + 1, grow(PAGE_SIZE))
    }

    @Test
    fun `an older page that arrives while the photo flies composes only the shown page`() {
        showOverlay(viewer = { MediaViewerScreen(state = state, onEvent = {}, onBack = {}) })
        openViewer()
        repeat(PLACED_FRAME) { frame() }
        assertEquals(MediaFlightPhase.Opening, flight.phase)

        val record = grow(PAGE_SIZE)

        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertTrue("more than the shown page while it flies: $record", record.all { it == listOf(PAGE_SIZE + 1) })
    }

    @Test
    fun `a second older page composes only the pages beside the shown one`() {
        showOverlay(viewer = { MediaViewerScreen(state = state, onEvent = {}, onBack = {}) })
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(FRAMES_AFTER) { frame() }
        grow(PAGE_SIZE)

        assertOnlyBeside(shown = 2 * PAGE_SIZE + 1, grow(2 * PAGE_SIZE))
    }

    @Test
    fun `an older page in front of a photo that did not fly composes only the pages beside it`() {
        composeRule.mainClock.autoAdvance = false
        val enter = MutableTransitionState(false).apply { targetState = true }
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                AnimatedVisibility(visibleState = enter) {
                    ProvideNavAnimatedVisibilityScope(this) {
                        MediaViewerScreen(state = state, onEvent = {}, onBack = {})
                    }
                }
            }
        }
        // Not the scene's frame: nothing is drawn before the first one, so there is no picture to take.
        repeat(ENTER_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue("the enter has not settled", enter.isIdle && enter.currentState)
        assertEquals(listOf(1), pages())

        assertOnlyBeside(shown = PAGE_SIZE + 1, grow(PAGE_SIZE))
        assertOnlyBeside(shown = 2 * PAGE_SIZE + 1, grow(2 * PAGE_SIZE))
    }

    /** Where the page at [position] is, or null while none of that position is composed. */
    private fun bounds(position: Int): Rect? =
        composeRule
            .onAllNodes(hasContentDescription("Photo, $position of ", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .singleOrNull()
            // Not boundsInRoot, which is clipped to the window: a page on its way off it would seem to stay.
            ?.let { Rect(it.positionInRoot, it.size.toSize()) }

    @Test
    fun `a page that arrives during a swipe waits until the pager rests`() {
        val events = mutableListOf<MediaViewerEvent>()
        state = content(older = 0, newer = NEWER)
        showOverlay(viewer = { MediaViewerScreen(state = state, onEvent = { events += it }, onBack = {}) })
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(FRAMES_AFTER) { frame() }
        val atRest = requireNotNull(bounds(1)) { "no shown page: ${pages()}" }

        composeRule.onRoot().performTouchInput {
            down(center)
            moveBy(Offset(-width * DRAGGED, 0f))
        }
        repeat(FRAMES_AFTER) { frame() }
        val dragged = requireNotNull(bounds(1)) { "no shown page: ${pages()}" }
        assertTrue("the drag did not move the pager: $atRest to $dragged", dragged.left < atRest.left)

        load(content(older = PAGE_SIZE, newer = NEWER))
        val held =
            List(FRAMES_AFTER) {
                frame()
                pages() to bounds(1)
            }
        assertTrue(
            "the pager did not keep the list it had under the finger, at $dragged: $held",
            held.all { (pages, shown) -> shown == dragged && 1 in pages && pages.all { it <= BESIDE_AT_MOST } },
        )

        composeRule.onRoot().performTouchInput { up() }
        val released = mutableListOf<List<Int>>()
        var frames = 0
        while ((released.lastOrNull()?.all { it > PAGE_SIZE } != true) && frames++ < MAX_FRAMES) {
            frame()
            released += pages()
        }
        repeat(FRAMES_AFTER) {
            frame()
            released += pages()
        }

        val turnedTo = PAGE_SIZE + 2
        assertTrue("never took the longer list: $released", released.last().contains(turnedTo))
        assertTrue("too many pages: $released", released.all { it.size in 1..BESIDE_AT_MOST })
        assertTrue(
            "pages composed that are neither where they were nor beside the settled one: $released",
            released.all { pages ->
                pages.all { it <= BESIDE_AT_MOST } || pages.all { it in turnedTo - 1..turnedTo + 1 }
            },
        )
        assertEquals(
            "settled pages, with $released",
            listOf(MESSAGE, MESSAGE + 1),
            events.filterIsInstance<MediaViewerEvent.PageSettled>().map { it.messageId },
        )
    }

    @Test
    fun `a viewer that did not fly, opened with older photos in front, never composes them all`() {
        state = content(older = PAGE_SIZE)
        composeRule.mainClock.autoAdvance = false
        val enter = MutableTransitionState(false).apply { targetState = true }
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                AnimatedVisibility(visibleState = enter) {
                    ProvideNavAnimatedVisibilityScope(this) {
                        MediaViewerScreen(state = state, onEvent = {}, onBack = {})
                    }
                }
            }
        }
        // Every photo page, one without a position included: before the enter settles the list is the opened item.
        val record = mutableListOf(photoPages())
        repeat(ENTER_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            record += photoPages()
        }

        assertTrue("the enter has not settled", enter.isIdle && enter.currentState)
        assertTrue("too many pages: $record", record.all { it.size <= BESIDE_AT_MOST })
        assertTrue("never showed the opened item alone: $record", record.contains(listOf(NO_POSITION)))
        val shown = PAGE_SIZE + 1
        assertTrue("never took the whole list: $record", shown in record.last())
        assertTrue(
            "pages composed that are not beside the opened one: $record",
            record.all { pages -> pages.all { it == NO_POSITION || it in shown - 1..shown + 1 } },
        )
    }

    /** The position of every composed photo page, [NO_POSITION] for one that says none. */
    private fun photoPages(): List<Int> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }
            .filter { it.startsWith("Photo") }
            .map {
                PAGE
                    .find(it)
                    ?.groupValues
                    ?.get(1)
                    ?.toInt() ?: NO_POSITION
            }.sorted()

    private companion object {
        /** As many as the repository loads at once. */
        const val PAGE_SIZE = 40
        const val OLDEST = -1L
        const val TOTAL = 500
        const val FRAMES_AFTER = 6
        const val ENTER_FRAMES = 120

        /** Photos behind the opened one, so that there is a page to swipe to. */
        const val NEWER = 3

        /** Of the pager's width: far enough that letting go turns the page. */
        const val DRAGGED = 0.7f

        /** The shown page and one on each side. */
        const val BESIDE_AT_MOST = 3
        const val NO_POSITION = 0

        /** Composed in the first frame, measured ahead in the second, placed in the third. */
        const val PLACED_FRAME = 3
        val PAGE = Regex("""^Photo, (\d+) of \d+""")
    }
}
