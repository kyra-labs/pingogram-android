package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Moving the pinned chats of a list. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedMovesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val moves = mutableListOf<ChatListEvent.ReorderPinned>()

    @Test
    fun `screen readers move a pinned chat up and down as far as there are others`() {
        setScreen(pinned = 3)

        assertEquals(listOf(DOWN), movesOf(1).map { it.label })
        assertEquals(listOf(UP, DOWN), movesOf(2).map { it.label })
        assertEquals(listOf(UP), movesOf(3).map { it.label })
        assertEquals(emptyList<String>(), movesOf(4).map { it.label })

        composeRule.runOnUiThread { movesOf(2).forEach { it.action() } }

        assertEquals(
            listOf(
                ChatListEvent.ReorderPinned(persistentListOf(2, 1, 3)),
                ChatListEvent.ReorderPinned(persistentListOf(1, 3, 2)),
            ),
            moves,
        )
    }

    @Test
    fun `a pinned chat alone has nowhere to go`() {
        setScreen(pinned = 1)

        assertEquals(emptyList<String>(), movesOf(1).map { it.label })
    }

    private fun setScreen(pinned: Int) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatListScreen(
                    state = pinnedState(pinned),
                    onEvent = { if (it is ChatListEvent.ReorderPinned) moves += it },
                )
            }
        }

    private fun movesOf(chatId: Long) =
        row(chatId).fetchSemanticsNode().config[SemanticsActions.CustomActions].filter { it.label in listOf(UP, DOWN) }

    private fun row(chatId: Long): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription("Chat $chatId,", substring = true) and hasClickAction())

    private companion object {
        const val UP = "Move up"
        const val DOWN = "Move down"

        /** The preview's rows, named by their ids, the first [count] of them pinned. */
        fun pinnedState(count: Int): ChatListUiState {
            val items =
                ChatListPreviewData.items
                    .map { it.copy(title = UiText.Plain("Chat ${it.id}"), isPinned = it.id <= count) }
                    .toImmutableList()
            return ChatListUiState(content = ChatListContent.Content(items, pinnedCount = count))
        }
    }
}
