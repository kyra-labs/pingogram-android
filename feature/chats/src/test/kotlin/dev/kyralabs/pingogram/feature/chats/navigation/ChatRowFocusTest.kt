package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [ChatRowFocus] with the keyboard: a row it focused that then leaves the list, as the closed chat's row does when the
 * list catches up after Back, hands the focus to the list's first row on screen instead of taking it along.
 */
@RunWith(RobolectricTestRunner::class)
class ChatRowFocusTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val rowFocus = ChatRowFocus()
    private var chats by mutableStateOf(listOf(FIRST, SECOND, THIRD))
    private lateinit var inputModes: InputModeManager

    @Test
    fun `a row that leaves the list with the focus hands it to the list's first row on screen`() {
        setContent()
        composeRule.runOnIdle { assertTrue(rowFocus.focus(FIRST)) }
        row(FIRST).assertIsFocused()

        composeRule.runOnIdle { chats = listOf(SECOND, THIRD) }

        row(SECOND).assertIsFocused()
        composeRule.onNodeWithTag(HEADER).assertIsNotFocused()
    }

    @Test
    fun `a row that leaves the list without the focus leaves it where it is`() {
        setContent()
        composeRule.runOnIdle { assertTrue(rowFocus.focus(THIRD)) }

        composeRule.runOnIdle { chats = listOf(SECOND, THIRD) }

        row(THIRD).assertIsFocused()
        row(SECOND).assertIsNotFocused()
    }

    @Test
    fun `a row that leaves the list after the focus left the list leaves it where it went`() {
        setContent()
        composeRule.runOnIdle { assertTrue(rowFocus.focus(FIRST)) }
        composeRule.onNodeWithTag(OUTSIDE).requestFocus()

        composeRule.runOnIdle { chats = listOf(SECOND, THIRD) }

        composeRule.onNodeWithTag(OUTSIDE).assertIsFocused()
        row(SECOND).assertIsNotFocused()
    }

    /** The chats as keyboard-focusable rows of a list that [rowFocus] gives the focus in. */
    private fun setContent() {
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            val listState = rememberLazyListState()
            // A focusable outside the list, as the top bar above the chat list.
            Box(
                Modifier
                    .testTag(OUTSIDE)
                    .fillMaxWidth()
                    .height(ROW_HEIGHT)
                    .focusable(),
            )
            LazyColumn(
                Modifier.padding(top = ROW_HEIGHT).rowFocusList(rowFocus, listState, active = true),
                state = listState,
            ) {
                // A focusable header above the rows, as the chat list's.
                item(key = HEADER) {
                    Box(
                        Modifier
                            .testTag(HEADER)
                            .fillMaxWidth()
                            .height(ROW_HEIGHT)
                            .focusable(),
                    )
                }
                items(chats, key = { it }) { chatId ->
                    // As a chat's row: the row's own content takes the focus, inside the row.
                    Box(Modifier.rowFocus(chatId).fillMaxWidth()) {
                        Box(
                            Modifier
                                .testTag("$chatId")
                                .fillMaxWidth()
                                .height(ROW_HEIGHT)
                                .focusable(),
                        )
                    }
                }
            }
        }
        // Rows take the focus in the keyboard's input mode only, as in the app.
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
    }

    private fun row(chatId: Long): SemanticsNodeInteraction = composeRule.onNodeWithTag("$chatId")

    private companion object {
        const val HEADER = "header"
        const val OUTSIDE = "outside"
        const val FIRST = 1L
        const val SECOND = 2L
        const val THIRD = 3L
        val ROW_HEIGHT = 48.dp
    }
}
