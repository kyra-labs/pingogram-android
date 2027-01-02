package dev.kyralabs.pingogram.feature.chats.ui

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A row's one swipe state ([RowSwipe]): the row and what it reveals ([SwipeBackground]) read the same "away from its
 * place", which turns on as a drag starts and off once the row is back, for every swipe of the row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class RowSwipeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var swipe: RowSwipe

    // The row's own scope, whose frame clock runs the swipe's spring back.
    private lateinit var scope: CoroutineScope

    @Test
    fun `a row is away from its place while dragged, and back at rest once released short of the threshold`() {
        setRow()
        assertFalse(swipe.swiping)

        composeRule.onNodeWithTag(ROW).performTouchInput {
            down(center)
            moveBy(Offset(-width * 0.2f, 0f))
        }
        composeRule.waitForIdle()
        assertTrue(swipe.swiping)

        composeRule.onNodeWithTag(ROW).performTouchInput { up() }
        composeRule.waitForIdle()
        assertFalse(swipe.swiping)
        assertEquals(SwipeToDismissBoxValue.Settled, swipe.state.currentValue)
    }

    @Test
    fun `every swipe of the row starts and ends the same way`() {
        var dismissed = 0
        setRow(onDismiss = { dismissed++ })

        repeat(2) {
            composeRule.onNodeWithTag(ROW).performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
            assertTrue(swipe.swiping)

            composeRule.runOnIdle { scope.launch { swipe.state.reset() } }
            composeRule.waitForIdle()
            assertFalse(swipe.swiping)
        }
        assertEquals(2, dismissed)
    }

    @Test
    fun `the archive row is told while it is away from its place`() {
        val told = mutableListOf<Boolean>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ArchiveRowSwipe(onHide = {}) { dragged ->
                    told += dragged
                    Box(Modifier.testTag(ROW).fillMaxWidth().height(72.dp)) { Text("Archive") }
                }
            }
        }

        composeRule.onNodeWithTag(ROW).performTouchInput {
            down(center)
            moveBy(Offset(-width * 0.2f, 0f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ROW).performTouchInput { up() }
        composeRule.waitForIdle()

        assertEquals(listOf(false, true, false), told.distinctUntilChanged())
    }

    /** `Confirm` exists from Android 11, and AndroidX has a substitute below it. */
    @Test
    @Config(sdk = [Build.VERSION_CODES.R])
    fun `hiding the archive row confirms on Android 11 too`() {
        val haptics = RecordingHaptics()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    ArchiveRowSwipe(onHide = {}) {
                        Box(Modifier.testTag(ROW).fillMaxWidth().height(72.dp)) { Text("Archive") }
                    }
                }
            }
        }

        composeRule.onNodeWithTag(ROW).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertEquals(listOf(AppHapticEffect.Threshold, HapticFeedbackType.Confirm), haptics.played)
    }

    private fun setRow(onDismiss: () -> Unit = {}) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                swipe = rememberRowSwipe()
                scope = rememberCoroutineScope()
                SwipeToDismissBox(
                    state = swipe.state,
                    backgroundContent = {
                        SwipeBackground(swipe, REVEAL, REVEAL, SwipeFeedback(swipe.threshold, FEEDBACK_SPEC))
                    },
                    onDismiss = { onDismiss() },
                ) {
                    Box(Modifier.testTag(ROW).fillMaxWidth().height(72.dp)) { Text("Ada") }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun List<Boolean>.distinctUntilChanged(): List<Boolean> =
        filterIndexed { index, value -> index == 0 || this[index - 1] != value }

    private companion object {
        const val ROW = "row"
        val REVEAL =
            SwipeReveal(UiR.drawable.ic_visibility_off, R.string.chat_list_archive_row_swipe_hide, SwipeTone.Secondary)
        val FEEDBACK_SPEC = spring<Float>()
    }
}
