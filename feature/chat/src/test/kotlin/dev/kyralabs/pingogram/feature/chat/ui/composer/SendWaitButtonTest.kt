package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.SendWait
import dev.kyralabs.pingogram.feature.chat.ui.VoiceEvent
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordModeUiState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** The composer's round button while a slow mode makes the user wait: what it shows, says and does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SendWaitButtonTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val time = TestTimeSource()
    private var composer by mutableStateOf<ComposerUiState>(ComposerUiState.Available(canSchedule = true))
    private var wait by mutableStateOf<SendWait?>(null)
    private val events = mutableListOf<VoiceEvent>()
    private val text = ComposerText(FormattedText("", persistentListOf()))

    private fun counting() = SendWait(time.markNow() + 20.seconds, 30)

    /** The bar, its first frame drawn, Compose's clock moved by nothing else. */
    private fun setComposer() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatBottomBar(
                    composer = composer,
                    text = text,
                    onSend = {},
                    onFocusChanged = {},
                    recordMode = RecordModeUiState(wait = wait),
                    onVoiceEvent = { events += it },
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** Lets the morph between the round buttons finish. */
    private fun settle() {
        composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** Moves the deadline's clock and Compose's by [duration]. */
    private fun pass(duration: Duration) {
        time += duration
        composeRule.mainClock.advanceTimeBy(duration.inWholeMilliseconds)
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun string(
        id: Int,
        vararg args: Any,
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun button() = composeRule.onNodeWithTag(SEND_WAIT_BUTTON_TEST_TAG)

    private fun time(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)

    private fun described(id: Int) = composeRule.onNodeWithContentDescription(string(id))

    private fun heard(): String =
        button()
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .single()

    private fun fieldWidth(): Int =
        composeRule
            .onNode(hasSetTextAction())
            .fetchSemanticsNode()
            .size.width

    @Test
    fun `it shows the time left as minutes and seconds, a second less each second`() {
        wait = counting()
        setComposer()

        time("0:20").assertExists()

        pass(1.seconds)

        time("0:19").assertExists()
        time("0:20").assertDoesNotExist()
    }

    @Test
    fun `screen readers hear the time left in 15 second steps, politely`() {
        wait = counting()
        setComposer()

        assertEquals("Slow mode, you can send again in 30 seconds", heard())
        assertEquals(LiveRegionMode.Polite, button().fetchSemanticsNode().config[SemanticsProperties.LiveRegion])

        repeat(6) { pass(1.seconds) }

        assertEquals("Slow mode, you can send again in 15 seconds", heard())
    }

    @Test
    fun `a time that does not fit the ring at 200 percent font gives way to the clock`() {
        RuntimeEnvironment.setFontScale(FONT_SCALE_200)
        wait = SendWait(time.markNow() + LONG_WAIT.seconds, LONG_WAIT)
        setComposer()

        button().assertExists()
        composeRule.onNodeWithText(":", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the same wait shows its time at the default font`() {
        wait = SendWait(time.markNow() + LONG_WAIT.seconds, LONG_WAIT)
        setComposer()

        time("5:00").assertIsDisplayed()
    }

    @Test
    fun `a tap asks for the explanation`() {
        wait = counting()
        setComposer()

        button().performClick()
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(listOf<VoiceEvent>(VoiceEvent.ExplainWait), events)
    }

    @Test
    fun `it is accessible`() {
        wait = counting()
        setComposer()

        composeRule.assertAccessible()
    }

    @Test
    fun `while the own message is being sent, it says so and shows no time`() {
        wait = SendWait(null, 30)
        setComposer()

        assertEquals(string(R.string.composer_slow_mode_sending), heard())
        composeRule.onNodeWithText(":", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `it takes the record and send buttons' place, also with text typed`() {
        wait = counting()
        setComposer()

        button().assertExists()
        described(R.string.voice_record).assertDoesNotExist()
        composeRule.runOnIdle { text.state.edit { replace(0, length, "Hi") } }
        settle()

        button().assertExists()
        described(R.string.composer_send).assertDoesNotExist()
        described(R.string.voice_record).assertDoesNotExist()
    }

    @Test
    fun `the record button comes back when the wait ends, the field as wide before, during and after`() {
        setComposer()
        described(R.string.voice_record).assertExists()
        val width = fieldWidth()

        val widths = mutableListOf<Int>()
        composeRule.runOnUiThread { wait = counting() }
        repeat(MORPH_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            widths += fieldWidth()
        }
        button().assertExists()
        composeRule.runOnUiThread { wait = null }
        repeat(MORPH_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            widths += fieldWidth()
        }
        settle()

        button().assertDoesNotExist()
        described(R.string.voice_record).assertExists()
        assertEquals(List(widths.size) { width }, widths)
        assertEquals(width, fieldWidth())
    }

    @Test
    fun `while editing, the save button shows instead`() {
        composer =
            ComposerUiState.Available(
                canSchedule = true,
                bar = ComposerBar.Edit(messageId = 6, preview = UiText.Plain("Old"), canBeEmpty = false),
            )
        text.state.edit { replace(0, length, "New") }
        wait = counting()
        setComposer()

        described(R.string.composer_edit_save).assertExists()
        button().assertDoesNotExist()
    }

    private companion object {
        const val SETTLE_MILLIS = 2_000L
        const val MORPH_FRAMES = 40
        const val LONG_WAIT = 300
    }
}
