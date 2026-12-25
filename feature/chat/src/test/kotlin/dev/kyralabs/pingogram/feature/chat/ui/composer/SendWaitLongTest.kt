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

/** The round button's time while ten minutes or more of a slow mode's wait remain. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SendWaitLongTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val time = TestTimeSource()
    private var composer by mutableStateOf<ComposerUiState>(ComposerUiState.Available(canSchedule = true))
    private var wait by mutableStateOf<SendWait?>(null)
    private val text = ComposerText(FormattedText("", persistentListOf()))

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
                    onVoiceEvent = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** Moves the deadline's clock and Compose's by [duration]. */
    private fun pass(duration: Duration) {
        time += duration
        composeRule.mainClock.advanceTimeBy(duration.inWholeMilliseconds)
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun button() = composeRule.onNodeWithTag(SEND_WAIT_BUTTON_TEST_TAG)

    private fun time(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)

    private fun waiting(seconds: Int) {
        wait = SendWait(time.markNow() + seconds.seconds, HOUR)
        setComposer()
    }

    @Test
    fun `a long wait shows whole minutes, rounded up`() {
        waiting(QUARTER - 30)

        time("15m").assertIsDisplayed()
    }

    @Test
    fun `an hour's wait shows the hour`() {
        waiting(HOUR)

        time("1h").assertIsDisplayed()
    }

    @Test
    fun `the text changes from ten minutes to minutes and seconds as the tenth minute starts`() {
        waiting(TEN_MINUTES)
        time("10m").assertIsDisplayed()

        pass(1.seconds)

        time("9:59").assertIsDisplayed()
        time("10m").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de-$COMPACT")
    fun `a language whose short form does not fit the ring shows the clock, and the time once it fits`() {
        waiting(TEN_MINUTES)
        time("10 Min.").assertDoesNotExist()
        button().assertExists()

        pass(1.seconds)

        time("9:59").assertIsDisplayed()
    }

    private companion object {
        const val TEN_MINUTES = 600
        const val QUARTER = 900
        const val HOUR = 3_600
    }
}
