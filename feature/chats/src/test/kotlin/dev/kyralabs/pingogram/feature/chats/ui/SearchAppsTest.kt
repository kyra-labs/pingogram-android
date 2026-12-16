package dev.kyralabs.pingogram.feature.chats.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.FoundChats
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeCheckMainMiniApp
import dev.kyralabs.pingogram.core.testing.FakeLocalChatNamesRepository
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.ME
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.NOW
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.chat
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.user
import dev.kyralabs.pingogram.feature.chats.ui.FakeSearchRepository.Companion.found
import dev.kyralabs.pingogram.feature.chats.ui.SearchViewModel.Companion.DEBOUNCE_MILLIS
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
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
 * popular apps' pages and their failures, bots only once a query is typed, and an app's "Open", which opens its main
 * Mini App only where the shared check lets it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchAppsTest {
    private val search = FakeSearchRepository()
    private val users = FakeUserRepository().apply { myUserId.value = ME }
    private val checkMainMiniApp = FakeCheckMainMiniApp()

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
                checkMainMiniApp = checkMainMiniApp,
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

    private fun SearchSection<SearchChatItem>.miniAppBots() =
        (this as SearchSection.Items).items.map { it.miniAppBotId }

    private fun TestScope.effectsOf(viewModel: SearchViewModel): List<SearchEffect> {
        val effects = mutableListOf<SearchEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
        return effects
    }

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

    @Test
    fun `only the Apps tab offers Open, for bots with a main Mini App`() =
        runTest {
            users.setUsers(
                user(3, type = UserType.Bot).copy(hasMainMiniApp = true),
                user(4, type = UserType.Bot),
                user(5, type = UserType.Bot).copy(hasMainMiniApp = true),
            )
            search.onSearchChats = { flowOf(found(chat(3), chat(4))) }
            search.onSearchPublicChats = { found(chat(5)) }
            val viewModel = apps("game")
            assertEquals(listOf(3L, null), viewModel.results.chats.miniAppBots())
            assertEquals(listOf(5L), viewModel.results.global.miniAppBots())

            send(viewModel, SearchEvent.FilterChanged(SearchFilter.Chats))

            assertEquals(listOf(null, null), viewModel.results.chats.miniAppBots())
        }

    @Test
    fun `Open with Mini Apps off, as by default, says so and opens nothing`() =
        runTest {
            val viewModel = apps()
            val effects = effectsOf(viewModel)

            send(viewModel, SearchEvent.OpenMiniApp(chatId = 3, botUserId = 3))

            assertEquals(listOf(3L), checkMainMiniApp.asked)
            assertEquals(listOf<SearchEffect>(SearchEffect.MiniAppRefused(MiniAppCheck.MiniAppsOff)), effects)
        }

    @Test
    fun `Open opens the Mini App where the check lets it, titled with the bot's name`() =
        runTest {
            checkMainMiniApp.answer = MiniAppCheck.Open("Weather")
            val viewModel = apps()
            val effects = effectsOf(viewModel)

            send(viewModel, SearchEvent.OpenMiniApp(chatId = 3, botUserId = 3))

            val route = MiniAppRoute(3, 3, MiniAppRoute.SOURCE_MAIN, botName = "Weather")
            assertEquals(listOf<SearchEffect>(SearchEffect.OpenMiniApp(route)), effects)
        }
}
