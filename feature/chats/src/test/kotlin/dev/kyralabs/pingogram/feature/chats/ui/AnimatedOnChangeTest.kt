package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [AnimatedOnChange] composes a transition only once its value changed: the chat list's rows animate a change
 * without paying for a transition while nothing changed, or as they are composed while the list scrolls
 * (`docs/PERFORMANCE.md` §4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AnimatedOnChangeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var value by mutableIntStateOf(1)

    private fun show(key: (Int) -> Any? = { it }) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme {
                AnimatedOnChange(
                    target = value,
                    key = key,
                    animated = { transition ->
                        transition.AnimatedContent(Modifier.testTag(ANIMATED)) { Text("count $it") }
                    },
                ) { Text("count $it", Modifier.testTag(STILL)) }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** Sets the value and lets one frame recompose with it. */
    private fun change(to: Int) {
        value = to
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `at first it is the plain content, with no transition`() {
        show()

        composeRule.onNodeWithTag(STILL).assertExists()
        composeRule.onNodeWithTag(ANIMATED).assertDoesNotExist()
    }

    @Test
    fun `a change runs the transition, which stays to show the next changes`() {
        show()

        change(2)
        composeRule.onNodeWithTag(ANIMATED).assertExists()
        composeRule.onNodeWithTag(STILL).assertDoesNotExist()

        composeRule.mainClock.advanceTimeBy(SETTLED_MS)
        change(3)
        composeRule.mainClock.advanceTimeBy(SETTLED_MS)
        composeRule.onNodeWithTag(ANIMATED).assertExists()
        composeRule.onNodeWithText("count 3").assertExists()
        composeRule.onNodeWithText("count 2").assertDoesNotExist()
    }

    @Test
    fun `a change its key does not tell apart shows the new value at once`() {
        show(key = { it > 0 })

        change(5)

        composeRule.onNodeWithTag(ANIMATED).assertDoesNotExist()
        composeRule.onNodeWithText("count 5").assertExists()
    }

    private companion object {
        const val STILL = "still"
        const val ANIMATED = "animated"

        /** Longer than any of the motion scheme's springs takes to settle. */
        const val SETTLED_MS = 2_000L
    }
}
