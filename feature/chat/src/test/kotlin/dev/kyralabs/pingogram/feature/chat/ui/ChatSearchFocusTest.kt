package dev.kyralabs.pingogram.feature.chat.ui

import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerFocusState
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatSearchPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchUiState
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Where the focus goes as the search in the conversation opens and closes: a screen reader follows it. The keyboard is
 * open while a field's input session runs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatSearchFocusTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val composerFocus = ComposerFocusState()
    private var search by mutableStateOf<ChatSearchUiState?>(null)
    private var keyboards by mutableIntStateOf(0)

    /** The one field on screen: the search's, or the message's. */
    private val field get() = composeRule.onNode(hasSetTextAction())

    @Test
    fun `with a screen reader the focus goes to the search field, and back to the message as search closes`() {
        turnScreenReaderOn()
        setScreen()
        field.assertIsNotFocused()

        search(open = true)
        field.assertIsFocused()
        assertEquals(1, keyboards)

        search(open = false)
        field.assertIsFocused()
        assertEquals("the keyboard stays closed", 0, keyboards)

        field.performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("the screen reader's tap opens it", 1, keyboards)
    }

    @Test
    fun `a finger's tap opens the keyboard after the focus came back without it`() {
        turnScreenReaderOn()
        setScreen()
        search(open = true)
        search(open = false)
        assertEquals(0, keyboards)

        field.performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(1, keyboards)
    }

    @Test
    fun `without a screen reader the message field doesn't take the focus as search closes`() {
        setScreen()

        search(open = true)
        search(open = false)

        field.assertIsNotFocused()
        assertEquals(0, keyboards)
    }

    @Test
    fun `a reply begun before the search doesn't open the keyboard again as it closes`() {
        setScreen()
        composeRule.runOnUiThread { composerFocus.request() }
        composeRule.waitForIdle()
        field.assertIsFocused()

        search(open = true)
        search(open = false)

        field.assertIsNotFocused()
        assertEquals(0, keyboards)
    }

    private fun search(open: Boolean) {
        composeRule.runOnUiThread { search = ChatSearchPreviewData.found.takeIf { open } }
        composeRule.waitForIdle()
    }

    private fun turnScreenReaderOn() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    private fun setScreen() {
        val counting = CountingKeyboards()
        val query = TextFieldState()
        composeRule.setContent {
            InterceptPlatformTextInput(counting) {
                PingogramTheme(dynamicColor = false) {
                    ChatScreen(
                        state = ChatSearchPreviewData.groupChat,
                        onEvent = {},
                        onBack = {},
                        composerFocus = composerFocus,
                        search = search,
                        searchQuery = query,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private inner class CountingKeyboards : PlatformTextInputInterceptor {
        override suspend fun interceptStartInputMethod(
            request: PlatformTextInputMethodRequest,
            nextHandler: PlatformTextInputSession,
        ): Nothing {
            keyboards++
            try {
                awaitCancellation()
            } finally {
                keyboards--
            }
        }
    }
}
