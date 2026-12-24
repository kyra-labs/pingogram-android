package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.MESSAGE_LIST_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The messages as a reply starts and is closed (`docs/DESIGN_SYSTEM.md` §6 Composer): the bar grows and shrinks with
 * the reply's strip on a spring, and the list follows its top in the same frame, so no message jumps.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerStripMotionTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(ChatPreviewData.privateChat)

    /** Where the bar's top and a message's bottom are in a frame, in pixels. */
    private data class Frame(
        val bar: Float,
        val message: Float,
    )

    @Test
    fun `the newest message stays as far from the bar in every frame of a reply starting and closing`() {
        setScreen()

        assertFollowsTheBar(NEWEST)
    }

    @Test
    @Config(qualifiers = SHORT_WINDOW)
    fun `an older message scrolled to follows the bar too`() {
        setScreen()
        val before = frame(OLDER)
        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput { swipeDown(centerY, centerY + SCROLL) }
        composeRule.waitForIdle()
        assertTrue("it scrolled", frame(OLDER).message > before.message)

        assertFollowsTheBar(OLDER)
    }

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state = state, onEvent = {}, onBack = {}, composerText = remember { ComposerText() })
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertFollowsTheBar(message: String) {
        composeRule.mainClock.autoAdvance = false
        val rest = frame(message)
        val starting = framesAfter(message) { state = ChatPreviewData.replying }
        val closing = framesAfter(message) { state = ChatPreviewData.privateChat }

        val gap = rest.bar - rest.message
        (starting + closing).forEach { assertEquals("$it", gap, it.bar - it.message, 0f) }
        val way = rest.bar - starting.last().bar
        assertTrue("the bar grows by $way", way > 0)
        val steps = (listOf(rest) + starting + closing).zipWithNext { from, to -> abs(to.bar - from.bar) }
        assertTrue("no frame moves far: $steps", steps.max() < way / MIN_FRAMES)
        assertEquals(rest, closing.last())
    }

    private fun framesAfter(
        message: String,
        change: () -> Unit,
    ): List<Frame> {
        composeRule.runOnUiThread(change)
        return List(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            frame(message)
        }
    }

    private fun frame(message: String) =
        Frame(
            bar =
                composeRule
                    .onNodeWithTag(COMPOSER_BAR_TEST_TAG)
                    .fetchSemanticsNode()
                    .positionInRoot.y,
            message =
                composeRule
                    .onNodeWithText(message, useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .run { positionInRoot.y + size.height },
        )

    private companion object {
        const val NEWEST = "See you there!"
        const val OLDER = "This one didn't go through"

        /** Shorter than the messages, so they scroll. */
        const val SHORT_WINDOW = "w411dp-h560dp-xxhdpi"

        /** Far enough to scroll, not so far that [OLDER] leaves the window (pixels). */
        const val SCROLL = 200f
        const val FRAMES = 60

        /** The bar's way up or down takes more frames than this. */
        const val MIN_FRAMES = 5
    }
}
