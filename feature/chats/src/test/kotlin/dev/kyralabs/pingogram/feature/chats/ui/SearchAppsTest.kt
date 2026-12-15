package dev.kyralabs.pingogram.feature.chats.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.FoundChats
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeLocalChatNamesRepository
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.ME
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.NOW
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.chat
import dev.kyralabs.pingogram.feature.chats.ui.FakeSearchRepository.Companion.found
import dev.kyralabs.pingogram.feature.chats.ui.SearchViewModel.Companion.DEBOUNCE_MILLIS
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * Global search's Apps tab ([SearchFilter.Apps]): the user's bots and the popular apps before anything is typed, the
 * popular apps' pages and their failures, and bots only once a query is typed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchAppsTest {
    private val search = FakeSearchRepository()
    private val users = FakeUserRepository().apply { myUserId.value = ME }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A view model on the Apps tab that typed [query], collected as by the screen. */
    private fun TestScope.apps(query: String = ""): SearchViewModel {
        val viewModel =
            SearchViewModel(
                savedStateHandle = SavedStateHandle(),
                searchRepository = search,
                userRepository = users,
                groupRepository = FakeGroupRepository(),
                chatLock = FakeChatLockRepository(),
                localChatNames = FakeLocalChatNamesRepository(),
                chatRepository = FakeChatRepository(),
                clock = FakeWallClock(NOW),
                timePatterns = FakeTimePatterns(),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.onEvent(SearchEvent.FilterChanged(SearchFilter.Apps))
        viewModel.onEvent(SearchEvent.QueryChanged(query))
        advanceTimeBy(DEBOUNCE_MILLIS + 1)
        runCurrent()
        return viewModel
    }

    private fun TestScope.send(
        viewModel: SearchViewModel,
        event: SearchEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    private val SearchViewModel.results get() = uiState.value.content as SearchContent.Results

    private fun SearchSection<SearchChatItem>.ids() = (this as SearchSection.Items).items.map { it.id }

    private fun page(
        vararg chats: Chat,
        next: String? = null,
    ) = Outcome.Success(FoundChats(chats.toList().toImmutableList(), next))

    @Test
    fun `without a query it lists the user's apps, then popular ones not among them`() =
        runTest {
            search.onApps = { found(chat(3), chat(4)) }
            search.onPopularApps = { page(chat(4), chat(5)) }

            val viewModel = apps()

            assertEquals(listOf("apps"), search.callsOf("apps"))
            assertEquals(listOf("popularApps:"), search.callsOf("popularApps"))
            assertTrue(search.callsOf("chats").isEmpty())
            assertTrue(search.callsOf("public").isEmpty())
            val results = viewModel.results
            assertEquals(SearchFilter.Apps, results.filter)
            assertEquals(listOf(3L, 4L), results.chats.ids())
            assertEquals(listOf(5L), results.global.ids())
            assertFalse(results.canLoadMore)
        }

    @Test
    fun `popular apps load the next page near the list's end, one at a time, without repeats`() =
        runTest {
            search.onPopularApps = { offset ->
                if (offset.isEmpty()) page(chat(5), next = "o2") else page(chat(5), chat(6))
            }
            val viewModel = apps()
            assertTrue(viewModel.results.canLoadMore)

            send(viewModel, SearchEvent.LoadMore)
            send(viewModel, SearchEvent.LoadMore)

            assertEquals(listOf("popularApps:", "popularApps:o2"), search.callsOf("popularApps"))
            assertEquals(listOf(5L, 6L), viewModel.results.global.ids())
            assertFalse(viewModel.results.canLoadMore)
        }

    @Test
    fun `a failed page keeps the apps found, and retry loads it again`() =
        runTest {
            search.onPopularApps = { offset ->
                if (offset.isEmpty()) page(chat(5), next = "o2") else Outcome.Failure(DomainError.Network)
            }
            val viewModel = apps()
            send(viewModel, SearchEvent.LoadMore)
            assertEquals(DomainError.Network, viewModel.results.globalMore.error)
            assertEquals(listOf(5L), viewModel.results.global.ids())

            send(viewModel, SearchEvent.LoadMore)
            assertEquals(2, search.callsOf("popularApps").size)

            search.onPopularApps = { page(chat(6)) }
            send(viewModel, SearchEvent.Retry)

            assertEquals(listOf("popularApps:", "popularApps:o2", "popularApps:o2"), search.callsOf("popularApps"))
            assertEquals(listOf(5L, 6L), viewModel.results.global.ids())
            assertEquals(NextPage(), viewModel.results.globalMore)
        }

    @Test
    fun `apps that cannot be listed fail, and retry lists them again`() =
        runTest {
            search.onApps = { Outcome.Failure(DomainError.Network) }
            search.onPopularApps = { Outcome.Failure(DomainError.Network) }
            val viewModel = apps()
            assertEquals(SearchSection.Failed(DomainError.Network), viewModel.results.chats)
            assertEquals(SearchSection.Failed(DomainError.Network), viewModel.results.global)

            search.onApps = { found(chat(3)) }
            search.onPopularApps = { page(chat(5)) }
            send(viewModel, SearchEvent.Retry)

            assertEquals(listOf(3L), viewModel.results.chats.ids())
            assertEquals(listOf(5L), viewModel.results.global.ids())
        }

    @Test
    fun `a query searches the user's bots, then public ones, with the bot filter`() =
        runTest {
            search.onSearchChats = { flowOf(found(chat(3))) }
            search.onSearchPublicChats = { found(chat(5)) }

            val viewModel = apps("game")

            assertEquals(listOf("chats:game:Bots"), search.callsOf("chats"))
            assertEquals(listOf("public:game:Bots"), search.callsOf("public"))
            assertEquals(listOf(3L), viewModel.results.chats.ids())
            assertEquals(listOf(5L), viewModel.results.global.ids())
            assertFalse(viewModel.results.canLoadMore)
        }
}
