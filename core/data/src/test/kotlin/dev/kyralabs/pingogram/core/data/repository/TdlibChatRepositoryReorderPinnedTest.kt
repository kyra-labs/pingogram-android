package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chatPosition
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateChatPosition
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewChat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [TdlibChatRepository.reorderPinned]: what TDLib is asked for, and what the list shows meanwhile. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibChatRepositoryReorderPinnedTest {
    private val client = FakeTdlibClient(authState = AuthState.Ready)
    private val main = TdApi.ChatListMain()
    private val folder = TdApi.ChatListFolder(FOLDER_ID)
    private val taken = TdResult.Success(TdApi.Ok())
    private val refused = TdResult.Failure(TdError(400, "The chat can't be pinned"))

    private fun TestScope.repository() =
        TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())

    /** The orders [list] shows, one after the other. */
    private fun TdlibChatRepository.ids(list: ChatListType = ChatListType.Main) =
        chatList(list).map { chats -> chats.map { it.id } }.distinctUntilChanged()

    /** Announces chats [ids], pinned in [list] from the top, and under them chat [UNPINNED] unless [isCut]. */
    private suspend fun pin(
        vararg ids: Long,
        list: TdApi.ChatList = main,
        isCut: Boolean = false,
    ) {
        ids.forEachIndexed { index, id -> announce(id, chatPosition(list, PINNED - index, isPinned = true)) }
        if (!isCut) announce(UNPINNED, chatPosition(list, order = 10))
    }

    private suspend fun announce(
        id: Long,
        position: TdApi.ChatPosition,
    ) = client.emit(updateNewChat(chat(id = id, positions = arrayOf(position))))

    /** TDLib's update of a pinned chat that moved to the top, as the [step]th of several. */
    private suspend fun move(
        id: Long,
        step: Int,
    ) = client.emit(updateChatPosition(id, chatPosition(main, PINNED + step, isPinned = true)))

    private fun sent() = client.sent.map { it.describe() }

    private fun folderWithPinned(vararg ids: Long) =
        client.on(TdApi.GetChatFolder::class, TdResult.Success(TdApi.ChatFolder().apply { pinnedChatIds = ids }))

    // What TDLib is asked for

    @Test
    fun `a pinned chat the screen does not show keeps its place`() =
        runTest {
            val repository = repository()
            client.on(TdApi.SetPinnedChats::class, taken)
            // Chat 2 is locked: the list shows 1, 3 and 4.
            pin(1, 2, 3, 4)

            val result = repository.reorderPinned(ChatListType.Main, listOf(4, 1, 3))

            assertEquals(Outcome.Success(Unit), result)
            assertEquals(listOf("SetPinnedChats(Main, [4, 2, 1, 3])"), sent())
        }

    @Test
    fun `the archive has an order of its own`() =
        runTest {
            val repository = repository()
            client.on(TdApi.SetPinnedChats::class, taken)
            pin(1, 2, list = TdApi.ChatListArchive())

            repository.reorderPinned(ChatListType.Archive, listOf(2, 1))

            assertEquals(listOf("SetPinnedChats(Archive, [2, 1])"), sent())
        }

    @Test
    fun `nothing is sent while more pinned chats may be to load`() =
        runTest {
            val repository = repository()
            pin(1, 2, isCut = true)
            // A sponsored chat is not pinned, but above the pinned ones: it says nothing about those below.
            announce(UNPINNED, chatPosition(main, order = Long.MAX_VALUE))

            val result = repository.reorderPinned(ChatListType.Main, listOf(2, 1))

            val error = DomainError.Unknown(400, "Pinned chats must be loaded first")
            assertEquals(Outcome.Failure(error), result)
            assertEquals(emptyList<String>(), sent())
            assertEquals(listOf(UNPINNED, 1L, 2L), repository.ids().first())
        }

    @Test
    fun `a list of pinned chats alone is known once TDLib said it ends`() =
        runTest {
            val repository = repository()
            client.on(TdApi.LoadChats::class, TdResult.Failure(TdError(404, "Not Found")))
            client.on(TdApi.SetPinnedChats::class, taken)
            pin(1, 2, isCut = true)
            repository.loadChats(ChatListType.Main)

            repository.reorderPinned(ChatListType.Main, listOf(2, 1))

            assertEquals("SetPinnedChats(Main, [2, 1])", sent().last())
        }

    @Test
    fun `a folder's pinned chats come from TDLib, those not loaded and secret ones among them`() =
        runTest {
            val repository = repository()
            client.on(TdApi.SetPinnedChats::class, taken)
            folderWithPinned(1, SECRET, 2, 3)
            pin(1, 2, list = folder, isCut = true)

            repository.reorderPinned(ChatListType.Folder(FOLDER_ID), listOf(2, 1))

            val set = "SetPinnedChats(Folder($FOLDER_ID), [2, $SECRET, 1, 3])"
            assertEquals(listOf("GetChatFolder($FOLDER_ID)", set), sent())
        }

    @Test
    fun `nothing is set if a chat is no longer pinned in the folder`() =
        runTest {
            val repository = repository()
            folderWithPinned(1)
            pin(1, 2, list = folder)

            val result = repository.reorderPinned(ChatListType.Folder(FOLDER_ID), listOf(2, 1))

            assertEquals(Outcome.Failure(DomainError.Unknown(400, "Chat not in the list")), result)
            assertEquals(listOf("GetChatFolder($FOLDER_ID)"), sent())
            assertEquals(listOf(1L, 2L, UNPINNED), repository.ids(ChatListType.Folder(FOLDER_ID)).first())
        }

    @Test
    fun `nothing is sent for the same order, or for a chat that is not pinned`() =
        runTest {
            val repository = repository()
            pin(1, 2)

            assertEquals(Outcome.Success(Unit), repository.reorderPinned(ChatListType.Main, listOf(1, 2)))
            repository.reorderPinned(ChatListType.Main, listOf(UNPINNED, 1))

            assertEquals(emptyList<String>(), sent())
        }

    // What the list shows

    @Test
    fun `the list has the new order at once and none in between, also when the answer comes first`() =
        runTest {
            val repository = repository()
            val answer = CompletableDeferred<TdResult<TdApi.Ok>>()
            client.on(TdApi.SetPinnedChats::class) { answer.await() }
            pin(1, 2, 3)

            repository.ids().test {
                assertEquals(listOf(1L, 2L, 3L, UNPINNED), awaitItem())

                val result = async { repository.reorderPinned(ChatListType.Main, listOf(3, 2, 1)) }
                assertEquals(listOf(3L, 2L, 1L, UNPINNED), awaitItem())

                move(2, step = 1)
                runCurrent()
                answer.complete(taken)
                runCurrent()
                move(3, step = 2)
                assertEquals(Outcome.Success(Unit), result.await())
                runCurrent()
                expectNoEvents()
            }
        }

    @Test
    fun `a refusal brings the old order back`() =
        runTest {
            val repository = repository()
            val answer = CompletableDeferred<TdResult<TdApi.Ok>>()
            client.on(TdApi.SetPinnedChats::class) { answer.await() }
            pin(1, 2)

            repository.ids().test {
                assertEquals(listOf(1L, 2L, UNPINNED), awaitItem())
                val result = async { repository.reorderPinned(ChatListType.Main, listOf(2, 1)) }
                assertEquals(listOf(2L, 1L, UNPINNED), awaitItem())

                answer.complete(refused)

                assertEquals(listOf(1L, 2L, UNPINNED), awaitItem())
                assertEquals(Outcome.Failure(DomainError.Unknown(400, "The chat can't be pinned")), result.await())
            }
        }

    @Test
    fun `a second order stays when the first one is refused`() =
        runTest {
            val repository = repository()
            val answers = List(2) { CompletableDeferred<TdResult<TdApi.Ok>>() }
            client.on(TdApi.SetPinnedChats::class) { answers[client.sent.size - 1].await() }
            pin(1, 2, 3)
            val first = async { repository.reorderPinned(ChatListType.Main, listOf(2, 1, 3)) }
            runCurrent()
            async { repository.reorderPinned(ChatListType.Main, listOf(2, 3, 1)) }
            runCurrent()

            answers[0].complete(refused)
            first.await()
            runCurrent()

            assertEquals(listOf(2L, 3L, 1L, UNPINNED), repository.ids().first())
            answers[1].complete(taken)
        }

    @Test
    fun `an order from another device wins over the taken one`() =
        runTest {
            val repository = repository()
            client.on(TdApi.SetPinnedChats::class, taken)
            pin(1, 2, 3)

            async { repository.reorderPinned(ChatListType.Main, listOf(2, 1, 3)) }
            runCurrent()
            move(3, step = 1)
            advanceUntilIdle()

            assertEquals(listOf(3L, 1L, 2L, UNPINNED), repository.ids().first())
        }

    private companion object {
        const val FOLDER_ID = 3
        const val UNPINNED = 90L

        /** A secret chat's id, as TDLib numbers them. */
        const val SECRET = -1_999_999_999_990L

        /** The order of the first pinned chat: TDLib puts them above every date. */
        const val PINNED = 9_000_000_000_000_000_000L
    }
}
