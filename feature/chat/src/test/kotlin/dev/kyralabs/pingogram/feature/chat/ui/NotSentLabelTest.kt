package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.kyralabs.pingogram.core.ui.text.durationText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * The label under a message that failed to send ([NotSentLabel]): "Not sent · Tap to retry" is a button with a 48 dp
 * touch target that takes no more room than the label, and sends the message again; "Not sent" alone is no button, and
 * neither is the countdown while Telegram refuses a retry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class NotSentLabelTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var retries = 0
    private val time = TestTimeSource()

    @Test
    fun `tapping the label sends the message again`() {
        setLabel(canRetry = true)

        composeRule.onNodeWithText(string(R.string.chat_not_sent_retry)).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun `the label is a 48 dp touch target and a button, and takes no more room than its look`() {
        setLabel(canRetry = true)

        composeRule
            .onNodeWithText(string(R.string.chat_not_sent_retry))
            .assertTouchHeightIsEqualTo(MIN_TOUCH_TARGET)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val height = composeRule.onNodeWithTag(LABEL).getUnclippedBoundsInRoot().height
        assertTrue("$height", height <= LABEL_HEIGHT)
    }

    @Test
    fun `a message that cannot be sent again says only that it was not sent`() {
        setLabel(canRetry = false)

        composeRule.onNodeWithText(string(R.string.chat_not_sent)).assertHasNoClickAction()
    }

    @Test
    fun `a message slow mode refused for not coming alone says so and is no button`() {
        setLabel(canRetry = false, bySlowMode = true)

        composeRule
            .onNodeWithText("Not sent · Slow mode allows one message at a time")
            .assertHasNoClickAction()
            .performClick()

        assertEquals(0, retries)
    }

    @Test
    fun `a message slow mode refused that can be sent again still offers the retry`() {
        setLabel(canRetry = true, bySlowMode = true)

        composeRule
            .onNodeWithText("Not sent · Tap to retry")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()

        assertEquals(1, retries)
    }

    @Test
    fun `while waiting the label shows the time left and is no button`() {
        setWaitingLabel(45.seconds)

        composeRule.onNodeWithText(waiting(45)).assertHasNoClickAction().performClick()

        assertEquals(0, retries)
    }

    @Test
    fun `the time left counts down`() {
        setWaitingLabel(45.seconds)

        pass(15.seconds)

        composeRule.onNodeWithText(waiting(30)).assertExists()
    }

    @Test
    fun `a wait over a minute is shown in minutes`() {
        setWaitingLabel(90.seconds)

        assertEquals("2 minutes", durationText(resources(), 90))
        composeRule.onNodeWithText(waiting(90)).assertExists()
    }

    @Test
    fun `once the wait is over the label is a button that sends the message again`() {
        setWaitingLabel(45.seconds)

        pass(45.seconds)
        composeRule.onNodeWithText(string(R.string.chat_not_sent_retry)).assertHasClickAction().performClick()

        assertEquals(1, retries)
    }

    @Test
    fun `a message that cannot be sent again never counts down`() {
        val mark = CountingMark(time.markNow() + 45.seconds)
        setLabel(canRetry = false, wait = ResendWait(mark), autoAdvance = false)

        pass(5.seconds)

        composeRule.onNodeWithText(string(R.string.chat_not_sent)).assertHasNoClickAction()
        assertEquals(0, mark.reads)
    }

    @Test
    fun `nothing counts once the label has left the screen`() {
        val mark = CountingMark(time.markNow() + 45.seconds)
        var shown by mutableStateOf(true)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                if (shown) NotSentLabel(canRetry = true, wait = ResendWait(mark), onRetry = {})
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        val first = mark.reads
        pass(2.seconds)
        assertTrue("it counts while shown", mark.reads > first)

        composeRule.runOnUiThread { shown = false }
        // Long enough for the label to be gone and whatever it had running to have stopped.
        pass(2.seconds)
        composeRule.onNodeWithText(string(R.string.chat_not_sent), substring = true).assertDoesNotExist()
        val left = mark.reads
        pass(10.seconds)

        assertEquals(left, mark.reads)
    }

    private fun setWaitingLabel(wait: Duration) =
        setLabel(canRetry = true, wait = ResendWait(time.markNow() + wait), autoAdvance = false)

    /** Moves the deadline's clock and Compose's by [duration], then draws what changed. */
    private fun pass(duration: Duration) {
        time += duration
        composeRule.mainClock.advanceTimeBy(duration.inWholeMilliseconds)
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun waiting(seconds: Long): String =
        resources().getString(R.string.chat_not_sent_wait, durationText(resources(), seconds))

    private fun resources() = RuntimeEnvironment.getApplication().resources

    private fun setLabel(
        canRetry: Boolean,
        wait: ResendWait? = null,
        autoAdvance: Boolean = true,
        bySlowMode: Boolean = false,
    ) {
        composeRule.mainClock.autoAdvance = autoAdvance
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                // Room around the label, where its touch target reaches past it.
                Box(Modifier.padding(MIN_TOUCH_TARGET)) {
                    Box(Modifier.testTag(LABEL)) {
                        NotSentLabel(canRetry, wait, onRetry = { retries++ }, bySlowMode = bySlowMode)
                    }
                }
            }
        }
        if (autoAdvance) composeRule.waitForIdle() else composeRule.mainClock.advanceTimeByFrame()
    }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    /** [mark], counting how often anything asks it for the time. */
    private class CountingMark(
        private val mark: ComparableTimeMark,
    ) : ComparableTimeMark by mark {
        var reads = 0

        override fun elapsedNow(): Duration {
            reads++
            return mark.elapsedNow()
        }
    }

    private companion object {
        const val LABEL = "label"

        /** Material's minimum touch target. */
        val MIN_TOUCH_TARGET = 48.dp

        /** A line of `labelMedium` (16 sp) and the label's padding above and below it, at 100% font. */
        val LABEL_HEIGHT = 24.dp
    }
}
