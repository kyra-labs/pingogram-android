package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chatFolderInfo
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chatPosition
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateChatFolders
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateChatPosition
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewChat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What [TdlibChatRepository] keeps of a folder's list while TDLib builds it anew, after an edit of the folder. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibChatRepositoryFolderEditsTest {
    private val client = FakeTdlibClient(authState = AuthState.Ready)
    private val main = TdApi.ChatListMain()
    private val folder = TdApi.ChatListFolder(FOLDER_ID)

    private fun TestScope.repository() =
        TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())

    /** The ids of the chats in [list], in the repository's order. */
    private suspend fun TdlibChatRepository.idsIn(list: ChatListType): List<Long> = chatList(list).first().map { it.id }

    /** A chat of the main list, placed by its date, which the folder holds too: at the same place, or at the top. */
    private fun inMainAndFolder(
        id: Long,
        order: Long,
        isPinnedInFolder: Boolean = false,
    ): TdApi.Chat {
        val place = chatPosition(folder, if (isPinnedInFolder) PINNED else order, isPinnedInFolder)
        return chat(id = id, positions = arrayOf(chatPosition(main, order), place))
    }

    @Test
    fun `a folder's chats keep their places while TDLib builds its list anew`() =
        runTest {
            val repository = repository()
            client.emit(updateNewChat(inMainAndFolder(id = 1, order = 10)))
            client.emit(updateNewChat(inMainAndFolder(id = 2, order = 20)))

            // The chats are still in the folder: TDLib sent no updateChatRemovedFromList.
            listOf(1L, 2L).forEach { client.emit(updateChatPosition(it, chatPosition(folder, order = 0))) }

            assertEquals(listOf(2L, 1L), repository.idsIn(ChatListType.Folder(FOLDER_ID)))
        }

    @Test
    fun `a pinned chat that loses its place in a folder it is still in goes where its date puts it`() =
        runTest {
            val repository = repository()
            client.emit(updateNewChat(inMainAndFolder(id = 1, order = 10, isPinnedInFolder = true)))
            client.emit(updateNewChat(inMainAndFolder(id = 2, order = 20)))
            assertEquals(listOf(1L, 2L), repository.idsIn(ChatListType.Folder(FOLDER_ID)))

            client.emit(updateChatPosition(1, chatPosition(folder, order = 0)))
            // The list is shared since it was read above, so it follows the update a moment later.
            runCurrent()

            assertEquals(listOf(2L, 1L), repository.idsIn(ChatListType.Folder(FOLDER_ID)))
        }

    @Test
    fun `a chat that left a folder loses its place there`() =
        runTest {
            val repository = repository()
            client.emit(updateNewChat(inMainAndFolder(id = 1, order = 10)))

            client.emit(TdApi.UpdateChatRemovedFromList(1, folder))
            client.emit(updateChatPosition(1, chatPosition(folder, order = 0)))

            assertEquals(emptyList<Long>(), repository.idsIn(ChatListType.Folder(FOLDER_ID)))
            assertEquals(listOf(1L), repository.idsIn(ChatListType.Main))
        }

    @Test
    fun `folderReports counts every updateChatFolders, also one that changes no folder`() =
        runTest {
            val repository = repository()
            assertEquals(0, repository.folderReports.first())

            repeat(2) { client.emit(updateChatFolders(chatFolderInfo(id = 1, title = "Work"))) }

            assertEquals(2, repository.folderReports.first())
        }

    private companion object {
        const val FOLDER_ID = 3

        /** The order TDLib gives a pinned chat: above every date. */
        const val PINNED = 9_000_000_000_000_000_000L
    }
}
