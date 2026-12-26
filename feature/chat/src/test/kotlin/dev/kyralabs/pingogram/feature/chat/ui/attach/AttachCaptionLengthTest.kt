package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.content.PreviewImages
import dev.kyralabs.pingogram.feature.chat.ui.preview.AttachPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A caption longer than Telegram takes (`REQUIREMENTS.md` FR-C5): sending waits, and the line above the caption says by
 * how many characters, after an edit that could not be applied; screen readers announce it once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AttachCaptionLengthTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val caption = ComposerText().apply { lengthMax = 10 }
    private val preview = mutableStateOf(AttachPreviewData.gif)
    private val sent = mutableListOf<SendOptions>()

    private val send get() = composeRule.onNodeWithContentDescription("Send")
    private val announcements
        get() =
            composeRule.onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion),
                useUnmergedTree = true,
            )

    private fun setSheet() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages {
                        AttachPreviewSheet(preview.value, caption, onEvent = {}, onSend = { sent += it })
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun write(text: String) {
        caption.setContent(FormattedText(text, persistentListOf()))
        composeRule.waitForIdle()
    }

    @Test
    fun `it holds the send button and says by how many characters, until it fits`() {
        setSheet()
        write("The lake at night")

        composeRule.onNodeWithText("The caption is 7 characters too long.").assertIsDisplayed()
        send.assertIsNotEnabled()

        write("The lake at")
        composeRule.onNodeWithText("The caption is 1 character too long.").assertIsDisplayed()
        send.assertIsNotEnabled()

        write("The lake  ")
        composeRule.onNodeWithText("too long", substring = true).assertDoesNotExist()
        send.assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(SendOptions()), sent)
        assertEquals("The lake  ", caption.content.text)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `Enter on a hardware keyboard doesn't send it, and cuts nothing`() {
        setSheet()
        write("The lake at night")

        composeRule.onNode(hasSetTextAction()).performClick().performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()

        assertEquals(emptyList<SendOptions>(), sent)
        assertEquals("The lake at night", caption.content.text)
        composeRule.onNodeWithText("The caption is 7 characters too long.").assertIsDisplayed()
    }

    @Test
    fun `screen readers hear once that it is too long, and find the number in the line`() {
        setSheet()
        write("The lake at")

        val announced =
            announcements
                .assertCountEquals(1)
                .fetchSemanticsNodes()
                .single()
                .id
        composeRule.onNodeWithContentDescription("The caption is too long to send.").assertExists()
        write("The lake at night")

        composeRule.onNodeWithText("The caption is 7 characters too long.").assertExists()
        assertEquals(
            announced,
            announcements
                .assertCountEquals(1)
                .fetchSemanticsNodes()
                .single()
                .id,
        )
        composeRule.onNodeWithContentDescription("The caption is too long to send.").assertExists()
        composeRule.assertAccessible()
    }

    @Test
    fun `screen readers are offered no other way to send while it is too long`() {
        setSheet()
        write("The lake at night")
        assertEquals(emptyList<String>(), waysToSend())

        write("The lake")
        assertEquals(listOf("Send without sound"), waysToSend().take(1))
    }

    /** The send button's custom actions. */
    private fun waysToSend(): List<String> =
        send
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            .orEmpty()
            .map { it.label }

    @Test
    fun `an edit that could not be applied is said first`() {
        preview.value = AttachPreviewData.editFailed
        setSheet()
        write("The lake at night")

        composeRule.onNodeWithText("Couldn't apply your edits.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("too long", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("too long", substring = true).assertDoesNotExist()

        preview.value = AttachPreviewData.gif
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Couldn't apply your edits.", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("The caption is 7 characters too long.").assertIsDisplayed()
        send.assertIsNotEnabled()
    }

    @Test
    fun `a replacement has no caption of its own to wait for`() {
        preview.value = AttachPreviewData.replacement
        setSheet()
        write("The lake at night")

        composeRule.onNodeWithText("too long", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Replace").assertIsEnabled()
    }
}
