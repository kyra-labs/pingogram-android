package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.BASIC_GROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.CHANNEL_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.basicGroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.channelChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.supergroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The top bar and composer [ChatViewModel] knows at creation from the chats, users and groups in memory
 * ([ChatViewModel.known]), which the screen shows before the first state: the same as that state shows, so nothing
 * changes when it comes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatKnownConversationTest : ChatViewModelHarness() {
    @Test
    fun `a private chat's name, avatar, status and composer are known at creation, as its first state shows them`() =
        runTest {
            chats.setChats(chat(title = "Ada Lovelace"))
            users.setUsers(user(ME), user(ADA, firstName = "Ada", lastName = "Lovelace"))

            val viewModel = viewModel()

            val known = checkNotNull(viewModel.known)
            assertEquals(UiText.Plain("Ada Lovelace"), known.header.title)
            assertTrue(known.composer is ComposerUiState.Available)
            assertEquals(viewModel.state.header, known.header)
            assertEquals(viewModel.state.composer, known.composer)
        }

    @Test
    fun `Saved Messages is known as such, with its bookmark`() =
        runTest {
            chats.setChats(chat(id = ME))
            users.setUsers(user(ME))

            val viewModel = viewModel(ME)

            val known = checkNotNull(viewModel.known)
            assertEquals(UiText.resource(R.string.chat_saved_messages), known.header.title)
            assertEquals(viewModel.state.header, known.header)
            assertEquals(viewModel.state.composer, known.composer)
        }

    @Test
    fun `a group's member count is known at creation`() =
        runTest {
            chats.setChats(groupChat)
            groups.basicGroupMap.value = mapOf(BASIC_GROUP_ID to basicGroup(memberCount = MEMBERS))

            val viewModel = viewModel(GROUP_CHAT)

            assertEquals(viewModel.state.header, viewModel.known?.header)
            assertEquals(viewModel.state.composer, viewModel.known?.composer)
        }

    @Test
    fun `a channel the user reads is known with its subscribers and no composer`() =
        runTest {
            chats.setChats(channelChat)
            groups.supergroupMap.value = mapOf(SUPERGROUP_ID to supergroup(memberCount = MEMBERS))

            val viewModel = viewModel(CHANNEL_CHAT)

            assertEquals(viewModel.state.header, viewModel.known?.header)
            assertEquals(viewModel.state.composer, viewModel.known?.composer)
        }

    @Test
    fun `a chat TDLib has not announced yet is not known, and its top bar waits for it`() =
        runTest {
            assertNull(viewModel().known)
        }

    @Test
    fun `a topic's top bar waits for the topic`() =
        runTest {
            chats.setChats(chat(id = ME))

            assertNull(viewModel(ME, topic = MessageTopic.SavedMessages(TOPIC)).known)
        }

    private companion object {
        const val MEMBERS = 1_024
        const val TOPIC = 7L
    }
}
