package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.component.DeleteDialog
import dev.kyralabs.pingogram.core.ui.component.DeleteForEveryone
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The questions before the end of "More options" clears, leaves or deletes, and what follows ([ChatMenuHost], owner
 * decision 2026-12-04): leaving closes the conversation, a cleared history shows in its snackbar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatMenuHostTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<Any>()

    @Test
    fun `clearing the history asks first`() {
        setHost(ChatMenuDialog.ClearHistory)

        composeRule.onNodeWithText(string(R.string.chat_menu_clear_history_title)).assertExists()
        composeRule.assertAccessible()
        composeRule.onNodeWithText(string(R.string.chat_menu_clear_history_confirm)).performClick()

        assertEquals(listOf<Any>(ChatMenuEvent.ConfirmClearHistory), events)
    }

    @Test
    fun `deleting asks with the chat list's question, for everyone too where it may`() {
        val dialog = DeleteDialog.Single(1, UiText.Plain("Ada"), DeleteKind.DeleteChat, DeleteForEveryone.OtherUser)
        setHost(ChatMenuDialog.Delete(dialog))

        composeRule.onNodeWithText(string(UiR.string.delete_chat_title)).assertExists()
        composeRule.onNodeWithText(string(UiR.string.delete_chat_confirm)).performClick()

        assertEquals(listOf<Any>(ChatMenuEvent.ConfirmDelete(forEveryone = false)), events)
    }

    @Test
    fun `leaving closes the conversation`() {
        val effects = Channel<ChatMenuEffect>(Channel.UNLIMITED)
        setHost(dialog = null, effects = effects)

        effects.trySend(ChatMenuEffect.Left)
        composeRule.waitForIdle()

        assertEquals(listOf<Any>("left"), events)
    }

    @Test
    fun `a cleared history shows in the snackbar`() {
        val effects = Channel<ChatMenuEffect>(Channel.UNLIMITED)
        setHost(dialog = null, effects = effects)

        effects.trySend(ChatMenuEffect.HistoryCleared)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.chat_menu_history_cleared)).assertExists()
    }

    private fun setHost(
        dialog: ChatMenuDialog?,
        effects: Channel<ChatMenuEffect>? = null,
    ) {
        val snackbarHostState = SnackbarHostState()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatMenuHost(
                    dialog = dialog,
                    effects = effects?.receiveAsFlow() ?: emptyFlow(),
                    onEvent = { events += it },
                    snackbarHostState = snackbarHostState,
                    onLeft = { events += "left" },
                )
                SnackbarHost(snackbarHostState)
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)
}
