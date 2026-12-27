package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.data.repository.HistoryPage.Kind
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the loads of [TdlibMessageRepository] on the windows of [store]: one load of a history at a time ([chatLocks]),
 * each owning the window's [HistoryWindow.loadId] until it ends, so the changes that arrive meanwhile are applied again
 * to its page; and every caller that asks for a load while it runs or waits shares it ([loads]). Loads run in [scope],
 * the application's, so a caller that leaves does not cancel one for the others waiting for it. Once every caller has
 * left, a load still waiting for its turn never runs: fast taps through search results load the first and the last one
 * tapped, not each in between. One that runs keeps its turn until it ends, as TDLib could not cancel the request
 * anyway, and still ends up in the window, for a conversation opened again. It never replaces messages someone observes,
 * though ([HistoryWindow.finishingLoad]). That is decided as its page comes ([keepIfAwaited]), so whoever asks for it
 * again before then gets it. Only a prefetch's ([load] with `cancellable`) stops once left, unless another caller had
 * joined it: the window then stays as it was.
 *
 * A load that hangs, as on a proxy that swallows an answer, is given up after [LATE_AFTER] once another one is asked
 * for or waits behind it and nobody but a prefetch waits for it any more: "Try again" and a conversation opened anew,
 * which left it, ask TDLib anew, whatever it answers the old load later. While someone waits for it, the others wait
 * for their turn, so nobody gets the end of a load that was not theirs.
 */
