package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * [CoveringPanes] (`docs/adr/0049-chat-list-under-the-conversation.md`, step 3): the layer below is composed once and
 * stays composed; while the cover is fully in, it is neither measured nor placed and its lifecycle is CREATED, from
 * Back's first frame it is placed and started again; it takes no focus or screen reader while covered; and the way in
 * and out composes nothing per frame.
 */
@RunWith(RobolectricTestRunner::class)
class CoveringPanesTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val state = CoveringPanesState()
    private lateinit var scope: CoroutineScope
    private val focus = FocusRequester()

    private var belowCreated = 0
    private var belowCompositions = 0
    private var coverCompositions = 0
    private var belowMeasures = 0

    /** How often the layer below's own graphics layer was made or set up again. */
    private var belowLayers = 0
    private var belowLifecycle: Lifecycle? = null
    private var belowPaused: () -> Boolean = { false }
    private var belowClicks = 0
    private lateinit var coverList: LazyListState

    /** Changed to make the layer below lay out again. */
    private var tick by mutableIntStateOf(0)

    private fun setContent() {
        composeRule.setContent {
            scope = rememberCoroutineScope()
            CoveringPanes(
                state = state,
                below = {
                    remember { belowCreated++ }
                    SideEffect { belowCompositions++ }
                    belowLifecycle = LocalLifecycleOwner.current.lifecycle
                    belowPaused = LocalAnimationsPaused.current
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { belowLayers++ }
                            .background(BelowColor)
                            .layout { measurable, constraints ->
                                tick
                                belowMeasures++
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.place(0, 0)
                                }
                            }.focusRequester(focus)
                            .focusable()
                            .testTag(BELOW),
                    ) { Text(BELOW_TEXT) }
                },
                cover = {
                    SideEffect { coverCompositions++ }
                    Text(COVER_TEXT)
                },
            )
        }
        composeRule.waitForIdle()
    }

    private fun run(action: suspend CoveringPanesState.() -> Unit) {
        composeRule.runOnIdle { scope.launch { state.action() } }
        composeRule.waitForIdle()
    }

    @Test
    fun `the layer below is composed once, covered and uncovered again`() {
        setContent()

        run { cover(snap()) }
        run { uncover(snap()) }
        run { cover(snap()) }

        assertEquals(1, belowCreated)
    }

    @Test
    fun `fully covered, the layer below keeps its layers, and Back's first frame makes none of them again`() {
        setContent()
        run { cover(snap()) }

        val measures = belowMeasures
        val layers = belowLayers
        composeRule.runOnIdle { state.startBack() }
        composeRule.waitForIdle()

        assertEquals(0 to 0, belowMeasures - measures to belowLayers - layers)
    }

    @Test
    fun `fully covered, the layer below changed lays out again under the cover, not in Back's first frame`() {
        setContent()
        run { cover(snap()) }

        composeRule.runOnIdle { tick++ }
        composeRule.waitForIdle()
        val measures = belowMeasures
        composeRule.runOnIdle { state.startBack() }
        composeRule.waitForIdle()

        assertEquals(0, belowMeasures - measures)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `fully covered, the layer below does not show through the cover`() {
        setContent()
        val uncovered = composeRule.onRoot().captureToImage().toPixelMap()
        run { cover(snap()) }
        val covered = composeRule.onRoot().captureToImage().toPixelMap()

        assertTrue("The layer below shows uncovered", uncovered.has(BelowColor))
        assertFalse("The layer below shows through the cover", covered.has(BelowColor))
    }

    @Test
    fun `the layer below's animations hold still only while covered fully`() {
        setContent()
        val uncovered = belowPaused()
        run { cover(snap()) }
        val covered = belowPaused()
        composeRule.runOnIdle { state.startBack() }
        composeRule.waitForIdle()

        assertFalse(uncovered)
        assertTrue(covered)
        assertFalse(belowPaused())
    }

    @Test
    fun `the layer below is CREATED while covered, STARTED from Back's first frame, CREATED again on a cancel`() {
        setContent()
        val uncovered = belowLifecycle?.currentState

        run { cover(snap()) }
        val covered = belowLifecycle?.currentState
        composeRule.runOnIdle { state.startBack() }
        composeRule.waitForIdle()
        val backStarted = belowLifecycle?.currentState
        composeRule.runOnIdle { state.cancelBack() }
        composeRule.waitForIdle()

        assertEquals(Lifecycle.State.RESUMED, uncovered)
        assertEquals(Lifecycle.State.CREATED, covered)
        assertTrue("Started from Back's first frame", backStarted?.isAtLeast(Lifecycle.State.STARTED) == true)
        assertEquals(Lifecycle.State.CREATED, belowLifecycle?.currentState)
    }

    @Test
    fun `starting covered, after a restore, the layer below is never started`() {
        val restored = CoveringPanesState(covering = true)
        var started = false
        composeRule.setContent {
            CoveringPanes(
                state = restored,
                below = {
                    val lifecycle = LocalLifecycleOwner.current.lifecycle
                    SideEffect { if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) started = true }
                },
                cover = { Text(COVER_TEXT) },
            )
        }
        composeRule.waitForIdle()

        assertEquals(false, started)
    }

    @Test
    fun `while covered, the layer below takes no focus and no screen reader finds it`() {
        setContent()
        composeRule.runOnIdle { focus.requestFocus() }
        composeRule.onNodeWithTag(BELOW).assertIsFocused()

        run { cover(snap()) }
        composeRule.onNodeWithTag(BELOW, useUnmergedTree = true).assertIsNotFocused()
        composeRule.runOnIdle { focus.requestFocus() }

        composeRule.onNodeWithText(BELOW_TEXT).assertDoesNotExist()
        composeRule.onNodeWithText(COVER_TEXT).assertExists()
        composeRule.onNodeWithTag(BELOW, useUnmergedTree = true).assertIsNotFocused()
    }

    @Test
    fun `the way in, the gesture and the way out compose nothing per frame`() {
        setContent()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnIdle { scope.launch { state.cover(tween(FRAMES * FRAME_MILLIS)) } }
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.advanceTimeBy(FRAME_MILLIS.toLong() * FRAMES)
        val belowAfterIn = belowCompositions
        val coverAfterIn = coverCompositions
        composeRule.runOnIdle { state.startBack() }
        repeat(FRAMES) { frame ->
            composeRule.runOnIdle { state.seekBack(frame / FRAMES.toFloat()) }
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.runOnIdle { scope.launch { state.uncover(tween(FRAMES * FRAME_MILLIS)) } }
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }

        // The cover composes as it comes in, and each layer at most once more as covering and Back flip.
        assertTrue("Below composed $belowAfterIn times on the way in", belowAfterIn <= 2)
        assertTrue("Cover composed $coverAfterIn times on the way in", coverAfterIn <= 1)
        assertTrue(
            "Below composed ${belowCompositions - belowAfterIn} times on the way out",
            belowCompositions - belowAfterIn <= 1,
        )
        assertTrue(
            "Cover composed ${coverCompositions - coverAfterIn} times on the way out",
            coverCompositions - coverAfterIn <= 1,
        )
    }

    @Test
    fun `a drag on the cover that starts under touch slop scrolls its list`() {
        setTouchContent()
        run { cover(snap()) }

        // A swipe that starts slowly: its first moves stay under touch slop, then it goes well past it.
        composeRule.onNodeWithTag(COVER_LIST).performTouchInput {
            down(center)
            repeat(SLOW_MOVES) { moveBy(Offset(0f, -1f)) }
            repeat(FAST_MOVES) { moveBy(Offset(0f, -height / 10f)) }
            up()
        }
        composeRule.waitForIdle()

        assertTrue("The cover's list did not scroll", coverList.firstVisibleItemIndex > 0)
    }

    @Test
    fun `while the cover is wanted, no touch reaches the layer below, even as Back places it again`() {
        setTouchContent()
        run { cover(snap()) }
        composeRule.runOnIdle { state.startBack() }
        composeRule.waitForIdle()

        // On the cover's strip, which has no pointer input of its own: only the cover's blocker stops these.
        composeRule.onNodeWithTag(COVER_STRIP).performTouchInput { click(center) }
        composeRule.onNodeWithTag(COVER_STRIP).performTouchInput {
            down(center)
            moveBy(Offset(0f, -1f))
            up()
        }
        composeRule.waitForIdle()

        assertEquals(0, belowClicks)
    }

    /** A click target filling the layer below; on the cover, a strip that takes no touches and a long list. */
    private fun setTouchContent() {
        composeRule.setContent {
            scope = rememberCoroutineScope()
            coverList = rememberLazyListState()
            CoveringPanes(
                state = state,
                below = { Box(Modifier.fillMaxSize().clickable { belowClicks++ }) },
                cover = {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxWidth().height(ITEM_HEIGHT).testTag(COVER_STRIP))
                        LazyColumn(Modifier.weight(1f).testTag(COVER_LIST), state = coverList) {
                            items(LIST_ITEMS) { Text("Message $it", Modifier.fillMaxWidth().height(ITEM_HEIGHT)) }
                        }
                    }
                },
            )
        }
        composeRule.waitForIdle()
    }

    private fun PixelMap.has(color: Color): Boolean =
        (0 until width).any { x -> (0 until height).any { y -> this[x, y] == color } }

    private companion object {
        /** The layer below's background, which nothing else draws. */
        val BelowColor = Color(0xFFFF00FF)
        const val BELOW = "below"
        const val COVER_LIST = "cover list"
        const val COVER_STRIP = "cover strip"
        const val LIST_ITEMS = 100
        val ITEM_HEIGHT = 48.dp

        /** One-pixel moves, under touch slop (8 dp) together. */
        const val SLOW_MOVES = 4
        const val FAST_MOVES = 5
        const val BELOW_TEXT = "The chat list"
        const val COVER_TEXT = "The conversation"
        const val FRAMES = 12
        const val FRAME_MILLIS = 16
    }
}
