package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.durationText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * What screen readers get from a bubble whose failed message must wait before it is sent again: the time left in its
 * description and no action to send it until then.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ResendWaitScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val time = TestTimeSource()
    private val resources get() = RuntimeEnvironment.getApplication().resources

    @Test
    fun `a description says the time left while there is some, else only not sent`() {
        val bubble = failedBubble()
        val waits = resources.getString(R.string.chat_status_failed_wait, durationText(resources, 45))
        val plain = resources.getString(R.string.chat_status_failed)

        assertTrue(bubbleDescription(resources, bubble, resendSeconds = 45).endsWith(waits))
        val over = bubbleDescription(resources, bubble, resendSeconds = 0)
        assertTrue(over, over.endsWith(plain))
        assertFalse(over, over.contains(waits))
    }

    @Test
    fun `a description says slow mode takes one message at a time where it cannot be sent again`() {
        val bubble = failedBubble().copy(isRefusedBySlowMode = true, canResend = false)

        val description = bubbleDescription(resources, bubble, resendSeconds = 0)

        assertTrue(description, description.endsWith("not sent, slow mode allows one message at a time"))
    }

    @Test
    fun `a description of a slow mode refusal that can be sent again says only not sent`() {
        val bubble = failedBubble().copy(isRefusedBySlowMode = true, canResend = true)

        val description = bubbleDescription(resources, bubble, resendSeconds = 0)

        assertTrue(description, description.endsWith("not sent"))
        assertFalse(description, description.contains("slow mode"))
    }

    @Test
    fun `the row's description and actions follow the wait`() {
        val state = waitingChat(44.seconds)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state = state, onEvent = {}, onBack = {})
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        assertRow(seconds = 45, offersResend = false)
        pass(13.seconds)
        assertRow(seconds = 45, offersResend = false)
        pass(1.seconds)
        assertRow(seconds = 30, offersResend = false)
        pass(30.seconds)
        assertRow(seconds = 0, offersResend = true)
    }

    private fun assertRow(
        seconds: Long,
        offersResend: Boolean,
    ) {
        val config =
            composeRule
                .onNodeWithContentDescription(FAILED, substring = true)
                .fetchSemanticsNode()
                .config
        val description = config[SemanticsProperties.ContentDescription].single()
        val status =
            if (seconds > 0) {
                resources.getString(R.string.chat_status_failed_wait, durationText(resources, seconds))
            } else {
                resources.getString(R.string.chat_status_failed)
            }
        assertTrue(description, description.endsWith(status))
        val resend = resources.getString(R.string.message_action_resend)
        val labels = config[SemanticsActions.CustomActions].map { it.label }
        assertTrue("$labels", (resend in labels) == offersResend)
    }

    /** Moves the deadline's clock and Compose's by [duration], then draws what changed. */
    private fun pass(duration: Duration) {
        time += duration
        composeRule.mainClock.advanceTimeBy(duration.inWholeMilliseconds)
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun failedBubble() =
        (ChatPreviewData.privateChat.content as ChatContent.Content)
            .items
            .filterIsInstance<ChatItem.Bubble>()
            .single { it.status == OutgoingStatus.Failed }
            .copy(sender = UiText.Plain("You"))

    private fun waitingChat(wait: Duration): ChatUiState {
        val content = ChatPreviewData.privateChat.content as ChatContent.Content
        val items =
            content.items.map { item ->
                if (item is ChatItem.Bubble && item.status == OutgoingStatus.Failed) {
                    item.copy(resendWait = ResendWait(time.markNow() + wait))
                } else {
                    item
                }
            }
        return ChatPreviewData.privateChat.copy(content = content.copy(items = items.toImmutableList()))
    }

    private companion object {
        /** The message that failed to send in [ChatPreviewData.privateChat], as screen readers hear it. */
        const val FAILED = "You, 9:40 AM: This one didn't go through"
    }
}
