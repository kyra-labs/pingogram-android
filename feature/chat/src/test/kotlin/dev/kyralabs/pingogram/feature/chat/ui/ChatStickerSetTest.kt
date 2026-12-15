package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.panel.sticker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A sticker's set: a tap on a sticker opens it at once, and "View sticker set" in its message actions, offered for a
 * sticker in a set, opens it too.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatStickerSetTest : ChatViewModelHarness() {
    private val effects = mutableListOf<ChatEffect>()

    /** The group with its message [MESSAGE], a sticker of set [setId] (0: none). */
    private fun TestScope.conversation(setId: Long): ChatViewModel {
        users.setUsers(user(ME, firstName = "Me"), user(ADA, firstName = "Ada"))
        chats.setChats(groupChat)
        val content = MessageContent.Sticker(sticker(fileId = 1, setId = setId))
        messages.setHistory(
            GROUP_CHAT,
            history(message(MESSAGE, GROUP_CHAT, MessageSender.User(ADA), content = content)),
        )
        val viewModel = viewModel(GROUP_CHAT)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.collect { effects += it } }
        runCurrent()
        return viewModel
    }

    private fun ChatViewModel.actions() =
        uiState.value.messageActions
            ?.actions
            .orEmpty()

    @Test
    fun `a sticker in a set offers its set, which opens`() =
        runViewModelTest {
            val viewModel = conversation(setId = SET)

            send(viewModel, ChatEvent.ShowMessageActions(MESSAGE))
            assertTrue(MessageAction.StickerSet in viewModel.actions())

            send(viewModel, ChatEvent.ShowStickerSet(MESSAGE))
            assertEquals(listOf(ChatEffect.OpenStickerSet(SET)), effects.filterIsInstance<ChatEffect.OpenStickerSet>())
            assertEquals(null, viewModel.uiState.value.messageActions)
        }

    @Test
    fun `a tapped sticker opens its set at once, without the message's actions`() =
        runViewModelTest {
            val viewModel = conversation(setId = SET)

            send(viewModel, ChatEvent.OpenStickerSet(SET))

            assertEquals(listOf(ChatEffect.OpenStickerSet(SET)), effects.filterIsInstance<ChatEffect.OpenStickerSet>())
            assertEquals(null, viewModel.uiState.value.messageActions)
        }

    @Test
    fun `a sticker outside any set offers none`() =
        runViewModelTest {
            val viewModel = conversation(setId = 0)

            send(viewModel, ChatEvent.ShowMessageActions(MESSAGE))
            assertFalse(MessageAction.StickerSet in viewModel.actions())

            send(viewModel, ChatEvent.ShowStickerSet(MESSAGE))
            assertTrue(effects.none { it is ChatEffect.OpenStickerSet })
        }

    private companion object {
        const val MESSAGE = 30L
        const val SET = 77L
    }
}
