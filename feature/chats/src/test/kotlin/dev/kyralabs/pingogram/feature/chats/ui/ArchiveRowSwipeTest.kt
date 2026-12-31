package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The archive row's swipe ([ArchiveRowSwipe]) in a scrolling list, as the chat list holds it: a touch that stops the
 * list does not hide the row by drifting sideways, as it does not swipe a chat ([RowSwipeCaughtTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ArchiveRowSwipeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var hidden = 0

    @Test
    fun `a touch that stops the scrolling list does not hide the row it drifts over`() {
        val listState = LazyListState()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                    items((0 until ROWS).toList()) { index ->
                        ArchiveRowSwipe(onHide = {
                            hidden++
                        }, modifier = Modifier.fillMaxWidth()) { Box(Modifier.height(ROW_HEIGHT)) { Text("$index") } }
                    }
                }
            }
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performTouchInput {
            down(Offset(center.x, height * FLING_FROM))
            repeat(FLING_STEPS) {
                moveBy(Offset(0f, -height * FLING_STEP))
                advanceEventTime(FLING_STEP_MILLIS)
            }
            up()
        }
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue("the list is still moving", listState.isScrollInProgress)

        composeRule.onRoot().performTouchInput { down(Offset(center.x, height * CATCH_AT)) }
        repeat(DRIFT_STEPS) {
            composeRule.onRoot().performTouchInput {
                moveBy(Offset(-viewConfiguration.touchSlop * DRIFT, viewConfiguration.touchSlop * DRIFT))
            }
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.onRoot().performTouchInput { up() }
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(0, hidden)
    }

    private companion object {
        const val ROWS = 200
        val ROW_HEIGHT = 72.dp
        const val FLING_FROM = 0.8f
        const val FLING_STEP = 0.05f
        const val FLING_STEPS = 6
        const val FLING_STEP_MILLIS = 8L
        const val FRAMES = 4
        const val CATCH_AT = 0.6f
        const val DRIFT = 1.5f
        const val DRIFT_STEPS = 6
    }
}
