package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A caption refused while the keyboard is composing a word (letters still to become one, underlined): the word stays
 * the keyboard's, and the caption goes below the text once it is finished, kept in the draft until then.
 */
@RunWith(RobolectricTestRunner::class)
class RefusedCaptionKeyboardTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val messages = FakeMessageRepository()
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val savedState = SavedStateHandle()
    private val composer =
        ChatComposer(
            chatId = 1,
            repository = messages,
            actions = FakeMessageActionRepository(),
            savedState = savedState,
            scope = scope,
            drafts = flowOf(ChatDraft(DraftContent.Text(plain("Caption")), 0, ReplyTarget(1))),
            messageOf = { null },
            onEffect = {},
            log = {},
            previews = ComposerLinkPreview(1, FakeLinkPreviewRepository(), scope, savedState, flowOf(true)),
        )

    @After
    fun leave() = scope.cancel()

    private fun plain(text: String) = FormattedText(text, persistentListOf())

    /** The field with "Good morning", [word] being composed after "Good", and the caption taken from it before. */
    private fun composing(word: String): Pair<InputConnection, SentCaption> {
        lateinit var view: View
        composeRule.setContent {
            view = LocalView.current
            BasicTextField(composer.text.state, inputTransformation = composer.text.inputTransformation)
        }
        val sent =
            composeRule.runOnUiThread {
                composer.start()
                checkNotNull(composer.takeText())
            }
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.waitForIdle()
        val keyboard =
            composeRule.runOnUiThread {
                checkNotNull(view.onCreateInputConnection(EditorInfo())).apply {
                    commitText("Good morning", 1)
                    setSelection(4, 4)
                    setComposingText(word, 1)
                }
            }
        composeRule.waitForIdle()
        assertEquals("Good$word morning", composer.text.content.text)
        assertNotNull(composer.text.state.composition)
        return keyboard to sent
    }

    @Test
    fun `it waits for the end of the word, in the draft meanwhile`() {
        val (keyboard, sent) = composing(" nih")
        val word = TextRange(4, 8)

        composeRule.runOnUiThread { assertEquals(CaptionPlace.BelowText, composer.restoreCaption(sent)) }
        composeRule.waitForIdle()
        assertEquals("Good nih morning", composer.text.content.text)
        assertEquals(word, composer.text.state.composition)
        assertEquals(TextRange(8), composer.text.state.selection)
        composeRule.runOnUiThread { composer.flush() }
        assertEquals(plain("Good nih morning\nCaption"), messages.drafts.last().second)

        composeRule.runOnUiThread { keyboard.setComposingText(" 你", 1) }
        composeRule.waitForIdle()
        assertEquals("Good 你 morning", composer.text.content.text)

        composeRule.runOnUiThread { keyboard.finishComposingText() }
        composeRule.waitForIdle()
        assertEquals("Good 你 morning\nCaption", composer.text.content.text)
        assertEquals(TextRange(6), composer.text.state.selection)
        assertNull(composer.text.state.composition)
    }

    @Test
    fun `it goes into the empty field once the text is sent in the middle of a word`() {
        val (_, sent) = composing(" nih")
        composeRule.runOnUiThread {
            composer.restoreCaption(sent)
            composer.send(SendOptions())
        }
        composeRule.waitForIdle()

        assertEquals("Caption", composer.text.content.text)
    }

    @Test
    fun `an edit begun in the middle of a word gives both back`() {
        val (_, sent) = composing(" nih")
        val edited = message(2, isOutgoing = true)
        composeRule.runOnUiThread {
            composer.restoreCaption(sent)
            composer.edit(edited, replace = null)
        }
        composeRule.waitForIdle()
        assertEquals(edited.editableText, composer.text.content)

        composeRule.runOnUiThread { composer.cancelEdit() }
        assertEquals("Good nih morning\nCaption", composer.text.content.text)
    }
}
