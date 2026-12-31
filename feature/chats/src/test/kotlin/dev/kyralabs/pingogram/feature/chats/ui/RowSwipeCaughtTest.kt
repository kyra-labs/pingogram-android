package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A touch the list took the moment it landed, as one that stops a fling is: the row notices it
 * ([RowSwipe.caughtByList]) for as long as the finger is down, and its drag then reads a slop it never reaches
 * ([RowSwipeViewConfiguration]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class RowSwipeCaughtTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val swipe = RowSwipe(threshold = { it })

    private var slopSeenByRow = 0f

    @Test
    fun `a touch the list consumed on landing is marked caught until the finger lifts, and its slop is out of reach`() {
        setRow(listTakesTouchOnLanding = true)

        composeRule.onNodeWithTag(ROW).performTouchInput { down(center) }
        assertTrue(swipe.caughtByList)
        assertEquals(Float.MAX_VALUE, slopSeenByRow)

        composeRule.onNodeWithTag(ROW).performTouchInput { up() }
        assertFalse(swipe.caughtByList)
    }

    @Test
    fun `a touch the list left alone is not marked, and the row keeps the system's slop`() {
        setRow(listTakesTouchOnLanding = false)

        composeRule.onNodeWithTag(ROW).performTouchInput {
            down(center)
            moveBy(Offset(-viewConfiguration.touchSlop, 0f))
        }

        assertFalse(swipe.caughtByList)
        assertTrue(slopSeenByRow < Float.MAX_VALUE)
        assertEquals(SwipeToDismissBoxValue.Settled, swipe.state.currentValue)
    }

    private fun setRow(listTakesTouchOnLanding: Boolean) {
        composeRule.setContent {
            val base = LocalViewConfiguration.current
            val configuration = RowSwipeViewConfiguration(base, swipe)
            Box(
                Modifier.fillMaxSize().then(if (listTakesTouchOnLanding) Modifier.takesTouchOnLanding() else Modifier),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .watchTouchCaughtByList(swipe)
                        .testTag(ROW)
                        .readsSlop(configuration),
                )
            }
        }
    }

    private fun Modifier.readsSlop(configuration: RowSwipeViewConfiguration): Modifier =
        pointerInput(configuration) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                slopSeenByRow = configuration.touchSlop
            }
        }

    @Composable
    private fun Modifier.takesTouchOnLanding(): Modifier =
        pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
            }
        }

    private companion object {
        const val ROW = "row"
    }
}
