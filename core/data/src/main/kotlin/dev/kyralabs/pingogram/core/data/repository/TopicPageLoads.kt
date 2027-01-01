package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

/**
 * The pages of forums' topics on their way, each shared by everyone who waits for it. TDLib answers only once it has
 * caught up with the forum, which can take minutes, and a new request waits for the same: so a request runs in [scope],
 * the account's, with no time limit, whoever leaves. A retry sends a second one once the first has had no answer for
 * [LATE_AFTER]; the first page of the two counts, an error only once no request is left. A forum has at most
 * [MAX_REQUESTS] on their way, whatever their pages.
 */
internal class TopicPageLoads(
    scope: CoroutineScope,
) {
    private val requestScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))

    private val loads = ConcurrentHashMap<TopicPage, Load>()

    /** Each forum's free places for a request. */
    private val places = ConcurrentHashMap<Long, Semaphore>()

    /**
     * Waits for [page], which [request] asks TDLib for and stores, unless it is on its way already; [isRetry] sends
     * [request] once more if that takes long.
     */
    suspend fun load(
        page: TopicPage,
        isRetry: Boolean,
        request: suspend () -> Outcome<Unit>,
    ): Outcome<Unit> {
        var added: Request? = null
        val load =
            checkNotNull(
                loads.compute(page) { _, current ->
                    val load = current ?: Load()
                    if (current == null || (isRetry && load.takesAnother())) {
                        added = newRequest(page.chatId, request).also { load.requests += it }
                    }
                    load
                },
            ) { "compute never maps a load to null here" }
        // Outside the map's lock, which the request takes as it ends: at once if the account has closed.
        added?.let { new ->
            new.job.invokeOnCompletion { end(page, load, new) }
            new.job.start()
        }
        return load.outcome.await()
    }

    /** Waits for the pages of forum [chatId] on their way now, whether they come or fail. */
    suspend fun join(chatId: Long) =
        loads.filterKeys { it.chatId == chatId }.values.forEach { load -> load.outcome.await() }

    /** Ends every request, as TDLib closed: an answer after that belongs to no list. */
    fun stop() = requestScope.coroutineContext.cancelChildren()

    /** [request], not started yet; it waits for a free place. */
    private fun newRequest(
        chatId: Long,
        request: suspend () -> Outcome<Unit>,
    ): Request {
        val added = Request()
        added.job =
            requestScope.launch(start = CoroutineStart.LAZY) {
                places.computeIfAbsent(chatId) { Semaphore(MAX_REQUESTS) }.withPermit {
                    val timer =
                        launch {
                            delay(LATE_AFTER)
                            added.isLate = true
                        }
                    added.outcome = request()
                    timer.cancel()
                }
            }
        return added
    }

    /** [request] ended: with it [load], if it brought the page or was the last one. */
    private fun end(
        page: TopicPage,
        load: Load,
        request: Request,
    ) {
        var isDone = false
        loads.computeIfPresent(page) { _, entry ->
            if (entry === load) {
                load.requests -= request
                isDone = request.outcome is Outcome.Success || load.requests.isEmpty()
            }
            entry.takeUnless { isDone }
        }
        if (isDone) load.outcome.complete(request.outcome)
    }

    /** A page on its way; [requests] change only under its page's lock in [loads]. */
    private class Load {
        val requests = mutableListOf<Request>()
        val outcome = CompletableDeferred<Outcome<Unit>>()

        fun takesAnother() = requests.size < MAX_REQUESTS && requests.all { it.isLate }
    }

    private class Request {
        lateinit var job: Job

        /** TDLib's answer; until then, that the account closed first. */
        @Volatile
        var outcome: Outcome<Unit> = Outcome.Failure(DomainError.Unauthorized)

        /** Whether TDLib has not answered it for [LATE_AFTER]. */
        @Volatile
        var isLate = false
    }

    private companion object {
        /** As for a conversation's messages ([HistoryLoads]): less than the 10 seconds before "Try again" shows. */
        val LATE_AFTER = 8.seconds

        const val MAX_REQUESTS = 2
    }
}

/** The page of forum [chatId]'s topics that starts at [from]. */
internal data class TopicPage(
    val chatId: Long,
    val from: PageOffsets,
)
