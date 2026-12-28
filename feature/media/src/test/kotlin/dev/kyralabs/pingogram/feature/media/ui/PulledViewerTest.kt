package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import dev.kyralabs.pingogram.feature.media.ui.zoom.detectZoomGestures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Who gets the finger on a profile photo: the pull ([pullsProfilePhoto]), the pager or the zoom. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class PulledViewerTest {
    @get:Rule(order = 0)
    val activity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val dismiss = DismissState().also { it.photoPull = ProfilePhotoPull() }
    private val zoom = ZoomState()
    private val pager = PagerState { 2 }
    private var closed = 0

    /** The photos' keys: a photo that is deleted takes its page with it. */
    private var keys by mutableStateOf(listOf(1, 2))
    private var start = Offset.Zero
    private var slop = 0f

    /** Two photos as the viewer has them, without a flight: the pages themselves move with the pull. */
    @Before
    fun showPages() {
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                val viewer = rememberPulledViewer(dismiss, onBack = { closed++ })
                val scope = rememberCoroutineScope()
                Box(Modifier.fillMaxSize().followingDismiss(dismiss)) {
                    HorizontalPager(pager, key = { keys[it] }) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pullsProfilePhoto(viewer)
                                .pointerInput(Unit) { detectTapGestures {} }
                                .pointerInput(Unit) { detectZoomGestures(zoom, scope) },
                        )
                    }
                }
            }
        }
        composeRule.onRoot().performTouchInput {
            start = center
            slop = viewConfiguration.touchSlop
            zoom.bounds =
                ZoomBounds(
                    content = Size(width.toFloat(), width.toFloat()),
                    container = Size(width.toFloat(), height.toFloat()),
                )
        }
        composeRule.waitForIdle()
    }

    /** Moves the finger by [way] of the page's height, slowly enough not to be a fling. */
    private fun TouchInjectionScope.pull(way: Offset) {
        down(start)
        repeat(STEPS) { moveBy(way * height.toFloat() / STEPS.toFloat(), delayMillis = STEP_MILLIS) }
    }

    /** Moves the finger down by [heights] of the page, as quick as a fling. */
    private fun TouchInjectionScope.pullQuickly(heights: Float) {
        down(start)
        repeat(STEPS) { moveBy(Offset(0f, height * heights / STEPS), delayMillis = QUICK_STEP_MILLIS) }
    }

    private fun assertNotPulled() {
        assertEquals(Offset.Zero, dismiss.dragged)
        assertEquals(1f, dismiss.draggedScale, 0f)
        assertEquals(0, closed)
    }

    @Test
    fun `down first, the photo follows the finger in every direction, the page moving under it`() {
        var finger = Offset.Zero
        composeRule.onRoot().performTouchInput { pull(Offset(0f, 0.05f)) }
        // One at a time: the page is drawn where the last one had it, as the next one comes.
        repeat(STEPS) {
            composeRule.onRoot().performTouchInput {
                moveBy(Offset(width * 0.02f, height * 0.005f), delayMillis = STEP_MILLIS)
                finger = Offset(width * 0.2f, height * 0.1f)
            }
            composeRule.waitForIdle()
        }

        assertTrue("as large as before", dismiss.draggedScale < 1f)
        // The point of the photo under the finger as it began to follow is under it still.
        val held = (finger - dismiss.dragged) / dismiss.draggedScale
        assertEquals(0f, held.x, 1f)
        assertEquals(slop, held.y, 1f)
        assertEquals(0, pager.currentPage)
    }

    @Test
    fun `aside first, it turns the page and pulls nothing`() {
        composeRule.onRoot().performTouchInput {
            swipe(start, start - Offset(width * 0.6f, height * 0.2f), SWIPE_MILLIS)
        }
        composeRule.waitForIdle()

        assertEquals(1, pager.currentPage)
        assertNotPulled()
    }

    @Test
    fun `a finger that goes aside first pulls nothing, though it goes down then`() {
        composeRule.onRoot().performTouchInput {
            down(start)
            // Slanted, more aside than down, and too short for the pager to have taken it.
            moveBy(Offset(-slop * 0.9f, slop * 0.7f))
            repeat(STEPS) { moveBy(Offset(0f, height * 0.02f), delayMillis = STEP_MILLIS) }
        }

        assertNotPulled()
    }

    @Test
    fun `a quick finger that goes down more than aside pulls, however far aside its first step was`() {
        composeRule.onRoot().performTouchInput {
            down(start)
            repeat(2) { moveBy(Offset(-slop * 2f, slop * 4f)) }
        }

        assertTrue("not pulled: ${dismiss.dragged}", dismiss.dragged.y > 0f && dismiss.dragged.x < 0f)
        assertEquals(0f, pager.currentPageOffsetFraction, 0f)
    }

    @Test
    fun `a finger that stops a turning page does not pull it`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performTouchInput {
            swipe(start, start - Offset(width * 0.4f, 0f), SWIPE_MILLIS)
        }
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue("the page does not turn", pager.isScrollInProgress)

        composeRule.onRoot().performTouchInput { pull(Offset(0f, 0.2f)) }

        assertNotPulled()
    }

    @Test
    fun `a second finger ends the pull and has the photo to zoom, and nothing closes, however far the pull went`() {
        composeRule.onRoot().performTouchInput {
            pull(Offset(0f, 0.3f))
            down(1, start + Offset(width * 0.1f, 0f))
            repeat(STEPS) { moveBy(1, Offset(width * 0.03f, 0f), delayMillis = STEP_MILLIS) }
        }
        composeRule.waitForIdle()
        assertTrue("not zoomed", zoom.isZoomed)
        assertNotPulled()

        // Neither does the finger that stays: the photo is zoomed in, and it pans.
        composeRule.onRoot().performTouchInput {
            up(1)
            repeat(STEPS) { moveBy(Offset(0f, height * 0.02f), delayMillis = STEP_MILLIS) }
            up()
        }
        composeRule.waitForIdle()
        assertNotPulled()
    }

    @Test
    fun `a short, quick pull closes as the finger lets go, but not once it has rested`() {
        composeRule.onRoot().performTouchInput {
            pullQuickly(SHORT)
            advanceEventTime(REST_MILLIS)
            up()
        }
        composeRule.waitForIdle()
        assertNotPulled()

        composeRule.onRoot().performTouchInput {
            pullQuickly(SHORT)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun `a far, quick pull that rests before it lets go closes without a throw`() {
        val flight = MediaFlight().apply { away = MediaFlightKey(chatId = 1, mediaId = 1) }
        composeRule.onRoot().performTouchInput {
            dismiss.flight = DismissFlight(flight, height.toFloat(), backShift = 0f)
            pullQuickly(0.3f)
            advanceEventTime(REST_MILLIS)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, closed)
        assertEquals(Offset.Zero, flight.hold.velocity)
    }

    @Test
    fun `a second finger that ends the pull after a rest does not throw the photo either`() {
        composeRule.onRoot().performTouchInput { pullQuickly(SHORT) }
        val held = dismiss.dragged.y
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performTouchInput {
            advanceEventTime(REST_MILLIS)
            down(1, start + Offset(width * 0.1f, 0f))
        }

        repeat(STEPS) {
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue("thrown to ${dismiss.dragged.y} from $held", dismiss.dragged.y <= held)
        }
        assertTrue("does not spring back", dismiss.dragged.y < held)
    }

    @Test
    fun `a photo that is deleted while it is held does not leave the next one where it was`() {
        composeRule.onRoot().performTouchInput { pull(Offset(0f, 0.3f)) }
        assertTrue(dismiss.dragged.y > 0f)

        keys = listOf(3, 2)
        composeRule.waitForIdle()

        assertNotPulled()
    }

    @Test
    fun `a viewer that leaves already is not pulled`() {
        dismiss.dismiss { }

        composeRule.onRoot().performTouchInput { pull(Offset(0f, 0.3f)) }

        assertNotPulled()
    }

    private companion object {
        const val STEPS = 10
        const val STEP_MILLIS = 60L
        const val SWIPE_MILLIS = 120L
        const val QUICK_STEP_MILLIS = 4L
        const val REST_MILLIS = 500L

        /** A pull too short to close the viewer unless it is a fling, in heights of the page. */
        const val SHORT = 0.08f
    }
}
