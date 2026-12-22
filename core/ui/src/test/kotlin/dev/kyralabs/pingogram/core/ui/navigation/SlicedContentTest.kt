package dev.kyralabs.pingogram.core.ui.navigation

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ShouldPauseCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [SlicedContent] frame by frame with slices the test decides: nothing of the content before all of it is composed,
 * applied, measured ahead and placed, every part composed once, and a clean exit when it is left half way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SlicedContentTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var contentCompositions = 0
    private var placedCalls = 0
    private var placedInFrame = 0
    private var frame = 0
    private val itemCompositions = IntArray(ITEMS)
    private var itemsStarted = 0
    private var itemsDisposed = 0

    private fun show(
        slices: OverlaySlices,
        showing: () -> Boolean = { true },
        content: @Composable () -> Unit = { Items() },
    ) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalOverlaySlices provides slices) {
                if (showing()) {
                    Box(Modifier.size(PARENT_DP.dp, PARENT_DP.dp).testTag(PARENT)) {
                        SlicedContent(onPlaced = {
                            placedCalls++
                            placedInFrame = frame
                        }) {
                            contentCompositions++
                            content()
                        }
                    }
                }
            }
        }
    }

    private fun step() {
        frame++
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Composable
    private fun Items() {
        Box(Modifier.fillMaxSize().testTag(CONTENT)) {
            repeat(ITEMS) { Item(it) }
        }
    }

    @Composable
    private fun Item(index: Int) {
        itemCompositions[index]++
        DisposableEffect(index) {
            itemsStarted++
            onDispose { itemsDisposed++ }
        }
    }

    private fun contentInTree() = composeRule.onAllNodesWithTag(CONTENT).fetchSemanticsNodes().size

    private fun contentWidth() =
        composeRule
            .onNodeWithTag(CONTENT)
            .fetchSemanticsNode()
            .boundsInRoot.width

    /** The content's nodes that are laid out and placed in their parent: what a frame can draw. */
    private fun contentPlaced() =
        composeRule.onAllNodesWithTag(CONTENT).fetchSemanticsNodes().count { it.layoutInfo.isPlaced }

    /** Writes state as the app does, between frames: the next frame recomposes what read it. */
    private fun write(change: () -> Unit) =
        composeRule.runOnIdle {
            change()
            Snapshot.sendApplyNotifications()
        }

    private fun stepUntilPlaced(): Int {
        var steps = 0
        while (placedCalls == 0 && steps < MAX_FRAMES) {
            step()
            steps++
        }
        assertTrue("not placed after $steps frames", placedCalls > 0)
        return steps
    }

    @Test
    fun `the first slice runs in the frame the content first composes in and nothing is placed in it`() {
        show(WholeSlices)

        assertEquals("composed in the frame it first composes in", 1, contentCompositions)
        assertEquals(List(ITEMS) { 1 }, itemCompositions.toList())
        assertEquals("applied in that frame", ITEMS, itemsStarted)
        assertEquals(0, contentPlaced())
        assertEquals(0, placedCalls)
    }

    @Test
    fun `slices that never pause compose the content once, apply it, measure it a frame later, then place it`() {
        show(WholeSlices)
        assertEquals("in the tree, not laid out, in frame 0", 1, contentInTree())
        assertEquals(0f, contentWidth(), 0f)

        step()
        assertEquals("measured ahead in frame 1", 0, placedCalls)
        assertEquals("placed in frame 1", 0, contentPlaced())
        assertTrue("not measured in frame 1", contentWidth() > 0f)
        step()

        assertEquals("placed in frame $PLACED_FRAME", 1, placedCalls)
        assertEquals(PLACED_FRAME, placedInFrame)
        assertEquals(1, contentPlaced())
        assertEquals(1, contentCompositions)
        repeat(FRAMES_AFTER) { step() }
        assertEquals("placed again", 1, placedCalls)
        assertEquals("composed again", 1, contentCompositions)
        assertEquals(List(ITEMS) { 1 }, itemCompositions.toList())
    }

    @Test
    fun `slices that pause take several frames, compose each item once and place nothing before all is composed`() {
        val slices = PausingSlices(every = PAUSE_EVERY)
        show(slices)

        var partial = if (itemCompositions.sum() in 1 until ITEMS) 1 else 0
        assertEquals("applied before all of it was composed", 0, itemsStarted)
        while (placedCalls == 0 && frame < MAX_FRAMES) {
            step()
            if (placedCalls == 0) {
                assertEquals("placed in frame $frame, before the call", 0, contentPlaced())
                if (itemCompositions.sum() in 1 until ITEMS) partial++
            }
        }

        assertEquals(1, placedCalls)
        assertTrue("composed in one slice: ${slices.count}", slices.count > 1)
        assertTrue("no frame ended with only part of it composed", partial > 0)
        assertEquals(1, contentInTree())
        assertEquals(List(ITEMS) { 1 }, itemCompositions.toList())
        assertEquals(ITEMS, itemsStarted)
        assertEquals(0, itemsDisposed)
    }

    @Test
    fun `the content fills the size its parent gives it and is placed at the origin`() {
        show(WholeSlices)
        stepUntilPlaced()

        val parent = composeRule.onNodeWithTag(PARENT).fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNodeWithTag(CONTENT).fetchSemanticsNode().boundsInRoot
        assertEquals(parent.left, content.left, 0f)
        assertEquals(parent.top, content.top, 0f)
        assertEquals(parent.width, content.width, 0f)
        assertEquals(parent.height, content.height, 0f)
        val expected = with(composeRule.density) { PARENT_DP.dp.roundToPx() }
        assertEquals(expected.toFloat(), content.width, 0f)
        assertEquals(expected.toFloat(), content.height, 0f)
    }

    @Test
    fun `leaving before the content is complete disposes what began and leaves nothing behind`() {
        var showing by mutableStateOf(true)
        show(PausingSlices(every = PAUSE_EVERY), showing = { showing })
        assertTrue("all of it was composed before it was left", itemCompositions.sum() in 1 until ITEMS)

        write { showing = false }
        step()
        repeat(FRAMES_AFTER) { step() }

        assertEquals("an item that started was not disposed", itemsStarted, itemsDisposed)
        assertEquals(0, itemsStarted)
        assertEquals(0, contentInTree())
        composeRule.onAllNodesWithTag(PARENT).assertCountEquals(0)
        assertEquals(0, placedCalls)
    }

    @Test
    fun `leaving after the content is composed and applied but not placed disposes all of it`() {
        var showing by mutableStateOf(true)
        show(WholeSlices, showing = { showing })
        assertEquals(ITEMS, itemsStarted)
        assertEquals(0, placedCalls)

        write { showing = false }
        step()
        repeat(FRAMES_AFTER) { step() }

        assertEquals(ITEMS, itemsDisposed)
        assertEquals(0, contentInTree())
        assertEquals(0, placedCalls)
    }

    @Test
    fun `a state the content reads recomposes it once in the next frame after it is placed`() {
        var counter by mutableIntStateOf(0)
        var shown = -1
        var reads = 0
        show(WholeSlices) {
            shown = counter
            reads++
            Items()
        }
        stepUntilPlaced()
        assertEquals(0, shown)
        assertEquals(1, reads)

        write { counter = 1 }
        step()

        assertEquals(1, shown)
        assertEquals("recomposed more than once", 2, reads)
        assertEquals(1, contentInTree())
        step()
        assertEquals("recomposed again with nothing changed", 2, reads)
        assertEquals(List(ITEMS) { 1 }, itemCompositions.toList())
    }

    @Test
    fun `the content sees the locals provided above it`() {
        var seen = ""
        val local = staticCompositionLocalOf { "default" }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalOverlaySlices provides WholeSlices, local provides "provided") {
                SlicedContent {
                    seen = local.current
                    Box(Modifier.fillMaxSize().testTag(CONTENT))
                }
            }
        }

        repeat(MAX_FRAMES) { if (contentInTree() == 0) step() }

        assertEquals("provided", seen)
        assertEquals(1, contentInTree())
    }

    /** Slices that never stop: the whole content composes in the first one. */
    private object WholeSlices : OverlaySlices {
        override fun slice() = ShouldPauseCallback { false }
    }

    /** Pauses every [every]th check of a slice, so a content of many small parts takes several frames. */
    private class PausingSlices(
        private val every: Int,
    ) : OverlaySlices {
        var count = 0
            private set

        override fun slice(): ShouldPauseCallback {
            count++
            var checks = 0
            return ShouldPauseCallback { ++checks % every == 0 }
        }
    }

    private companion object {
        const val PARENT = "parent"
        const val CONTENT = "content"
        const val ITEMS = 20
        const val PAUSE_EVERY = 4
        const val PARENT_DP = 200
        const val MAX_FRAMES = 60
        const val FRAMES_AFTER = 3

        /** With slices that never pause: composed and applied in frame 0, measured ahead in 1, placed in 2. */
        const val PLACED_FRAME = 2
    }
}
