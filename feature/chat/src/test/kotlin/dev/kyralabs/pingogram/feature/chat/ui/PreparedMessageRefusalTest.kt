package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.bots.PreparedMessageBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.bots.PreparedMessageContent
import dev.kyralabs.pingogram.feature.chat.ui.bots.PreparedMessageSheet
import dev.kyralabs.pingogram.feature.chat.ui.preview.PreparedMessagePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The prepared message sheet when Send was refused: why it sent nothing shows above Send. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PreparedMessageRefusalTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun send() = composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.share_send))

    private fun refusal() = composeRule.onNodeWithText(REFUSAL)

    @Test
    fun `the refusal shows above Send`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Column {
                    PreparedMessageContent(
                        sheet = PreparedMessagePreviewData.article.copy(refusal = UiText.Plain(REFUSAL)),
                        query = remember { TextFieldState() },
                        onEvent = {},
                        onSend = {},
                    )
                }
            }
        }

        refusal().assertIsDisplayed()
        send().assertIsDisplayed()
        assertTrue(refusal().fetchSemanticsNode().boundsInRoot.bottom <= send().fetchSemanticsNode().boundsInRoot.top)
        composeRule.assertAccessible()
    }

    @Test
    fun `a refused Send leaves the sheet up with the reason on it`() {
        var sheet by mutableStateOf<PreparedMessageSheet>(PreparedMessagePreviewData.article)
        val events = mutableListOf<ShareEvent>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PreparedMessageBottomSheet(sheet) { event ->
                    events += event
                    if (event == ShareEvent.CheckSend) {
                        sheet = sheet.copy(refusal = UiText.Plain(REFUSAL), sendAnswers = sheet.sendAnswers + 1)
                    }
                }
            }
        }

        send().performClick()
        composeRule.waitForIdle()

        refusal().assertIsDisplayed()
        send().assertIsDisplayed()
        assertTrue(ShareEvent.Send !in events)
    }

    @Test
    fun `a Send the chat lets through hides the sheet and then sends`() {
        var sheet by mutableStateOf<PreparedMessageSheet>(PreparedMessagePreviewData.article)
        val events = mutableListOf<ShareEvent>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PreparedMessageBottomSheet(sheet) { event ->
                    events += event
                    if (event == ShareEvent.CheckSend) sheet = sheet.copy(isCleared = true, sendAnswers = 1)
                }
            }
        }

        send().performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(ShareEvent.CheckSend, ShareEvent.Send),
            events.filter {
                it == ShareEvent.CheckSend ||
                    it == ShareEvent.Send
            },
        )
    }

    private companion object {
        const val REFUSAL = "Slow mode is on in Group"
    }
}
