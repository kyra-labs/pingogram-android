package dev.kyralabs.pingogram.feature.chat.ui.topics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.ForumReads
import dev.kyralabs.pingogram.core.data.repository.TdlibForumTopicRepository
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.FORUM_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.NOW
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumChat
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.chat.ui.search.FakeGroupInfoRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

/**
 * The topic list of [ForumTopicsViewModel] while Telegram takes long, on the app's own repository: it loads for as long
 * as the request runs, whoever left meanwhile, "Try again" asks once more, and "No connection" is said only offline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ForumTopicsLoadingTest {
    private val client = FakeTdlibClient()
    private val chats = FakeChatRepository().apply { setChats(forumChat) }
    private val users = FakeUserRepository().apply { myUserId.value = ME }
    private val isOffline = MutableStateFlow(false)
    private val pages = ViewModelStore()

    /** The answers of the list's requests, in the order they were sent. */
    private val answers = List(REQUESTS) { CompletableDeferred<TdResult<TdApi.ForumTopics>>() }

    private val sent get() = client.sentOf<TdApi.GetForumTopics>().size

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        client.on(TdApi.GetForumTopics::class) { answers[sent - 1].await() }
    }

    @AfterEach
    fun tearDown() {
        pages.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.repository() =
        TdlibForumTopicRepository(client, backgroundScope, ForumReads(client, chats, backgroundScope))

    /** The topic list, opened and shown. */
    private fun TestScope.opened(repository: TdlibForumTopicRepository = repository()): ForumTopicsViewModel {
        val viewModel =
            ForumTopicsViewModel(
                chatId = FORUM_CHAT,
                chatRepository = chats,
                repository = repository,
                groupInfoRepository = FakeGroupInfoRepository(),
                userRepository = users,
                savedStateHandle = SavedStateHandle(),
                clock = FakeWallClock(NOW),
                timePatterns = FakeTimePatterns(),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
                isOffline = isOffline,
            )
        pages.put("topics", viewModel)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val ForumTopicsViewModel.content get() = uiState.value.content

    private val ForumTopicsViewModel.shown get() = (content as TopicsContent.Content).topics.map { it.id }

    private fun TestScope.answer(
        request: Int,
        result: TdResult<TdApi.ForumTopics>,
    ) {
        answers[request].complete(result)
        runCurrent()
    }

    /** A page of [ids], the first of them General. */
    private fun page(
        vararg ids: Int,
        next: Int = 0,
    ) = TdResult.Success(
        TdApi.ForumTopics(ids.size + next, ids.map(::topic).toTypedArray(), next, next.toLong(), next),
    )

    private fun topic(id: Int) =
        TdApi.ForumTopic().apply {
            info =
                TdApi.ForumTopicInfo().apply {
                    chatId = FORUM_CHAT
                    forumTopicId = id
                    name = "Topic $id"
                    icon = TdApi.ForumTopicIcon(0, 0)
                    isGeneral = id == 1
                }
        }

    @Test
    fun `an answer after 45 seconds fills the list, which loads until then`() =
        runTest {
            val viewModel = opened()

            advanceTimeBy(45.seconds)
            assertEquals(TopicsContent.Loading, viewModel.content)
            answer(0, page(1, 5))

            assertEquals(listOf(1, 5), viewModel.shown)
            assertEquals(1, sent)
        }

    @Test
    fun `the page opened again waits for the request on its way`() =
        runTest {
            val repository = repository()
            opened(repository)
            advanceTimeBy(40.seconds)
            pages.clear()
            runCurrent()

            val viewModel = opened(repository)
            assertEquals(1, sent)
            answer(0, page(1, 5))

            assertEquals(listOf(1, 5), viewModel.shown)
        }

    @Test
    fun `Try again after 10 seconds asks once more, and the first answer fills the list`() =
        runTest {
            val viewModel = opened()
            advanceTimeBy(10.seconds)

            viewModel.onEvent(ForumTopicsEvent.Retry)
            runCurrent()
            assertEquals(2, sent)
            assertEquals(TopicsContent.Loading, viewModel.content)

            answer(0, page(1, 5))
            answer(1, page(1, 9))
            assertEquals(listOf(1, 5), viewModel.shown)
        }

    @Test
    fun `offline says No connection at once, and loads on with the same request once online`() =
        runTest {
            isOffline.value = true
            val viewModel = opened()
            assertEquals(TopicsContent.Error(DomainError.Network), viewModel.content)

            isOffline.value = false
            runCurrent()
            assertEquals(TopicsContent.Loading, viewModel.content)
            answer(0, page(1, 5))

            assertEquals(listOf(1, 5), viewModel.shown)
            assertEquals(1, sent)
        }

    @Test
    fun `online never says No connection, whatever Telegram's error says`() =
        runTest {
            val viewModel = opened()

            answer(0, TdResult.Failure(TdError(500, "Connection timeout")))

            assertTrue((viewModel.content as TopicsContent.Error).error is DomainError.Unknown)
        }

    @Test
    fun `the next page says No connection below the topics while offline`() =
        runTest {
            val viewModel = opened()
            answer(0, page(1, 5, next = 5))
            viewModel.onEvent(ForumTopicsEvent.NearEndChanged(true))
            runCurrent()
            assertTrue((viewModel.content as TopicsContent.Content).isLoadingMore)

            isOffline.value = true
            runCurrent()

            val content = viewModel.content as TopicsContent.Content
            assertEquals(DomainError.Network, content.moreError)
            assertEquals(false, content.isLoadingMore)
        }

    private companion object {
        /** More than any test sends. */
        const val REQUESTS = 4
    }
}
