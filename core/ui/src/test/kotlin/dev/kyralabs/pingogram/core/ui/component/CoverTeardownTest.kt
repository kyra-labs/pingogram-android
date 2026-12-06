package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalSurfacePlayback
import dev.kyralabs.pingogram.core.ui.transition.SurfacePlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The teardown of [CoveringPanes]' cover (`docs/adr/0049-chat-list-under-the-conversation.md`, step 8): the frame that
 * ends its way out, by the button or a back gesture, stops it; a later frame disposes of it and clears its view models,
 * once no finger or fling moves the layer below, or after its bound; covered again first, a new cover replaces it and
 * the old one's view models are cleared.
 */
@RunWith(RobolectricTestRunner::class)
class CoverTeardownTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val state = CoveringPanesState()
    private lateinit var scope: CoroutineScope
    private lateinit var list: LazyListState
    private var coverLifecycle: Lifecycle? = null
    private var frame = 0
    private var covers = 0
    private var stoppedAt: Int? = null
    private var disposedAt: Int? = null
    private var clearedAt: Int? = null
    private var belowClicks = 0
    private val playbackAt = mutableMapOf<SurfacePlayback, Int>()
    private var pausedAt: Int? = null

    @Test
    fun `the frame that ends the way back by the button stops the cover, and a later one disposes of it`() {
        assertLeavesThenDisposes(gesture = false)
    }

    @Test
    fun `the frame that ends the way back after a gesture stops the cover, and a later one disposes of it`() {
        assertLeavesThenDisposes(gesture = true)
    }

    @Test
    fun `what plays on surfaces holds from Back, and is released in a frame of its own before the teardown`() {
        setContent()
        val backAt = frame
        leave()
        val endedAt = frame
        advanceFrames(SETTLE_FRAMES)

        assertEquals("Not playing while covering", 0, playbackAt[SurfacePlayback.Play])
        assertEquals("Not held from Back's first frame", backAt + 1, playbackAt[SurfacePlayback.Hold])
        assertEquals("Not released in the frame after the way out", endedAt + 1, playbackAt[SurfacePlayback.Release])
        assertTrue("Not disposed of after the release", checkNotNull(disposedAt) > endedAt + 1)
    }

    @Test
    fun `by the button, its endless animations hold from Back's first frame, as what plays on surfaces does`() {
        setContent()
        val backAt = frame
        leave()

        assertEquals("Not held from Back's first frame", backAt + 1, pausedAt)
        assertEquals(playbackAt[SurfacePlayback.Hold], pausedAt)
    }

    @Test
    fun `after a back gesture, its endless animations hold only once it has left`() {
        setContent()
        leave(gesture = true)

        assertEquals("Not held in the frame it left in", frame, pausedAt)
    }

    @Test
    fun `once out, the cover takes no touch and no screen reader finds it`() {
        setContent()
        leave()

        composeRule.onNodeWithText(COVER_TEXT).assertDoesNotExist()
        composeRule.onNodeWithTag(LIST).performTouchInput { click(center) }
        composeRule.waitForIdle()

        assertEquals(1, belowClicks)
    }

    @Test
    fun `a finger on the panes, then a fling of the list below, hold the teardown until the list settles`() {
        setContent()
        leave()

        composeRule.onNodeWithTag(LIST).performTouchInput { down(center) }
        advanceFrames(HELD_FRAMES)
        val whileTouched = disposedAt
        composeRule.onNodeWithTag(LIST).performTouchInput {
            repeat(FLING_MOVES) { moveBy(Offset(0f, -height / FLING_STEPS)) }
            up()
        }
        advanceFrames(1)
        var flingFrames = 0
        while (list.isScrollInProgress) {
            assertNull("Disposed of in frame $frame of the fling", disposedAt)
            advanceFrames(1)
            flingFrames++
        }
        advanceFrames(SETTLE_FRAMES)

        assertNull("Disposed of while a finger was down", whileTouched)
        assertTrue("The list did not fling", flingFrames > 1)
        assertTrue("The fling outlasted the bound", flingFrames * FRAME_MILLIS < COVER_TEARDOWN_TIMEOUT_MILLIS)
        assertTrue("Never disposed of once the list settled", disposedAt != null)
    }

    @Test
    fun `a finger held down keeps the cover no longer than the bound`() {
        setContent()
        leave()

        composeRule.onNodeWithTag(LIST).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(COVER_TEARDOWN_TIMEOUT_MILLIS)
        advanceFrames(SETTLE_FRAMES)

        assertTrue("Still composed after the bound", disposedAt != null)
    }

    @Test
    fun `covered again before its teardown, a new cover replaces the old one, which is never shown again`() {
        setContent()
        leave()
        composeRule.mainClock.autoAdvance = true

        composeRule.runOnIdle { scope.launch { state.cover(snap()) } }
        composeRule.waitForIdle()

        assertTrue("The old cover was not disposed of", disposedAt != null)
        assertEquals("The old cover's view models were not cleared as it went", disposedAt, clearedAt)
        assertEquals(2, covers)
        assertEquals(Lifecycle.State.RESUMED, coverLifecycle?.currentState)
        composeRule.onNodeWithText(COVER_TEXT).assertExists()
    }

    @Test
    fun `covered again after its teardown but before the next frame, the old cover is still never shown again`() {
        setContent()
        leave()

        // A tap's open can land between the teardown and the frame that would dispose of the cover.
        composeRule.runOnIdle {
            state.tearDown()
            scope.launch(start = CoroutineStart.UNDISPATCHED) { state.cover(snap()) }
        }
        advanceFrames(SETTLE_FRAMES)

        assertTrue("The old cover was not disposed of", disposedAt != null)
        assertEquals("The old cover's view models were not cleared as it went", disposedAt, clearedAt)
        assertEquals(2, covers)
        assertEquals(Lifecycle.State.RESUMED, coverLifecycle?.currentState)
        composeRule.onNodeWithText(COVER_TEXT).assertExists()
    }

    /** Covers, then takes the cover out by the button or a gesture; the cover has left once this returns. */
    private fun leave(gesture: Boolean = false) {
        composeRule.runOnIdle { scope.launch { state.cover(snap()) } }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        if (gesture) {
            composeRule.runOnIdle {
                state.startBack()
                state.seekBack(GESTURE_PROGRESS)
            }
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.runOnIdle { scope.launch { state.uncover(tween(EXIT_FRAMES * FRAME_MILLIS)) } }
        while (!state.hasLeft) {
            frame++
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.waitForIdle()
    }

    private fun assertLeavesThenDisposes(gesture: Boolean) {
        setContent()
        leave(gesture)
        val endedAt = frame
        val stopped = coverLifecycle?.currentState
        val disposedInLastFrame = disposedAt
        val clearedInLastFrame = clearedAt

        advanceFrames(SETTLE_FRAMES)

        assertEquals(Lifecycle.State.CREATED, stopped)
        assertEquals("Stopped in another frame", endedAt, stoppedAt)
        assertNull("Disposed of in the frame that ended the way out", disposedInLastFrame)
        assertNull("View models cleared in the frame that ended the way out", clearedInLastFrame)
        assertTrue("Never disposed of", (disposedAt ?: 0) > endedAt)
        assertEquals("View models not cleared with the disposal", disposedAt, clearedAt)
        composeRule.onNodeWithText(COVER_TEXT).assertDoesNotExist()
    }

    private fun advanceFrames(count: Int) {
        repeat(count) {
            frame++
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.waitForIdle()
    }

    /**
     * A long list under the cover, which counts its clicks, and a cover that tells when it stops, when it goes and when
     * its view model, held as a conversation holds its own, is cleared.
     */
    private fun setContent() {
        composeRule.setContent {
            scope = rememberCoroutineScope()
            list = rememberLazyListState()
            CoveringPanes(
                state = state,
                below = {
                    LazyColumn(Modifier.fillMaxSize().testTag(LIST).clickable { belowClicks++ }, state = list) {
                        items(LIST_ITEMS) { Text("Chat $it", Modifier.fillMaxWidth().height(ITEM_HEIGHT)) }
                    }
                },
                cover = {
                    remember { covers++ }
                    coverLifecycle = LocalLifecycleOwner.current.lifecycle
                    LifecycleStartEffect(Unit) { onStopOrDispose { if (stoppedAt == null) stoppedAt = frame } }
                    viewModel(rememberViewModelStoreOwner()) { Probe { clearedAt = frame } }
                    DisposableEffect(Unit) { onDispose { disposedAt = frame } }
                    val playback = LocalSurfacePlayback.current()
                    SideEffect { playbackAt.getOrPut(playback) { frame } }
                    val paused = LocalAnimationsPaused.current()
                    SideEffect { if (paused && pausedAt == null) pausedAt = frame }
                    Box(Modifier.fillMaxSize()) { Text(COVER_TEXT) }
                },
            )
        }
        composeRule.waitForIdle()
    }

    private class Probe(
        onCleared: () -> Unit,
    ) : ViewModel() {
        init {
            addCloseable(onCleared)
        }
    }

    private companion object {
        const val LIST = "list"
        const val COVER_TEXT = "The conversation"
        const val LIST_ITEMS = 200
        val ITEM_HEIGHT = 48.dp
        const val EXIT_FRAMES = 12
        const val FRAME_MILLIS = 16
        const val HELD_FRAMES = 10
        const val SETTLE_FRAMES = 4
        const val FLING_MOVES = 4

        /** A move of a twentieth of the list per event: a fling well within the bound. */
        const val FLING_STEPS = 20f
        const val GESTURE_PROGRESS = 0.5f
    }
}
