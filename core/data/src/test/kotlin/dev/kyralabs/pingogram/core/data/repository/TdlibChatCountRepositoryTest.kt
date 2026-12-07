package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.UnreadChatCount
import dev.kyralabs.pingogram.core.domain.model.UnreadMessageCount
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chatNotificationSettings
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chatPosition
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewChat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * TDLib's counts less the locked chats in each list ([TdlibChatCountRepository], ADR 0029's Counts), each read as a
 * screen reads it: collected all along ([latest]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibChatCountRepositoryTest {
    private val client = FakeTdlibClient(authState = AuthState.Ready)
    private val chatLock = FakeChatLockRepository()

    private val main = TdApi.ChatListMain()
    private val folder = TdApi.ChatListFolder(FOLDER_ID)
    private val muted = chatNotificationSettings(useDefaultMuteFor = false, muteFor = MUTED_FOR)

    private fun TestScope.repository(): TdlibChatCountRepository {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        return TdlibChatCountRepository(client, chats, chatLock, backgroundScope)
    }

    /** What [flow] holds after everything sent so far, collected from now on as a screen would. */
    private fun <T> TestScope.latest(flow: Flow<T>): () -> T? {
        val held = flow.stateIn(backgroundScope, SharingStarted.Eagerly, null)
        return {
            runCurrent()
            held.value
        }
    }

    @Test
    fun `a locked chat counts in no count of its list, by each count's rule, open or not`() =
        runTest {
            val counts = repository()
            client.emit(updateNewChat(chat(id = 1, unreadCount = 2)))
            client.emit(updateNewChat(chat(id = 2, isMarkedAsUnread = true, notificationSettings = muted)))
            client.emit(updateNewChat(chat(id = 3, unreadCount = 5)))
            client.emit(TdApi.UpdateUnreadChatCount(main, 10, 4, 3, 2, 1))
            client.emit(TdApi.UpdateUnreadMessageCount(main, 20, 15))

            val chatCount = latest(counts.unreadChatCount(ChatListType.Main))
            val messageCount = latest(counts.unreadMessageCount(ChatListType.Main))

            chatLock.lock(setOf(1, 2))
            // 1 is unread and unmuted, 2 is marked as unread and muted; 3 is not locked.
            assertEquals(UnreadChatCount(8, 2, 2, 1, 1), chatCount())
            assertEquals(UnreadMessageCount(18, 13), messageCount())

            chatLock.setUnlocked(true)
            assertEquals(UnreadChatCount(8, 2, 2, 1, 1), chatCount())

            chatLock.lock(emptySet())
            assertEquals(UnreadChatCount(10, 4, 3, 2, 1), chatCount())
            assertEquals(UnreadMessageCount(20, 15), messageCount())
        }

    @Test
    fun `a locked chat leaves the count of a list it belongs to without a position in it`() =
        runTest {
            val counts = repository()
            val chat = chat(id = 1, unreadCount = 1, positions = arrayOf(chatPosition(main)))
            chat.chatLists = arrayOf(main, folder)
            client.emit(updateNewChat(chat))
            client.emit(TdApi.UpdateUnreadChatCount(folder, 3, 1, 1, 0, 0))

            chatLock.lock(setOf(1))

            assertEquals(
                UnreadChatCount(2, 0, 0, 0, 0),
                latest(counts.unreadChatCount(ChatListType.Folder(FOLDER_ID)))(),
            )
        }

    @Test
    fun `a locked chat is left out of a folder's count from when TDLib adds it there until it takes it out`() =
        runTest {
            val counts = repository()
            client.emit(updateNewChat(chat(id = 1, unreadCount = 1, positions = arrayOf(chatPosition(main)))))
            client.emit(TdApi.UpdateUnreadChatCount(folder, 3, 1, 1, 0, 0))
            chatLock.lock(setOf(1))
            val inFolder = latest(counts.unreadChatCount(ChatListType.Folder(FOLDER_ID)))
            assertEquals(UnreadChatCount(3, 1, 1, 0, 0), inFolder())

            client.emit(TdApi.UpdateChatAddedToList(1, folder))
            client.emit(TdApi.UpdateUnreadChatCount(folder, 4, 2, 2, 0, 0))
            assertEquals(UnreadChatCount(3, 1, 1, 0, 0), inFolder())

            client.emit(TdApi.UpdateChatRemovedFromList(1, folder))
            client.emit(TdApi.UpdateUnreadChatCount(folder, 3, 1, 1, 0, 0))
            assertEquals(UnreadChatCount(3, 1, 1, 0, 0), inFolder())
        }

    @Test
    fun `a locked chat no list has loaded is asked for once and then left out`() =
        runTest {
            val counts = repository()
            val unknown = chat(id = 7, unreadCount = 4)
            client.on(TdApi.GetChat::class) { request ->
                check(request.chatId == unknown.id)
                client.emit(updateNewChat(unknown))
                TdResult.Success(unknown)
            }
            client.emit(updateNewChat(chat(id = 1, unreadCount = 1)))
            client.emit(TdApi.UpdateUnreadChatCount(main, 5, 3, 3, 0, 0))
            chatLock.lock(setOf(1, 7))

            val count = latest(counts.unreadChatCount(ChatListType.Main))

            assertEquals(UnreadChatCount(3, 1, 1, 0, 0), count())
            assertEquals(listOf(7L), client.sentOf<TdApi.GetChat>().map { it.chatId })
        }

    @Test
    fun `a count never goes below 0 while TDLib's comes after the chat's own change`() =
        runTest {
            val counts = repository()
            client.emit(updateNewChat(chat(id = 1, unreadCount = 3)))
            chatLock.lock(setOf(1))

            assertEquals(UnreadChatCount.None, latest(counts.unreadChatCount(ChatListType.Main))())
            assertEquals(UnreadMessageCount.None, latest(counts.unreadMessageCount(ChatListType.Main))())
        }

    private companion object {
        const val FOLDER_ID = 4
        const val MUTED_FOR = 1_000_000
    }
}
