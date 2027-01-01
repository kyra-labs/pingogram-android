package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ForumTopic
import dev.kyralabs.pingogram.core.domain.model.ForumTopicList
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/**
 * A forum's topics while TDLib takes long to answer, as it does until it has caught up with the forum: one request for
 * everyone who waits, whose answer counts however late it comes, and a second one only for a "Try again".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TopicPageLoadsTest {
    private val client = FakeTdlibClient()

    /** The answers of the forum's requests, in the order they were sent; each request waits for its own. */
    private val answers = List(REQUESTS) { CompletableDeferred<TdResult<TdApi.ForumTopics>>() }

    private val sent get() = client.sentOf<TdApi.GetForumTopics>().size

    init {
        client.on(TdApi.GetForumTopics::class) { answers[sent - 1].await() }
    }

    /** A repository in an account's scope, which a test may cancel. */
    private fun TestScope.repository(
        account: CoroutineScope = backgroundScope + Job(backgroundScope.coroutineContext.job),
    ): TdlibForumTopicRepository {
        val chats = TdlibChatRepository(client, account, StandardTestDispatcher(testScheduler), OpenChats())
        return TdlibForumTopicRepository(client, account, ForumReads(client, chats, account))
    }

    /** The page's topics as a screen observes them, each list it was given. */
    private fun TestScope.page(repository: TdlibForumTopicRepository): List<ForumTopicList> {
        val lists = mutableListOf<ForumTopicList>()
        backgroundScope.launch { repository.topics(FORUM).collect { lists += it } }
        runCurrent()
        return lists
    }

    private fun topics(
        vararg topics: TdApi.ForumTopic,
        next: Int = 0,
    ) = TdResult.Success(TdApi.ForumTopics(topics.size + next, arrayOf(*topics), next, next.toLong(), next))

    private val firstPage = topics(topic(GENERAL, last = 10), topic(5, last = 50))

    @Test
    fun `an answer after 45 seconds fills the page and the chat list's row`() =
        runTest {
            val repository = repository()
            val page = page(repository)
            var row: List<ForumTopic>? = null
            backgroundScope.launch { repository.recentTopics(FORUM, flowOf(0)).collect { row = it } }
            val loading = async { repository.loadMore(FORUM) }

            advanceTimeBy(45.seconds)
            assertTrue(loading.isActive)
            answers[0].complete(firstPage)
            runCurrent()

            assertEquals(Outcome.Success(Unit), loading.await())
            assertEquals(listOf(GENERAL, 5), page.last().topics.map { it.id })
            assertEquals(listOf(5, GENERAL), row?.map { it.id })
            assertEquals(1, sent)
        }

    @Test
    fun `ten new unread counts while the first page is on its way send one request`() =
        runTest {
            val repository = repository()
            val unread = MutableStateFlow(1)
            var row: List<ForumTopic>? = null
            backgroundScope.launch { repository.recentTopics(FORUM, unread).collect { row = it } }

            repeat(10) {
                advanceTimeBy(1.seconds)
                unread.value++
            }
            runCurrent()
            assertEquals(1, sent)

            // The newest count, 11, is what the loaded topics are held against: no further page to load.
            answers[0].complete(topics(topic(GENERAL, last = 10), topic(5, last = 50, unread = 11), next = 5))
            runCurrent()
            assertEquals(listOf(5, GENERAL), row?.map { it.id })
            assertEquals(1, sent)
        }

    @Test
    fun `a page that failed is not asked for again by the unread counts that came meanwhile`() =
        runTest {
            val unread = MutableStateFlow(1)
            val repository = repository()
            backgroundScope.launch { repository.recentTopics(FORUM, unread).collect {} }
            runCurrent()
            unread.value = 2
            runCurrent()

            answers[0].complete(TdResult.Failure(TdError(500, "INTERNAL")))
            runCurrent()

            assertEquals(1, sent)
        }

    @Test
    fun `leaving the page and coming back waits for the request on its way`() =
        runTest {
            val repository = repository()
            val left = launch { repository.loadMore(FORUM) }
            advanceTimeBy(40.seconds)
            left.cancel()
            runCurrent()

            val back = async { repository.loadMore(FORUM) }
            runCurrent()
            assertEquals(1, sent)
            answers[0].complete(firstPage)

            assertEquals(Outcome.Success(Unit), back.await())
            assertEquals(listOf(GENERAL, 5), page(repository).last().topics.map { it.id })
        }

    @Test
    fun `Try again after 10 seconds sends a second request, and the first answer fills the list once`() =
        runTest {
            val repository = repository()
            val page = page(repository)
            val loading = async { repository.loadMore(FORUM) }
            advanceTimeBy(10.seconds)

            val retry = async { repository.loadMore(FORUM, isRetry = true) }
            runCurrent()
            assertEquals(2, sent)
            answers[0].complete(firstPage)
            runCurrent()
            answers[1].complete(topics(topic(GENERAL, last = 10), topic(9, last = 90)))
            runCurrent()

            assertEquals(Outcome.Success(Unit), loading.await())
            assertEquals(Outcome.Success(Unit), retry.await())
            assertEquals(listOf(emptyList(), listOf(GENERAL, 5)), page.map { list -> list.topics.map { it.id } })
        }

    @Test
    fun `Try again soon after the request was sent waits for its answer`() =
        runTest {
            val repository = repository()
            backgroundScope.launch { repository.loadMore(FORUM) }
            advanceTimeBy(7.seconds)

            backgroundScope.launch { repository.loadMore(FORUM, isRetry = true) }
            advanceTimeBy(60.seconds)

            assertEquals(1, sent)
        }

    @Test
    fun `an error waits for the other request's answer`() =
        runTest {
            val repository = repository()
            val loading = async { repository.loadMore(FORUM) }
            advanceTimeBy(10.seconds)
            backgroundScope.launch { repository.loadMore(FORUM, isRetry = true) }
            runCurrent()

            answers[0].complete(TdResult.Failure(TdError(500, "INTERNAL")))
            runCurrent()
            assertTrue(loading.isActive)
            answers[1].complete(TdResult.Failure(TdError(429, "Too Many Requests: retry after 30")))

            assertEquals(Outcome.Failure(DomainError.FloodWait(30)), loading.await())
        }

    @Test
    fun `a forum has at most two requests on their way, the next page's among them`() =
        runTest {
            val repository = repository()
            repeat(4) {
                backgroundScope.launch { repository.loadMore(FORUM, isRetry = true) }
                advanceTimeBy(10.seconds)
            }
            assertEquals(2, sent)

            answers[0].complete(topics(topic(GENERAL, last = 10), topic(5, last = 50), next = 5))
            runCurrent()
            repeat(2) {
                backgroundScope.launch { repository.loadMore(FORUM, isRetry = true) }
                advanceTimeBy(10.seconds)
            }
            // The next page's, and the first page's second one, which nobody waits for any more.
            assertEquals(3, sent)

            answers[1].complete(firstPage)
            runCurrent()
            assertEquals(4, sent)
        }

    @Test
    fun `logging out ends the requests, and a later answer fills no list`() =
        runTest {
            val repository = repository()
            val loading = async { repository.loadMore(FORUM) }
            runCurrent()

            client.emitAuthorizationState(TdApiFixtures.closed())
            runCurrent()
            assertEquals(Outcome.Failure(DomainError.Unauthorized), loading.await())
            answers[0].complete(firstPage)
            runCurrent()

            assertEquals(emptyList<ForumTopic>(), page(repository).last().topics)
        }

    @Test
    fun `closing the account ends the requests`() =
        runTest {
            val account = CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext.job))
            val repository = repository(account)
            val loading = async { repository.loadMore(FORUM) }
            runCurrent()

            account.cancel()
            runCurrent()

            assertEquals(Outcome.Failure(DomainError.Unauthorized), loading.await())
            assertEquals(
                emptyList<Job>(),
                account.coroutineContext.job.children
                    .toList(),
            )
        }

    private companion object {
        /** More than any test sends. */
        const val REQUESTS = 6
    }
}
