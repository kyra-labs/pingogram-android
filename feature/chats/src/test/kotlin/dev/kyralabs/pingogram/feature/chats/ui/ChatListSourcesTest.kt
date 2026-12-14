package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeKeywordAlertsRepository
import dev.kyralabs.pingogram.core.testing.FakeKeywordHitRepository
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.chat
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.draft
import dev.kyralabs.pingogram.feature.chats.ui.keyword.KeywordAlertChats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The chats the chat list shows ([ChatListSources]): the main and archived chats without the locked ones are each
 * worked out once for the list, the header and the archive row, and the Drafts flag follows both.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatListSourcesTest {
    private val chats = FakeChatRepository()
    private val lock = FakeChatLockRepository()

    /** How many times the locked chats were collected: once for each list worked out without them. */
    private var lockedReads = 0

    private val countingLock: ChatLockRepository =
        object : ChatLockRepository by lock {
            override val lockedChatIds: Flow<Set<Long>> = lock.lockedChatIds.onStart { lockedReads++ }
        }

    @Test
    fun `the main and archived chats that show are each worked out once for all that read them`() =
        runTest {
            chats.setChats(ChatListType.Main, chat(id = 2), chat(id = 3))
            chats.setChats(ChatListType.Archive, chat(id = 4, lists = listOf(ChatListType.Archive)))
            lock.lock(setOf(3L))
            val sources = sources()
            // The list on its tab, the header's mentions and Drafts, the archive row.
            val main = List(MAIN_READERS) { collect(sources.visible(ChatListType.Main)) }
            val archive = collect(sources.visibleArchive)
            val drafts = collect(sources.hasDrafts)
            runCurrent()

            assertEquals(2, lockedReads)
            assertEquals(List(MAIN_READERS) { listOf(2L) }, main.map { it.value?.map { chat -> chat.id } })
            assertEquals(listOf(4L), archive.value?.map { it.id })
            assertEquals(false, drafts.value)
        }

    @Test
    fun `Drafts follows a shown draft in either list, never a locked chat's`() =
        runTest {
            chats.setChats(ChatListType.Main, chat(id = 2), chat(id = 3, draft = draft("")))
            val drafts = collect(sources().hasDrafts)
            runCurrent()
            assertEquals(false, drafts.value)

            chats.setChats(ChatListType.Archive, chat(id = 4, draft = draft("later")))
            runCurrent()
            assertEquals(true, drafts.value)

            lock.lock(setOf(4L))
            runCurrent()
            assertEquals(false, drafts.value)

            chats.setChats(ChatListType.Main, chat(id = 2, draft = draft("soon")))
            runCurrent()
            assertEquals(true, drafts.value)
        }

    private fun TestScope.sources(): ChatListSources =
        ChatListSources(
            chats,
            countingLock,
            KeywordAlertChats(chats, FakeKeywordHitRepository(), FakeKeywordAlertsRepository(), lock),
            backgroundScope,
            StandardTestDispatcher(testScheduler),
        )

    private fun <T> TestScope.collect(flow: Flow<T>): MutableStateFlow<T?> {
        val latest = MutableStateFlow<T?>(null)
        backgroundScope.launch { flow.collect { latest.value = it } }
        return latest
    }

    private companion object {
        const val MAIN_READERS = 3
    }
}
