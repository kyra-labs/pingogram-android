package dev.kyralabs.pingogram.feature.settings.ui.reminders

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A reminder's swipe ([ReminderSwipe]) and what the finger feels of it: the line where letting go acts, both ways. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ReminderSwipeTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val haptics = RecordingHaptics()
    private val done = mutableListOf<String>()

    private fun setRow() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    ReminderSwipe(
                        shape = MaterialTheme.shapes.large,
                        labels = ReminderSwipeLabels(done = "Mark done", delete = "Delete"),
                        onDone = { done += "done" },
                        onDelete = { done += "deleted" },
                    ) { Box(Modifier.testTag(ROW).fillMaxWidth().height(72.dp)) }
                }
            }
        }
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeRule.onNodeWithTag(ROW).performTouchInput(block)
        composeRule.waitForIdle()
    }

    @Test
    fun `a swipe is felt once, at its line, and the row springs back in silence`() {
        setRow()

        touch { swipeLeft() }

        assertEquals(listOf("deleted"), done)
        assertEquals(listOf(AppHapticEffect.Threshold), haptics.played)
    }

    @Test
    fun `the line is where letting go acts, well before the middle, and is felt on the way back too`() {
        setRow()

        touch {
            down(centerLeft)
            moveBy(Offset(SHORT_OF_LINE.toPx(), 0f))
        }
        assertEquals(emptyList<Any>(), haptics.played)
        touch { moveBy(Offset(PAST_LINE.toPx(), 0f)) }
        assertEquals(listOf(AppHapticEffect.Threshold), haptics.played)
        touch { moveBy(Offset(-PAST_LINE.toPx(), 0f)) }
        touch { up() }

        assertEquals(emptyList<String>(), done)
        assertEquals(List(2) { AppHapticEffect.Threshold }, haptics.played)
    }

    private companion object {
        const val ROW = "row"

        /** Of Material's 56 dp, the first after the distance a finger moves before it drags. */
        val SHORT_OF_LINE = 50.dp
        val PAST_LINE = 50.dp
    }
}
