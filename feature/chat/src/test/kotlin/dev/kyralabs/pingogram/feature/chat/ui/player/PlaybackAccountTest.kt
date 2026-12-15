package dev.kyralabs.pingogram.feature.chat.ui.player

import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.DeviceAccount
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.CHANNEL_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeUserRepository
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * When nothing of an account may play on any more ([accountEnds]): it logs out, or another account becomes active; and
 * where a message in the player comes from ([messageOrigin]).
 */
class PlaybackAccountTest {
    private fun accounts(vararg active: Int) =
        active.map { slot -> listOf(DeviceAccount(0, null, 0, slot == 0), DeviceAccount(1, null, 0, slot == 1)) }

    @Test
    fun `logging out or TDLib closing ends it, the sign-in steps before do not`() =
        runTest {
            val steps = flowOf(AuthStep.Ready, AuthStep.LoggingOut, AuthStep.Closed)

            assertEquals(2, accountEnds(steps, emptyFlow()).toList().size)
        }

    @Test
    fun `another account becoming active ends it, the accounts changing otherwise do not`() =
        runTest {
            val accounts = flowOf(*accounts(0, 0, 1).toTypedArray())

            assertEquals(1, accountEnds(emptyFlow(), accounts).toList().size)
        }

    @Test
    fun `a message comes from its sender, by full name, in its chat`() =
        runTest {
            val chats = FakeChatRepository().apply { setChats(ChatFixtures.groupChat) }
            val users = FakeUserRepository().apply { setUsers(ChatFixtures.user(ADA, "Ada", "Lovelace")) }
            val message = ChatFixtures.message(id = 1, chatId = GROUP_CHAT, sender = MessageSender.User(ADA))

            val origin = messageOrigin(message, slot = 1, chats, users)

            assertEquals(MessageOrigin(1, UiText.Plain("Ada Lovelace"), "Group"), origin)
        }

    @Test
    fun `a channel's post comes from the channel, and what TDLib does not know is null`() =
        runTest {
            val chats = FakeChatRepository().apply { setChats(ChatFixtures.channelChat) }
            val post = ChatFixtures.message(id = 1, chatId = CHANNEL_CHAT, sender = MessageSender.Chat(CHANNEL_CHAT))
            val unknown = ChatFixtures.message(id = 2, chatId = GROUP_CHAT, sender = MessageSender.User(ADA))

            assertEquals(
                MessageOrigin(0, UiText.Plain("Channel"), "Channel"),
                messageOrigin(post, slot = 0, chats, FakeUserRepository()),
            )
            assertEquals(MessageOrigin(0, null, null), messageOrigin(unknown, slot = 0, chats, FakeUserRepository()))
        }
}
