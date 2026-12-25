package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.ui.file.ExternalFileResult
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerFocusState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the conversation's route says when slow mode holds something back ([ChatEffect.SlowModeWait]). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatSlowModeSnackbarTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val effects = Channel<ChatEffect>(Channel.BUFFERED)

    private fun show(effect: ChatEffect) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val snackbarHostState = remember { SnackbarHostState() }
                ChatEffects(
                    effects = remember { effects.receiveAsFlow() },
                    snackbarHostState = snackbarHostState,
                    onOpenMedia = {},
                    openFile = { _, _, _ -> ExternalFileResult.Started },
                    copyText = {},
                    composerFocus = ComposerFocusState(),
                    openUri = { true },
                )
                SnackbarHost(snackbarHostState)
            }
        }
        effects.trySend(effect)
        composeRule.waitForIdle()
    }

    private fun says(
        effect: ChatEffect,
        text: String,
    ) {
        show(effect)

        composeRule.onNodeWithText(text).assertExists()
    }

    @Test
    fun `it says the time between messages and how long is left`() =
        says(
            ChatEffect.SlowModeWait(delaySeconds = 900, leftSeconds = 720),
            "Slow mode is on: 15 minutes between messages. You can send again in 12 minutes.",
        )

    @Test
    fun `a started minute of the time left counts as a whole one`() =
        says(
            ChatEffect.SlowModeWait(delaySeconds = 900, leftSeconds = 750),
            "Slow mode is on: 15 minutes between messages. You can send again in 13 minutes.",
        )

    @Test
    fun `a delay of one minute reads as one minute, with the seconds left`() =
        says(
            ChatEffect.SlowModeWait(delaySeconds = 60, leftSeconds = 42),
            "Slow mode is on: 1 minute between messages. You can send again in 42 seconds.",
        )

    @Test
    fun `a delay of one hour reads as one hour`() =
        says(
            ChatEffect.SlowModeWait(delaySeconds = 3_600, leftSeconds = 720),
            "Slow mode is on: 1 hour between messages. You can send again in 12 minutes.",
        )

    @Test
    fun `while the own message is being sent, it says only the time between messages`() {
        says(ChatEffect.SlowModeWait(delaySeconds = 900), "Slow mode is on: 15 minutes between messages.")

        composeRule.onNodeWithText("You can send again", substring = true).assertDoesNotExist()
    }

    @Test
    fun `while the own message is being sent, a delay of one minute reads as one minute`() =
        says(ChatEffect.SlowModeWait(delaySeconds = 60), "Slow mode is on: 1 minute between messages.")

    @Test
    fun `while the own message is being sent, a delay of one hour reads as one hour`() =
        says(ChatEffect.SlowModeWait(delaySeconds = 3_600), "Slow mode is on: 1 hour between messages.")
}
