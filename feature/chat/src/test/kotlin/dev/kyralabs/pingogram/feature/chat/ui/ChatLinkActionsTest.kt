package dev.kyralabs.pingogram.feature.chat.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.outgoing
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** An actions sheet of message [messageId], with nothing in it. */
internal fun actionsSheet(messageId: Long) =
    MessageActionsSheet(messageId, messageId, persistentListOf(), persistentListOf())

/**
 * [ChatViewModel]'s side of a long-pressed link's menu ([PressedLinkMenu], `REQUIREMENTS.md` FR-C6): "Open link" opens
 * it and "Copy link" puts it on the clipboard; and the message's own actions, which no longer offer the link's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatLinkActionsTest : ChatViewModelHarness() {
    private fun TestScope.privateChat(): ChatViewModel {
        users.setUsers(user(ADA, firstName = "Ada", lastName = "Lovelace"))
        chats.setChats(chat())
        messages.setHistory(PRIVATE_CHAT, history(outgoing(1), message(2)))
        return viewModel()
    }

    @Test
    fun `open link opens it, and copy link copies it`() =
        runViewModelTest {
            val viewModel = privateChat()

            viewModel.effects.test {
                send(viewModel, ReplyEvent.OpenUrl(URL))
                assertEquals(ChatEffect.OpenUrl(URL), awaitItem())

                send(viewModel, ReplyEvent.CopyUrl(URL))
                assertEquals(ReplyEffect.CopyLink(URL), awaitItem())
            }
        }

    @Test
    fun `a held code block is copied where the message may be copied, and nowhere else`() =
        runViewModelTest {
            val viewModel = privateChat()

            viewModel.effects.test {
                send(viewModel, ReplyEvent.CopyCode(2, CODE))
                assertEquals(ReplyEffect.CopyCode(CODE), awaitItem())

                messageActions.onProperties = {
                    Outcome.Success(FakeMessageActionRepository.ALL_ALLOWED.copy(canBeSaved = false))
                }
                send(viewModel, ReplyEvent.CopyCode(2, CODE))
                assertEquals(ChatEffect.ActionUnavailable, awaitItem())
            }
        }

    @Test
    fun `the menu groups the everyday actions, then the destructive ones`() {
        val actions = listOf(MessageAction.Reply, MessageAction.CopyLink, MessageAction.Delete)

        assertEquals(
            listOf(listOf(MessageAction.Reply, MessageAction.CopyLink), listOf(MessageAction.Delete)),
            actionGroups(actions),
        )
    }

    private companion object {
        const val URL = "https://example.com/docs"
        const val CODE = "val answer = 42"
    }
}