internal class HistoryLoads(
    private val store: UpdateStore<HistoryCache>,
    private val scope: CoroutineScope,
) {
    /** The loads running or waiting, which concurrent calls of the same load share. */
    private val loads = ConcurrentHashMap<LoadKey, Running>()

    /** One load of a history at a time. */
    private val chatLocks = ConcurrentHashMap<HistoryKey, Mutex>()

    /** Tells loads apart, across evictions and TDLib restarts. */
    private val loadIds = AtomicLong()

    /**
     * Runs load [key] once for every caller that asks while it runs or waits, after the other loads of its history,
     * merging the page [fetch] answers for the window: null when there is nothing to load. The window stays in memory
     * until the load ends, whatever else is observed, so a success means that it has the page; nobody observing it, it
     * can go after that. A caller that leaves as the last one stops the load while it waits; a [cancellable] one also
     * while it runs, if no other caller has joined it.
     */
    suspend fun load(
        key: LoadKey,
        cancellable: Boolean = false,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Outcome<Unit> {
        loads.keys.filter { it.history == key.history }.forEach(::giveUpLate)
        val running = join(key, cancellable, fetch)
        running.load.start()
        return try {
            running.load.await()
        } catch (_: GivenUp) {
            // Only a prefetch waited for it: as if its request had timed out.
            Outcome.Failure(DomainError.Network)
        } finally {
            leave(key, running, cancellable)
        }
    }

    /** Stops load [key] if it hangs and nobody but a prefetch waits for it. */
    private fun giveUpLate(key: LoadKey) {
        var givenUp: Running? = null
        loads.computeIfPresent(key) { _, running ->
            givenUp = running.takeIf { it.isLate && it.waiting == 0 }
            running.takeIf { givenUp == null }
        }
        // Out of the map by now, as in [leave].
        givenUp?.load?.cancel(GivenUp())
    }

    /** Whether someone waits for another load of the history of [key], which waits for this one to end. */
    private fun holdsUpOthers(key: LoadKey): Boolean =
        loads.any { (other, running) -> other != key && other.history == key.history && running.waiting > 0 }

    /** Load [key] running or waiting, or a new one, with one more caller; never one that [leave] stops. */
    private fun join(
        key: LoadKey,
        cancellable: Boolean,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Running =
        checkNotNull(
            loads.compute(key) { _, current ->
                (current ?: newLoad(key, fetch)).also { running ->
                    running.callers++
                    if (!cancellable) {
                        running.waiting++
                        running.joined = true
                    }
                }
            },
        ) { "compute never maps a load to null here" }

    /** One caller of [running] less, stopping it if that was the last one and it need not run on ([load]). */
    private fun leave(
        key: LoadKey,
        running: Running,
        cancellable: Boolean,
    ) {
        var stops = false
        // Nothing to do for a load that has ended, which has left the map by itself.
        loads.computeIfPresent(key) { _, entry ->
            if (entry === running) {
                running.callers--
                if (!cancellable) running.waiting--
                stops = running.callers == 0 && !(running.started && running.joined)
            }
            entry.takeUnless { stops }
        }
        // Out of the map by now, so nobody joins it, and out of its lock, which the load takes as it ends.
        if (stops) {
            running.load.cancel()
        } else if (running.isLate && holdsUpOthers(key)) {
            giveUpLate(key)
        }
    }

    /**
     * Tells whether someone, not counting a prefetch, waits for load [key], [running], whose page has come. If nobody
     * does, it leaves [loads] in the same step: the page may be dropped, so whoever asks for it from now on starts a
     * new load.
     */
    private fun keepIfAwaited(
        key: LoadKey,
        running: Running,
    ): Boolean {
        var isAwaited = false
        loads.computeIfPresent(key) { _, entry ->
            if (entry === running) isAwaited = running.waiting > 0
            entry.takeUnless { it === running && !isAwaited }
        }
        return isAwaited
    }

    /** Load [key], lazy so it cannot finish, and remove itself, before it is in [loads]. */
    private fun newLoad(
        key: LoadKey,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Running {
        val running = Running()
        running.load =
            scope.async(start = CoroutineStart.LAZY) {
                try {
                    chatLocks.computeIfAbsent(key.history) { Mutex() }.withLock {
                        running.started = true
                        val timer =
                            launch {
                                delay(LATE_AFTER)
                                running.isLate = true
                                if (holdsUpOthers(key)) giveUpLate(key)
                            }
                        loadPage(key, running, fetch).also { timer.cancel() }
                    }
                } finally {
                    // Unless a newer load took its place after this one was stopped.
                    loads.computeIfPresent(key) { _, entry -> entry.takeUnless { it === running } }
                }
            }
        return running
    }

    private suspend fun loadPage(
        key: LoadKey,
        running: Running,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Outcome<Unit> {
        val history = key.history
        val loadId = loadIds.incrementAndGet()
        store.update { cache -> cache.startingLoad(history, loadId) }
        // Gone only if TDLib closed in between.
        val window =
            store.state.value.windows[history]
                ?.takeIf { it.loadId == loadId }
        var page: Outcome<HistoryPage?>? = null
        try {
            page = if (window == null) Outcome.Success(null) else fetch(window)
        } finally {
            // A stopped load ends with nothing, so the window takes changes again as before.
            val isAwaited = keepIfAwaited(key, running)
            store.update { cache -> cache.finishingLoad(history, loadId, page?.getOrNull(), isAwaited) }
        }
        return page.map {}
    }

    /** A load running or waiting; [callers], [waiting] and [joined] change only under its key's lock in [loads]. */
    private class Running {
        lateinit var load: Deferred<Outcome<Unit>>

        /** The callers waiting for it. */
        var callers = 0

        /** Those of them that are no prefetch: a conversation, the home screen widget. */
        @Volatile
        var waiting = 0

        /** Whether a caller other than a prefetch has waited for it. */
        var joined = false

        /** Whether its turn has come: until then it has sent nothing. */
        @Volatile
        var started = false

        /** Whether TDLib has not answered it for [LATE_AFTER]. */
        @Volatile
        var isLate = false
    }

    /** Stops a late load nobody but a prefetch waits for. */
    private class GivenUp : CancellationException("A new load took its turn")

    private companion object {
        /**
         * How long a load that nobody waits for any more keeps its turn: a little less than the ten seconds or so after
         * which someone gives up on a conversation that loads, and opens it again.
         */
        val LATE_AFTER = 8.seconds
    }
}

/** What a load does, which with the history (and the message of [LoadKind.Around]) tells loads to share apart. */
internal enum class LoadKind {
    Older,
    Newer,
    Around,
    Newest,
}

internal data class LoadKey(
    val history: HistoryKey,
    val kind: LoadKind,
    val messageId: Long = 0,
)

/**
 * The pages of a history as TDLib answers them, as `docs/PERFORMANCE.md` §3 says: a chat's (`getChatHistory`) first
 * only what TDLib has locally, then, when that is not enough, from the server; a forum topic's first those among the
 * forum's local ones ([LocalTopicPages]), then the server's (`getForumTopicHistory`); a message thread's
 * (`getMessageThreadHistory`) as TDLib answers them, which takes the server. Whether a page reaches the newest message
 * comes from the last message of the chat, topic or thread ([HistoryEnd]), which no page waits for before it is asked
 * for.
 *
 * @param knownLastMessageId the last message of a topic or thread as the app knows it already; null if it does not.
 */
internal class HistoryPages(
    private val client: TdlibClient,
    private val knownLastMessageId: (HistoryKey) -> Long? = { null },
) {
    /** What TDLib has on the device of a topic. */
    val localTopics = LocalTopicPages(client, knownLastMessageId)

    /**
     * The newest messages, replacing the window: those TDLib has locally, else the server's, where none means that the
     * chat has none.
     */
    suspend fun newest(
        key: HistoryKey,
        fill: Boolean = false,
    ): Outcome<HistoryPage> =
        key.localPage { newest(key.chatId, it) } ?: localFirst(
            key,
            fromMessageId = 0,
            offset = 0,
            accept = { it.isNotEmpty() },
            fill = fill,
        ).map { (messages, local) ->
            val reachedStart = !local && messages.isEmpty()
            HistoryPage(messages, Kind.Replacing, reachedStart = reachedStart, reachedEnd = true)
        }

    /**
     * The messages before [fromMessageId]: those TDLib has locally, else the server's. TDLib can answer with fewer
     * messages than asked although there are more; only none from the server means that there are none.
     */
    suspend fun older(
        key: HistoryKey,
        fromMessageId: Long,
    ): Outcome<HistoryPage> =
        // Offset 0: from fromMessageId itself on, which is loaded already.
        key.localPage { older(key.chatId, it, fromMessageId) } ?: localFirst(
            key,
            fromMessageId,
            offset = 0,
            accept = { page -> page.any { it.id < fromMessageId } },
        ).map { (messages, local) ->
            val older = messages.filter { it.id < fromMessageId }
            HistoryPage(older, Kind.Older, reachedStart = !local && older.isEmpty())
        }

    /**
     * The messages after [fromMessageId]: those TDLib has locally, else the server's; the window then reaches the
     * newest message when they include the chat's last one, or when the server has none.
     */
    suspend fun newer(
        key: HistoryKey,
        fromMessageId: Long,
    ): Outcome<HistoryPage> =
        key.localPage { newer(key.chatId, it, fromMessageId) } ?: whileFindingEnd(key) { end ->
            localFirst(
                key,
                fromMessageId,
                offset = -PAGE_SIZE,
                accept = { page -> page.any { it.id > fromMessageId } },
            ).map { (messages, local) ->
                val newer = messages.filter { it.id > fromMessageId }
                val reachedEnd = (!local && newer.isEmpty()) || end.isIn(newer, hasRoom = newer.size < PAGE_SIZE)
                HistoryPage(newer, Kind.Newer, reachedEnd = reachedEnd)
            }
        }

    /**
     * A page around [messageId], [AROUND_NEWER] of it newer, replacing the window: TDLib's local messages when they
     * hold it or lie on both sides of it, else the server's. It reaches the newest message when it includes the chat's
     * last one; the start when the server has no messages there at all (an empty chat), and around the message that
     * starts a thread, before which the thread has none.
     */
    suspend fun around(
        key: HistoryKey,
        messageId: Long,
        fill: Boolean = false,
    ): Outcome<HistoryPage> {
        val spans = { page: List<Message> ->
            page.any { it.id == messageId } || (page.any { it.id < messageId } && page.any { it.id > messageId })
        }
        return key.localPage { around(key.chatId, it, messageId) } ?: whileFindingEnd(key) { end ->
            localFirst(key, messageId, offset = -AROUND_NEWER, accept = spans, fill = fill)
                .map { (messages, local) ->
                    val empty = !local && messages.isEmpty()
                    val atStart = key.topic is MessageTopic.Thread && messageId <= key.topic.threadId
                    val hasRoom = messages.count { it.id > messageId } < AROUND_NEWER
                    val reachedEnd = empty || end.isIn(messages, hasRoom)
                    HistoryPage(messages, Kind.Replacing, reachedStart = empty || atStart, reachedEnd = reachedEnd)
                }
        }
    }

    /** The [page] of a forum topic that is on the device; null for the others, and where too little of it is. */
    private suspend fun HistoryKey.localPage(
        page: suspend LocalTopicPages.(MessageTopic.Forum) -> HistoryPage?,
    ): Outcome<HistoryPage>? = (topic as? MessageTopic.Forum)?.let { localTopics.page(it) }?.let { Outcome.Success(it) }

    /**
     * The page [load] brings, with the end of the history [key] found meanwhile. Nothing waits for the end longer than
     * the page needs it.
     */
    private suspend fun whileFindingEnd(
        key: HistoryKey,
        load: suspend (HistoryEnd) -> Outcome<HistoryPage>,
    ): Outcome<HistoryPage> =
        coroutineScope {
            val end = HistoryEnd(key, this)
            try {
                load(end)
            } finally {
                end.stop()
            }
        }

    /**
     * Where the history [key] ends, for the page being loaded: at the last message the app knows of the topic, else at
     * the one TDLib gives, asked for in [scope] at the same time as the page: a chat's comes from TDLib's memory
     * (`getChat`), a topic's or thread's from the server.
     */
    private inner class HistoryEnd(
        private val key: HistoryKey,
        scope: CoroutineScope,
    ) {
        private val known = if (key.topic == null) null else knownLastMessageId(key)

        private val asked =
            if (known == null) scope.async(start = CoroutineStart.UNDISPATCHED) { lastMessageId(key) } else null

        /**
         * Whether [page], newest first, holds the end. The known last message can be an old one, of a forum seen a
         * while ago: it is the end only when nothing came after it on a page that had [hasRoom] for more; otherwise
         * TDLib tells.
         */
        suspend fun isIn(
            page: List<Message>,
            hasRoom: Boolean,
        ): Boolean {
            val newest = page.firstOrNull()?.id
            return when {
                known == null || newest == null -> page.reaches(asked?.await() ?: lastMessageId(key))

                newest < known -> false

                // Known by now: a message that came while the page loaded.
                hasRoom && (newest == known || newest == knownLastMessageId(key)) -> true

                else -> page.reaches(lastMessageId(key))
            }
        }

        fun stop() {
            asked?.cancel()
        }
    }

    /**
     * The history from [fromMessageId] with [offset]: a chat's first only what TDLib has locally, then, unless [accept]
     * takes that, from the server; a topic's from the server; with whether the answer is the local one.
     */
    private suspend fun localFirst(
        key: HistoryKey,
        fromMessageId: Long,
        offset: Int,
        accept: (List<Message>) -> Boolean,
        fill: Boolean = false,
    ): Outcome<Pair<List<Message>, Boolean>> {
        // TDLib has no local answer for a topic's or thread's history alone: it asks the server each time.
        val local = if (key.topic == null) fetch(key, fromMessageId, offset, onlyLocal = true) else null
        return when {
            local == null || (local is Outcome.Success && !accept(local.value)) -> {
                fetch(key, fromMessageId, offset, onlyLocal = false).map { it to false }
            }

            fill && local is Outcome.Success -> {
                Outcome.Success(filled(key, local.value) to true)
            }

            else -> {
                local.map { it to true }
            }
        }
    }

    /**
     * [page] with the older messages TDLib has locally after it, read on until about a screenful ([SCREENFUL]) or until
     * TDLib has no older one: its first local answer often holds a single message.
     */
    private suspend fun filled(
        key: HistoryKey,
        page: List<Message>,
    ): List<Message> {
        var messages = page
        var reads = 0
        var more = true
        while (more && messages.size < SCREENFUL && reads < MAX_FILL_READS) {
            reads++
            val oldestId = messages.last().id
            val older =
                (fetch(key, oldestId, offset = 0, onlyLocal = true) as? Outcome.Success)
                    ?.value
                    ?.filter { it.id < oldestId }
                    .orEmpty()
            more = older.isNotEmpty()
            messages = messages + older
        }
        return messages
    }

    /**
     * Up to a page of messages from [fromMessageId] (0: the newest) on, -[offset] of them newer than it, those the
     * history holds ([HistoryKey.holds]). td_api.tl allows null entries in the list.
     */
    private suspend fun fetch(
        key: HistoryKey,
        fromMessageId: Long,
        offset: Int,
        onlyLocal: Boolean,
    ): Outcome<List<Message>> {
        val request =
            when (val topic = key.topic) {
                null -> {
                    TdApi.GetChatHistory(key.chatId, fromMessageId, offset, PAGE_SIZE, onlyLocal)
                }

                is MessageTopic.Forum -> {
                    TdApi.GetForumTopicHistory(key.chatId, topic.topicId, fromMessageId, offset, PAGE_SIZE)
                }

                is MessageTopic.Thread -> {
                    TdApi.GetMessageThreadHistory(key.chatId, topic.threadId, fromMessageId, offset, PAGE_SIZE)
                }

                is MessageTopic.SavedMessages -> {
                    TdApi.GetSavedMessagesTopicHistory(topic.topicId, fromMessageId, offset, PAGE_SIZE)
                }

                is MessageTopic.DirectMessages -> {
                    TdApi.GetDirectMessagesChatTopicHistory(key.chatId, topic.topicId, fromMessageId, offset, PAGE_SIZE)
                }
            }
        return client.request(request).map { messages ->
            messages.messages
                .filterNotNull()
                .map { it.toMessage() }
                .filter(key::holds)
        }
    }

    /**
     * The id of the last message of the history, from TDLib's memory where it has it: the chat's, the topic's, the
     * thread's last reply or the Saved Messages topic's newest message; 0 when it has none, and [UNKNOWN_LAST_MESSAGE]
     * when it cannot be fetched, which no page reaches: a newer page from the server then tells.
     */
    private suspend fun lastMessageId(key: HistoryKey): Long {
        val lastId =
            when (val topic = key.topic) {
                null -> {
                    client.request(TdApi.GetChat(key.chatId)).map { it.lastMessage?.id ?: 0 }
                }

                is MessageTopic.Forum -> {
                    client.request(TdApi.GetForumTopic(key.chatId, topic.topicId)).map { it.lastMessage?.id ?: 0 }
                }

                is MessageTopic.Thread -> {
                    client
                        .request(TdApi.GetMessageThread(key.chatId, topic.threadId))
                        .map { it.replyInfo?.lastMessageId ?: 0 }
                }

                // td_api.tl has no getSavedMessagesTopic: the newest message of its history.
                is MessageTopic.SavedMessages -> {
                    client
                        .request(TdApi.GetSavedMessagesTopicHistory(topic.topicId, 0, 0, 1))
                        .map { it.messages.firstOrNull()?.id ?: 0 }
                }

                is MessageTopic.DirectMessages -> {
                    client
                        .request(TdApi.GetDirectMessagesChatTopic(key.chatId, topic.topicId))
                        .map { it.lastMessage?.id ?: 0 }
                }
            }
        return lastId.getOrNull() ?: UNKNOWN_LAST_MESSAGE
    }
}

/** Whether these messages include the chat's last message [lastMessageId], or anything newer (0: the chat has none). */
private fun List<Message>.reaches(lastMessageId: Long): Boolean = lastMessageId == 0L || any { it.id >= lastMessageId }

/** Messages per page, `docs/PERFORMANCE.md` §3. */
private const val PAGE_SIZE = 50

/**
 * How many of a page around a message are newer than it: enough for a few screens of unread messages below the first
 * one, with older ones above to scroll back to.
 */
private const val AROUND_NEWER = 30

/**
 * About a screenful of messages: a prefetched page reads on locally until it has this many ([HistoryPages.newest]), and
 * a topic's local page needs them ([LocalTopicPages]).
 */
internal const val SCREENFUL = 20

/** The most local reads a prefetched page adds, however few messages each brings. */
private const val MAX_FILL_READS = 5

/** A last message id no page reaches. */
private const val UNKNOWN_LAST_MESSAGE = Long.MAX_VALUE
