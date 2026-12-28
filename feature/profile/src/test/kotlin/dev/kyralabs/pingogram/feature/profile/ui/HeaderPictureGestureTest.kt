package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * Fingers and a wheel on a page that is pulled down at its top ([HeaderPicturePull]) and moves with them as the profile
 * does: throws, the way back before anything else scrolls, and what must not open it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HeaderPictureGestureTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var pull: HeaderPicturePull
    private lateinit var grid: LazyGridState
    private lateinit var behavior: TopAppBarScrollBehavior

    @After
    fun animationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `let go in a hurry its direction decides`() {
        show()

        drag(WAY * 0.3f, FAST_STEP_MILLIS, steps = 4)
        lift()
        assertEquals(WAY.toFloat(), pull.distance, 0f)

        drag(-WAY * 0.3f, FAST_STEP_MILLIS, steps = 4)
        lift()
        assertAtRest()
    }

    @Test
    fun `a finger that rested before it let go has no speed`() {
        show()

        drag(WAY * 0.3f, FAST_STEP_MILLIS, steps = 4)
        rest()

        assertAtRest()
    }

    @Test
    fun `however hard it is thrown it stays near its end`() {
        show()
        drag(WAY * 0.5f, FAST_STEP_MILLIS, steps = 2)
        lift(settle = false)
        assertTrue("${highest()}", highest() < WAY * 1.12f)

        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        drag(-WAY * 0.5f, FAST_STEP_MILLIS, steps = 2)
        lift(settle = false)
        assertTrue("${lowest()}", lowest() in -WAY * 0.12f..0f)
    }

    @Test
    fun `scrolling up takes the picture back first, and the rest scrolls the page`() {
        show()
        drag(WAY.toFloat())
        rest()

        drag(-WAY / 2f)
        assertEquals(WAY / 2f, pull.distance, PIXEL)
        assertEquals(0f, behavior.state.heightOffset, 0f)

        drag(-WAY / 2f - BAR - 100f)
        assertFalse(pull.isLifted)
        assertEquals(0f, pull.distance, 0f)
        assertEquals(-BAR, behavior.state.heightOffset, 0f)
        val scrolled = scrolled()
        assertTrue("$scrolled", scrolled > 0f)

        // The same finger can pull it down again.
        drag(scrolled + BAR + 40f)
        assertEquals(40f, pull.distance, PIXEL)
    }

    @Test
    fun `a fling that arrives at the top does not open it, nor does a drag that began below it`() {
        show()
        composeRule.runOnIdle { grid.requestScrollToItem(3) }
        composeRule.waitForIdle()

        drag(400f, FAST_STEP_MILLIS, steps = 4)
        lift(settle = false)
        assertEquals(0f, highest(), 0f)
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        assertEquals(0f, scrolled(), 0f)

        composeRule.runOnIdle { grid.requestScrollToItem(1) }
        composeRule.waitForIdle()
        drag(2_000f)
        assertEquals(0f, scrolled(), 0f)
        assertAtRest()
    }

    @Test
    fun `a drag on the header does the same`() {
        show()

        drag(WAY / 2f, on = HEADER)
        assertEquals(WAY / 2f, pull.distance, PIXEL)
        rest(on = HEADER)
        assertEquals(WAY.toFloat(), pull.distance, 0f)

        drag(-WAY - BAR - 50f, on = HEADER)
        assertFalse(pull.isLifted)
        assertEquals(-BAR, behavior.state.heightOffset, 0f)
        assertEquals(0f, scrolled(), 0f)
        rest(on = HEADER)
        assertEquals(-BAR, behavior.state.heightOffset, 0f)
    }

    @Test
    fun `a wheel does not open it, and closes it before it scrolls the page`() {
        show()
        wheel(-5f)
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        assertAtRest()

        drag(WAY.toFloat())
        rest()
        wheel(1f)
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        assertAtRest()
        assertEquals(0f, behavior.state.heightOffset, 0f)

        wheel(1f)
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        assertTrue(behavior.state.heightOffset < 0f)
    }

    @Test
    fun `with reduced motion it follows the finger and is there at once when let go`() {
        setAnimatorDurationScale(0f)
        show()

        drag(WAY / 2f)
        assertEquals(WAY / 2f, pull.distance, PIXEL)
        composeRule.onNodeWithTag(GRID).performTouchInput { up() }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(WAY.toFloat(), pull.distance, 0f)
    }

    private fun wheel(notches: Float) {
        composeRule.onNodeWithTag(GRID).performMouseInput {
            moveTo(center)
            scroll(notches)
        }
    }

    private var isDown = false

    /** Moves the finger by [way] in [steps] of [stepMillis], down first where it is up: past the touch slop then. */
    private fun drag(
        way: Float,
        stepMillis: Long = SLOW_STEP_MILLIS,
        steps: Int = 8,
        on: String = GRID,
    ) {
        composeRule.onNodeWithTag(on).performTouchInput {
            if (!isDown) {
                down(center)
                moveBy(Offset(0f, if (way > 0f) viewConfiguration.touchSlop else -viewConfiguration.touchSlop))
                isDown = true
            }
        }
        // One event at a time, so the page under the finger has moved before the next one.
        val step = Offset(0f, way / steps)
        repeat(steps) { composeRule.onNodeWithTag(on).performTouchInput { moveBy(step, stepMillis) } }
    }

    /** The finger rests, then lets go: Android sends nothing while it rests. */
    private fun rest(on: String = GRID) = lift(on = on, after = RESTED_MILLIS)

    private fun lift(
        settle: Boolean = true,
        on: String = GRID,
        after: Long = 0L,
    ) {
        if (!settle) composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(on).performTouchInput {
            advanceEventTime(after)
            up()
        }
        isDown = false
        if (settle) composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
    }

    private fun highest() = overFrames().max()

    private fun lowest() = overFrames().min()

    private fun overFrames(): List<Float> {
        val seen =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                pull.distance
            }
        composeRule.mainClock.autoAdvance = true
        return seen
    }

    private fun assertAtRest() {
        composeRule.waitForIdle()
        assertEquals(0f, pull.distance, 0f)
        assertFalse(pull.isLifted)
    }

    private fun scrolled(): Float =
        composeRule.runOnIdle {
            (grid.firstVisibleItemIndex * itemPx + grid.firstVisibleItemScrollOffset).toFloat()
        }

    private val itemPx: Int get() = with(composeRule.density) { ITEM.roundToPx() }

    private fun show() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                grid = rememberLazyGridState()
                behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                behavior.state.heightOffsetLimit = -BAR
                pull = rememberHeaderPicturePull(grid, behavior)
                pull.measureRoom = { HeaderPictureRoom(way = WAY) }
                pull.hasPicture = { true }
                Column(Modifier.fillMaxSize().pullsHeaderPicture(pull, behavior)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .testTag(HEADER)
                            .dragsHeaderPicture(pull, behavior)
                            // In the layout phase, as the profile, so the finger's speed is measured as there.
                            .layout { measurable, constraints ->
                                val height = (2 * BAR + behavior.state.heightOffset + pull.distance).roundToInt()
                                val header =
                                    measurable.measure(
                                        constraints.copy(minHeight = height, maxHeight = height),
                                    )
                                layout(header.width, height) { header.place(0, 0) }
                            },
                    )
                    LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize().testTag(GRID), grid) {
                        items(ITEMS) { Box(Modifier.fillMaxWidth().height(ITEM)) }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val GRID = "grid"
        const val HEADER = "header"
        const val WAY = 400
        const val BAR = 200f
        const val ITEMS = 100
        val ITEM = 80.dp

        const val SLOW_STEP_MILLIS = 200L
        const val FAST_STEP_MILLIS = 16L
        const val RESTED_MILLIS = 500L
        const val SETTLED_MILLIS = 3_000L
        const val FRAMES = 60
        const val PIXEL = 1f
    }
}
