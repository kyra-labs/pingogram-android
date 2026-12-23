package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.testing.FakeListenSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakePlaybackSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTextSpeaker
import dev.kyralabs.pingogram.core.testing.FakeUnreadPostsRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.listen.ListenTexts
import dev.kyralabs.pingogram.feature.chat.ui.listen.ListenViewModel
import dev.kyralabs.pingogram.feature.chat.ui.listen.routing
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The message menu closes with the action chosen in it, whichever it is: one that stayed open would leave its
 * invisible scrim over the conversation, taking every tap (`MenuMotion.close`). Each [MessageAction] sends the event
 * the menu sends for it ([eventFor]) on the way it takes on the screen: past Listen to posts, bookmarks and reminders
 * to [ChatViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MessageActionsCloseTest : ChatViewModelHarness() {
    @Test
    fun `every action closes the menu`() =
        runViewModelTest {
            chats.setChats(chat())
            messages.setHistory(PRIVATE_CHAT, history(message(MESSAGE)))

            assertEquals(NOT_IN_THE_MENU, MessageAction.entries.filterNot { closesTheMenu(it) }.toSet())
        }

    /** Opens the menu of [MESSAGE] in a conversation of its own and chooses [action]: whether the menu is closed. */
    private fun TestScope.closesTheMenu(action: MessageAction): Boolean {
        val viewModel = viewModel(PRIVATE_CHAT, SavedStateHandle())
        send(viewModel, ChatEvent.ShowMessageActions(MESSAGE))
        val sheet = checkNotNull(viewModel.state.messageActions) { "The menu did not open for $action" }

        screenEvents(viewModel)(action.eventFor(sheet))
        runCurrent()

        return viewModel.state.messageActions == null
    }

    /** What the screen does with an event, as `ChatRoute` routes it. */
    private fun screenEvents(viewModel: ChatViewModel): (ChatEvent) -> Unit {
        val texts = ListenTexts(chats, messages, FakeUnreadPostsRepository())
        val listen =
            ListenViewModel(
                PRIVATE_CHAT,
                FakeListenSettingsRepository(),
                chats,
                FakePlaybackSettingsRepository(),
                texts,
                FakeTextSpeaker(),
            )
        return listen.routing { viewModel.onEvent(ChatEvent.DismissMessageActions) }(
            routingBeside(chat = viewModel::onEvent, suggestedPosts = {}, bookmarks = {}, reminders = {}),
        )
    }

    private companion object {
        const val MESSAGE = 2L

        /** The selection toolbar's alone: no menu offers it, so there is none to close. */
        val NOT_IN_THE_MENU = setOf(MessageAction.SaveToGallery)
    }
}
