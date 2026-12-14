package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.UnreadChatCount
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.chat
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.folder
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The Chats tab's counts without locked chats, open or not (`docs/adr/0029-locked-chats.md`, Counts): the header's,
 * the folder tabs' badges and "Mark as read", and the archive row's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatListLockedCountsTest : ChatListViewModelHarness() {
    @Test
    fun `the header's unread count leaves a locked chat out, open or not`() =
        runTest {
            chats.setChats(ChatListType.Main, chat(id = 2, unreadCount = 3), chat(id = 3, unreadCount = 1))
            chats.unreadCounts.value = mapOf(ChatListType.Main to UnreadChatCount(10, 2, 2, 0, 0))
            chatLock.lock(setOf(2))

            val summary = summaryOf(createViewModel())
            assertEquals(1, summary().unreadChats)

            chatLock.setUnlocked(true)
            afterCountPace()
            assertEquals(1, summary().unreadChats)

            chatLock.lock(emptySet())
            afterCountPace()
            assertEquals(2, summary().unreadChats)
        }

    @Test
    fun `a folder whose only unread chat is locked has no badge and nothing to mark as read`() =
        runTest {
            val work = ChatListType.Folder(1)
            val locked = chat(id = 2, unreadCount = 1, lists = listOf(ChatListType.Main, work))
            chats.folderList.value = persistentListOf(folder(1, "Work"))
            chats.setChats(ChatListType.Main, locked, chat(id = 3, unreadCount = 1, isMuted = true))
            chats.setChats(work, locked)
            chats.unreadCounts.value =
                mapOf(
                    ChatListType.Main to UnreadChatCount(10, 2, 1, 0, 0),
                    work to UnreadChatCount(4, 1, 1, 0, 0),
                )
            chatLock.lock(setOf(2))

            val tabs = viewModel().state.folderTabs

            // All chats, then Work: All chats keeps its muted unread chat to mark as read, without a badge.
            assertEquals(listOf(0, 0), tabs.map { it.unreadCount })
            assertEquals(listOf(true, false), tabs.map { it.hasUnread })
        }

    @Test
    fun `the archive row counts no locked chat, and goes once every archived chat is locked`() =
        runTest {
            chats.setChats(
                ChatListType.Archive,
                chat(id = 5, unreadCount = 2, lists = listOf(ChatListType.Archive)),
                chat(id = 6, lists = listOf(ChatListType.Archive)),
            )
            chats.unreadCounts.value = mapOf(ChatListType.Archive to UnreadChatCount(2, 1, 0, 0, 0))
            chatLock.lock(setOf(5))

            val viewModel = viewModel()
            assertEquals(ArchiveEntry(1, persistentListOf("Chat 6"), unreadCount = 0), viewModel.state.archive)

            chatLock.lock(setOf(5, 6))
            afterCountPace()
            assertNull(viewModel.state.archive)
        }

    private fun TestScope.summaryOf(viewModel: ChatListViewModel): () -> ChatListSummary {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.summary.collect {} }
        runCurrent()
        return { viewModel.summary.value }
    }
}
