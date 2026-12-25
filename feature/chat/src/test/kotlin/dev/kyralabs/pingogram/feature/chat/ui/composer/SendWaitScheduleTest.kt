package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** Scheduling a written text from the composer's round button while a slow mode makes the user wait. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SendWaitScheduleTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<VoiceEvent>()

    /** The bar while 20 of 30 seconds are left, with [written] in the field. */
    private fun setComposer(
        written: String = "See you at eight",
        canSchedule: Boolean = true,
    ) {
        val text = ComposerText(FormattedText(written, persistentListOf()))
        val wait = SendWait(TestTimeSource().markNow() + 20.seconds, 30)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatBottomBar(
                    composer = ComposerUiState.Available(canSchedule = canSchedule, canSuggestPost = true),
                    text = text,
                    onSend = {},
                    onFocusChanged = {},
                    recordMode = RecordModeUiState(wait = wait),
                    onVoiceEvent = { events += it },
                )
            }
        }
        settle()
    }

    private fun settle() {
        composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun button() = composeRule.onNodeWithTag(SEND_WAIT_BUTTON_TEST_TAG)

    private fun shown(id: Int) = composeRule.onNodeWithText(string(id))

    private fun longPress() {
        button().performTouchInput { longClick() }
        settle()
    }

    private fun actions() =
        button()
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            .orEmpty()

    private fun assertDialogOpen() = shown(R.string.composer_schedule_next).assertIsDisplayed()

    @Test
    fun `a long press offers to schedule the written text, and nothing else`() {
        setComposer()

        longPress()

        shown(R.string.composer_schedule).assertIsDisplayed()
        shown(R.string.composer_send_silently).assertDoesNotExist()
        shown(R.string.composer_send_with_sound).assertDoesNotExist()
        shown(R.string.composer_suggest_post).assertDoesNotExist()
        assertEquals(emptyList<VoiceEvent>(), events)
    }

    @Test
    fun `the menu's item opens the schedule dialog`() {
        setComposer()
        longPress()

        shown(R.string.composer_schedule).performClick()
        settle()

        assertDialogOpen()
        assertEquals(emptyList<VoiceEvent>(), events)
    }

    @Test
    fun `the open menu is accessible`() {
        setComposer()

        longPress()

        composeRule.assertAccessible()
    }

    @Test
    fun `with nothing written a long press opens nothing and there is no action`() {
        setComposer(written = "")

        assertEquals(emptyList<String>(), actions().map { it.label })
        longPress()

        shown(R.string.composer_schedule).assertDoesNotExist()
    }

    @Test
    fun `where scheduling is not allowed a long press opens nothing and there is no action`() {
        setComposer(canSchedule = false)

        assertEquals(emptyList<String>(), actions().map { it.label })
        longPress()

        shown(R.string.composer_schedule).assertDoesNotExist()
    }

    @Test
    fun `screen readers get scheduling as the button's one action, which opens the dialog`() {
        setComposer()

        val action = actions().single()
        assertEquals(string(R.string.composer_schedule), action.label)
        composeRule.runOnUiThread { action.action() }
        settle()

        assertDialogOpen()
        assertEquals(emptyList<VoiceEvent>(), events)
    }

    @Test
    fun `a tap with a written text still only explains`() {
        setComposer()

        button().performClick()
        settle()

        assertEquals(listOf<VoiceEvent>(VoiceEvent.ExplainWait), events)
        shown(R.string.composer_schedule).assertDoesNotExist()
    }

    private companion object {
        const val SETTLE_MILLIS = 2_000L
    }
}
