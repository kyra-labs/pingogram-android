package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.rules.ActivityScenarioRule
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyUiState
import dev.kyralabs.pingogram.feature.chat.ui.composer.COMPOSER_BAR_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchUiState
import kotlinx.collections.immutable.toImmutableList

/**
 * The conversation with the attach menu in its composer's bar, for the menu's tests: a chat whose [state] offers all
 * seven options, and a system keyboard that comes and goes as the window's insets do.
 */
internal class AttachMenuRobot(
    private val rule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
) {
    var state by mutableStateOf(everyOption)
    var search by mutableStateOf<ChatSearchUiState?>(null)
    val events = mutableListOf<ChatEvent>()
    val picked = mutableListOf<AttachOption>()

    private val inputs = AttachInputs({ picked += it })

    /** How often the app hid the keyboard. */
    var keyboardHides = 0

    private val keyboard =
        object : SoftwareKeyboardController {
            override fun show() = Unit

            override fun hide() {
                keyboardHides++
                setKeyboard(0)
            }
        }

    fun setScreen(reply: BotReplyUiState = BotReplyUiState()) {
        rule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                PingogramTheme(dynamicColor = false) {
                    ChatScreen(
                        state = state,
                        onEvent = { events += it },
                        onBack = {},
                        attach = inputs,
                        search = search,
                        botReply = reply,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    val attach: SemanticsNodeInteraction get() = rule.onNodeWithContentDescription("Attach")
    val bar: SemanticsNode get() = rule.onNodeWithTag(COMPOSER_BAR_TEST_TAG).fetchSemanticsNode()

    fun option(name: String): SemanticsNodeInteraction = rule.onNodeWithContentDescription(name)

    /** Whether the menu's options are on screen, open or on their way out. */
    val hasOptions: Boolean
        get() = rule.onAllNodesWithContentDescription("Gallery").fetchSemanticsNodes().isNotEmpty()

    fun open() {
        attach.performClick()
        rule.waitForIdle()
    }

    /** A back gesture as far as [progress], not ended yet. */
    fun swipeBack(progress: Float) {
        back { dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT)) }
        back { dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)) }
    }

    fun back(gesture: OnBackPressedDispatcher.() -> Unit) {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.gesture() }
        rule.waitForIdle()
    }

    /** The keyboard up at [height] pixels, or down at 0, as the window reports it to the screen. */
    fun setKeyboard(height: Int) {
        rule.runOnUiThread {
            val content =
                rule.activity
                    .findViewById<ViewGroup>(android.R.id.content)
                    .getChildAt(0)
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                    .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                    .build()
            ViewCompat.dispatchApplyWindowInsets(content, insets)
        }
    }

    companion object {
        val everyOption: ChatUiState =
            ChatPreviewData.privateChat.copy(
                composer = ComposerUiState.Available(true, attachOptions = AttachOption.entries.toImmutableList()),
            )
    }
}
