package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GRACE
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.forward.ChatTargets
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetList
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * How [ChatTargets] loads the main chat list for a sheet that takes groups only: a sheet asks for more as its list
 * grows or scrolls, so the pages that add nothing to it are the list's to go past.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatTargetsLoadingTest {
    private val chats = FakeChatRepository()
    private val shown = mutableListOf<TargetList>()
    private var onScreen: Job? = null
    private val ada = chat(id = ADA, title = "Ada")
    private val grace = chat(id = GRACE, title = "Grace")
    private val otherGroup = groupChat.copy(id = OTHER_GROUP, title = "Other group")

    /** The sheet's list, open, with the chats [hidden] locked; it takes every chat if [takesAll], else groups. */
    private fun TestScope.open(
        hidden: Set<Long> = emptySet(),
        takesAll: Boolean = false,
    ): ChatTargets {
        val targets =
            ChatTargets(
                chats = chats,
                search = FakeSearchRepository(),
                users = FakeUserRepository(),
                groups = FakeGroupRepository(),
                scope = backgroundScope,
                preferences = TargetPreferences(hidden = flowOf(hidden)),
            )
        show(targets, takesAll)
        advanceTimeBy(LONG)
        return targets
    }

    /** Collects [targets] as a sheet does while it is on screen ([onScreen]). */
    private fun TestScope.show(
        targets: ChatTargets,
        takesAll: Boolean = false,
    ) {
        onScreen =
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                targets.targets { chat, _, _ -> takesAll || chat.type is ChatType.BasicGroup }.collect { shown += it }
            }
    }

    /** Has the main list load [pages], one after the other; a page's chats come [late] after its answer, or with it. */
    private fun TestScope.answerPages(
        vararg pages: List<Chat>,
        late: Boolean = false,
    ) {
        val left = ArrayDeque(pages.toList())
        chats.onLoadChats = {
            delay(PAGE)
            val page = left.removeFirstOrNull()
            if (late) {
                backgroundScope.launch {
                    delay(1)
                    chats.mainList.update { it + page.orEmpty() }
                }
            } else {
                chats.mainList.update { it + page.orEmpty() }
            }
            Outcome.Success(page != null)
        }
    }

    private val ids get() = shown.last().targets.map { it.chatId }

    @Test
    fun `an empty sheet goes past the pages it leaves out, loading all the while`() =
        runTest {
            answerPages(listOf(ada), listOf(grace), listOf(groupChat), listOf(otherGroup))

            open()

            assertEquals(listOf(GROUP_CHAT), ids)
            assertEquals(3, chats.loadChatsCalls)
            val empty = shown.filter { it.targets.isEmpty() }
            assertTrue(empty.all { it.isLoading }, "said there were no chats while more were on their way")
        }

    @Test
    fun `a page of locked chats is gone past, and none of them shows`() =
        runTest {
            answerPages(listOf(ada), listOf(grace), listOf(groupChat))

            open(hidden = setOf(ADA, GRACE), takesAll = true)

            assertEquals(listOf(GROUP_CHAT), ids)
            assertEquals(setOf(GROUP_CHAT), shown.flatMapTo(HashSet()) { list -> list.targets.map { it.chatId } })
        }

    @Test
    fun `a sheet that asked for more at its end gets the next chat it takes`() =
        runTest {
            chats.mainList.value = listOf(groupChat)
            answerPages(listOf(ada), listOf(grace), listOf(otherGroup), listOf(ada))
            val targets = open()
            assertEquals(0, chats.loadChatsCalls)

            targets.loadMore()
            advanceTimeBy(LONG)

            assertEquals(listOf(GROUP_CHAT, OTHER_GROUP), ids)
            assertEquals(3, chats.loadChatsCalls)
        }

    @Test
    fun `chats that come after their page's answer count for it, so no page too many loads`() =
        runTest {
            val groups = List(10) { groupChat.copy(id = GROUP_CHAT - it) }
            answerPages(*groups.chunked(1).toTypedArray(), late = true)

            open()

            assertEquals(listOf(GROUP_CHAT), ids)
            assertEquals(1, chats.loadChatsCalls)
        }

    @Test
    fun `asking while a page loads counts, when the page then adds nothing`() =
        runTest {
            chats.mainList.value = listOf(groupChat)
            answerPages(listOf(ada), listOf(otherGroup))
            val targets = open()

            targets.loadMore()
            advanceTimeBy(PAGE / 2)
            chats.mainList.update { it + groupChat.copy(id = GROUP_CHAT - 2) }
            advanceTimeBy(1)
            targets.loadMore()
            advanceTimeBy(LONG)

            assertEquals(listOf(GROUP_CHAT, GROUP_CHAT - 2, OTHER_GROUP), ids)
        }

    @Test
    fun `a sheet that left the screen while it waited for more still gets it once it is back`() =
        runTest {
            chats.mainList.value = listOf(groupChat)
            answerPages(listOf(ada), listOf(otherGroup))
            val targets = open()

            targets.loadMore()
            advanceTimeBy(PAGE / 2)
            onScreen?.cancel()
            advanceTimeBy(LONG)
            show(targets)
            advanceTimeBy(LONG)

            assertEquals(listOf(GROUP_CHAT, OTHER_GROUP), ids)
        }

    @Test
    fun `a page that fails is not asked for over and over, only as the sheet asks or opens again`() =
        runTest {
            chats.onLoadChats = { Outcome.Failure(DomainError.Network) }
            val targets = open()
            assertEquals(1, chats.loadChatsCalls)
            assertFalse(shown.last().isLoading)

            targets.loadMore()
            advanceTimeBy(LONG)
            assertEquals(2, chats.loadChatsCalls)
        }

    @Test
    fun `a complete list with nothing for the sheet stops loading`() =
        runTest {
            answerPages(listOf(ada))

            open()

            assertEquals(emptyList<Long>(), ids)
            assertFalse(shown.last().isLoading)
            assertEquals(2, chats.loadChatsCalls)
        }

    private companion object {
        const val OTHER_GROUP = GROUP_CHAT - 1

        /** How long a page takes, and longer than all of them, in virtual milliseconds. */
        const val PAGE = 10L
        const val LONG = 10_000L
    }
}
