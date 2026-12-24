package dev.kyralabs.pingogram.widget

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibGroupRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSearchRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeLocalChatNamesRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import org.drinkless.tdlib.TdApi

/** The widget's chat picker on the repositories in [scope], as the answers and updates of [client] reach them. */
internal class WidgetPickerOnTdlib(
    private val client: FakeTdlibClient,
    private val scope: CoroutineScope,
    private val repositoryDispatcher: CoroutineDispatcher,
) {
    /** The widget, the account and the chat of every pick. */
    val chosen = mutableListOf<Triple<Int, Int, Long>>()

    /** The picker, its list mapped on [dispatcher]; [seen] wraps the chats it reads. */
    fun viewModel(
        chatLock: ChatLockRepository = FakeChatLockRepository(),
        localNames: Map<Long, String> = emptyMap(),
        dispatcher: CoroutineDispatcher = repositoryDispatcher,
        seen: (ChatRepository) -> ChatRepository = { it },
    ): WidgetChatPickerViewModel {
        val chats = seen(TdlibChatRepository(client, scope, repositoryDispatcher, OpenChats()))
        val users = TdlibUserRepository(client, scope)
        return WidgetChatPickerViewModel(
            savedStateHandle = SavedStateHandle(mapOf("appWidgetId" to WIDGET)),
            sources =
                WidgetPickerSources(
                    chats = chats,
                    search = TdlibSearchRepository(client, chats, users),
                    users = users,
                    groups = TdlibGroupRepository(client, scope),
                    chatLock = chatLock,
                    localChatNames = FakeLocalChatNamesRepository(localNames.toPersistentMap()),
                ),
            activeSlot = MutableStateFlow(SLOT),
            chooser = { widget, slot, chatId ->
                chosen += Triple(widget, slot, chatId)
                true
            },
            dispatcher = dispatcher,
        )
    }

    /** TDLib announces a chat, a group in the main list by default. */
    suspend fun announce(
        id: Long,
        title: String,
        type: TdApi.ChatType = TdApi.ChatTypeBasicGroup(5),
        list: TdApi.ChatList = TdApi.ChatListMain(),
    ) = client.emit(
        TdApiFixtures.updateNewChat(
            TdApiFixtures.chat(
                id = id,
                type = type,
                title = title,
                positions = arrayOf(TdApiFixtures.chatPosition(list, order = FIRST - id)),
            ),
        ),
    )

    companion object {
        const val WIDGET = 42
        const val SLOT = 1

        /** The lists put the chat with the highest order first: here the one with the lowest id. */
        private const val FIRST = 1_000L
    }
}
