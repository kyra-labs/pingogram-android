package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardContent
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardSheet
import dev.kyralabs.pingogram.feature.chat.ui.preview.ForwardPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The forward sheet's options for sending copies: under the title before any chat is picked, each a check box for
 * screen readers that says whether it is on and sends its change; "Hide captions" only where the messages have
 * captions, and neither where they cannot go as copies.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ForwardSheetTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()

    private fun setSheet(sheet: ForwardSheet) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Column {
                    ForwardContent(
                        sheet = sheet,
                        query = remember { TextFieldState() },
                        comment = remember { ComposerText() },
                        onEvent = { events += it },
                        onSend = {},
                        onLink = {},
                    )
                }
            }
        }
    }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun option(id: Int) =
        composeRule.onNode(
            hasText(string(id)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox),
        )

    @Test
    fun `hiding the sender's name and the captions shows before a chat is picked`() {
        setSheet(ForwardPreviewData.sheet)

        option(R.string.forward_hide_sender).assertIsDisplayed().assertIsNotSelected()
        option(R.string.forward_hide_captions).assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithText(string(R.string.forward_comment)).assertDoesNotExist()
    }

    @Test
    fun `a tap on an option sends its change`() {
        setSheet(ForwardPreviewData.sheet)

        option(R.string.forward_hide_sender).performClick()
        option(R.string.forward_hide_captions).performClick()

        assertEquals(
            listOf(ForwardEvent.SetHideSenderName(true), ForwardEvent.SetHideCaptions(true)),
            events.filter { it is ForwardEvent.SetHideSenderName || it is ForwardEvent.SetHideCaptions },
        )
    }

    @Test
    fun `an option that is on shows as selected, and a tap turns it off`() {
        setSheet(ForwardPreviewData.withSelection)

        option(R.string.forward_hide_sender).assertIsSelected().performClick()

        assertEquals(
            listOf(ForwardEvent.SetHideSenderName(false)),
            events.filterIsInstance<ForwardEvent.SetHideSenderName>(),
        )
    }

    @Test
    fun `messages without captions offer only hiding the sender's name`() {
        setSheet(ForwardPreviewData.album)

        option(R.string.forward_hide_sender).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.forward_hide_captions)).assertDoesNotExist()
    }

    @Test
    fun `messages that cannot go as copies offer neither`() {
        setSheet(ForwardPreviewData.sheet.copy(canHideSenderName = false))

        composeRule.onNodeWithText(string(R.string.forward_hide_sender)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.forward_hide_captions)).assertDoesNotExist()
    }

    @Test
    fun `every control has a name and a touch target`() {
        setSheet(ForwardPreviewData.withSelection)

        composeRule.assertAccessible()
    }
}
