package dev.kyralabs.pingogram.core.data.usecase

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSearchRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.domain.usecase.PickableChats
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [PickableChats] on the main list and the archive, as the repositories give it TDLib's answers. */
@OptIn(ExperimentalCoroutinesApi::class)
class PickableChatsTest {
    private val client = FakeTdlibClient(AuthState.Ready)
    private val query = MutableStateFlow("")
    private var offered = OfferedChats()

    private fun TestScope.pickable(offer: PickableChats.() -> Flow<OfferedChats> = { offered() }): PickableChats {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        val search = TdlibSearchRepository(client, chats, TdlibUserRepository(client, backgroundScope))
        return PickableChats(chats, search, query, backgroundScope, listOf(ChatListType.Main, ChatListType.Archive))
            .also { backgroundScope.launch { it.offer().collect { now -> offered = now } } }
            .also { runCurrent() }
    }

    private suspend fun announce(
        title: String,
        id: Long,
        list: TdApi.ChatList = TdApi.ChatListMain(),
    ) = client.emit(
        TdApiFixtures.updateNewChat(
            TdApiFixtures.chat(id, title = title, positions = arrayOf(TdApiFixtures.chatPosition(list))),
        ),
    )

    private fun PickableChats.loadMoreIn(scope: TestScope) {
        loadMore()
        scope.runCurrent()
    }

    /** Has each list load its chats in one page, then answer that it is complete. */
    private fun answerPages() {
        val asked = mutableSetOf<Int>()
        client.on(TdApi.LoadChats::class) { request ->
            if (asked.add(request.chatList.constructor)) {
                val isArchive = request.chatList is TdApi.ChatListArchive
                announce(if (isArchive) "Attic" else "Ada", id = if (isArchive) 2 else 1, request.chatList)
                TdResult.Success(TdApi.Ok())
            } else {
                TdResult.Failure(TdError(404, "Not Found"))
            }
        }
    }

    private val titles get() = offered.chats.map { it.title }

    @Test
    fun `a complete list gives way to the next one, until all are complete`() =
        runTest {
            answerPages()
            val pickable = pickable()

            pickable.loadMoreIn(this)
            assertEquals(listOf("Ada"), titles)

            pickable.loadMoreIn(this)
            assertEquals(listOf("Ada", "Attic"), titles)

            repeat(2) { pickable.loadMoreIn(this) }
            assertEquals(4, client.sentOf<TdApi.LoadChats>().size)
        }

    @Test
    fun `a later list's chats wait until the ones before it are complete, so none is put above the user`() =
        runTest {
            answerPages()
            val pickable = pickable()
            announce("Old attic", id = 3, TdApi.ChatListArchive())

            pickable.loadMoreIn(this)
            assertEquals(listOf("Ada"), titles)

            pickable.loadMoreIn(this)
            assertEquals(listOf("Ada", "Old attic", "Attic"), titles)
        }

    @Test
    fun `a page that fails can be asked for again, and does not count as loaded`() =
        runTest {
            client.on(TdApi.LoadChats::class, TdResult.Failure(TdError(500, "Internal")))
            val pickable = pickable()
            pickable.loadMoreIn(this)
            assertEquals(OfferedChats(), offered)

            answerPages()
            pickable.loadMoreIn(this)

            assertEquals(listOf("Ada"), titles)
            assertEquals(OfferedChats.Load(pages = 1), offered.load)
        }

    @Test
    fun `a query is searched once it rests, and shows that it loads until its chats are found`() =
        runTest {
            client.on(TdApi.SearchChats::class, TdResult.Success(TdApi.Chats(1, longArrayOf(1))))
            client.on(TdApi.SearchChatsOnServer::class, TdResult.Success(TdApi.Chats(0, longArrayOf())))
            pickable()
            announce("Ada", id = 1)

            query.value = " ad"
            advanceTimeBy(PickableChats.DEBOUNCE_MILLIS - 1)
            assertTrue(client.sentOf<TdApi.SearchChats>().isEmpty())
            query.value = "ada "
            advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
            runCurrent()

            assertEquals(listOf("ada"), client.sentOf<TdApi.SearchChats>().map { it.query })
            assertEquals(listOf("Ada"), titles)
            assertEquals(OfferedChats.Load(isSearch = true), offered.load)
        }

    @Test
    fun `a failed search is an error while nothing was found`() =
        runTest {
            client.on(TdApi.SearchChats::class, TdResult.Failure(TdError(500, "Internal")))
            client.on(TdApi.SearchChatsOnServer::class, TdResult.Failure(TdError(500, "Internal")))
            pickable()

            query.value = "ada"
            advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
            runCurrent()

            assertTrue(offered.load.error is DomainError)
        }

    @Test
    fun `a picker keeps its chats until the next query's first answer, but none that gets locked`() =
        runTest {
            val answer = CompletableDeferred<TdApi.Chats>()
            client.on(TdApi.SearchChats::class) { TdResult.Success(answer.await()) }
            client.on(TdApi.SearchChatsOnServer::class, TdResult.Success(TdApi.Chats(0, longArrayOf())))
            answerPages()
            val locked = MutableStateFlow(emptySet<Long>())
            val pickable = pickable { offeredWith(picked = flowOf(emptySet()), hidden = locked) }
            announce("Alan", id = 3)
            pickable.loadMoreIn(this)

            query.value = "ada"
            advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
            runCurrent()
            assertEquals(setOf("Ada", "Alan"), titles.toSet())
            locked.value = setOf(3)
            runCurrent()
            assertEquals(listOf("Ada"), titles)
            locked.value = emptySet()

            answer.complete(TdApi.Chats(1, longArrayOf(1)))
            runCurrent()
            assertEquals(listOf("Ada"), titles)
            assertEquals(OfferedChats.Load(isSearch = true), offered.load)
        }

    @Test
    fun `a picker without chats says why its first page failed, until it is asked for again`() =
        runTest {
            client.on(TdApi.LoadChats::class, TdResult.Failure(TdError(500, "Internal")))
            val pickable = pickable { offeredWith(picked = flowOf(emptySet()), hidden = flowOf(emptySet())) }
            pickable.loadMoreIn(this)
            assertTrue(offered.load.error is DomainError)

            answerPages()
            pickable.loadMoreIn(this)

            assertEquals(listOf("Ada"), titles)
            assertEquals(OfferedChats.Load(pages = 1), offered.load)
        }
}
