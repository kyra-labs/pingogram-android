package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.error.toOutcome
import dev.kyralabs.pingogram.core.data.mapper.toForumTopic
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.data.mapper.toMessageContent
import dev.kyralabs.pingogram.core.data.mapper.toTdColor
import dev.kyralabs.pingogram.core.data.mapper.topicMuteFor
import dev.kyralabs.pingogram.core.data.mapper.withInfo
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.ForumTopic
import dev.kyralabs.pingogram.core.domain.model.ForumTopicList
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.TopicColor
import dev.kyralabs.pingogram.core.domain.repository.ForumTopicRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * [ForumTopicRepository] on TDLib's forum topics. Each forum someone observes has its loaded topics in memory
 * ([TopicCache]), kept warm for up to [MAX_CACHED_FORUMS] recently viewed unobserved forums so re-entering a forum
 * on a slow network shows its cached topics at once. Once evicted, a fresh observation loads from page one again.
 *
 * - **Pages** (`getForumTopics`, [PAGE_SIZE] topics from the offsets the page before gave) load one at a time per
 *   forum, shared by the callers that ask meanwhile, for as long as TDLib takes ([TopicPageLoads]).
 * - **Updates** of loaded topics: `updateForumTopicInfo` (name, icon, closed, hidden), `updateForumTopic` (pinned,
 *   read, mentions), a new message (`updateNewMessage`: the topic's last message, one more unread if incoming), a sent
 *   one getting its final id (`updateMessageSendSucceeded`) and an edited last message (`updateMessageContent`).
 * - **Fetched again** (`getForumTopic`), where no update says it all: a topic read up to another message (TDLib
 *   reports no unread count with it), one whose last message was deleted, and one TDLib reports that is not loaded (a
 *   new one). TDLib also reports each topic it gets, changed or not, just before its answer: those reports fetch
 *   nothing ([fetchIfOutdated]), or each answer would ask for the next, without an end.
 * - **Loaded again** (`getForumTopics`, [restore]): topics TDLib has dropped from its memory, which it does about a
 *   minute after the forum's messages were last used.
 * - **Managing** (`createForumTopic`, `editForumTopic`, `toggleForumTopicIsClosed`, `toggleForumTopicIsPinned`,
 *   `setPinnedForumTopics`, `deleteForumTopic`, `toggleGeneralForumTopicIsHidden`): TDLib's updates carry most
 *   changes back; what no update says is applied once TDLib took it: a new topic fetched, the pinned topics' new
 *   order, a deleted topic dropped. One function per change td_api.tl offers (hence `TooManyFunctions`).
 * - **Read**: while a screen of the forum is open ([topics], [topic]), TDLib is told once all its topics are read
 *   ([ForumReads]). The chat list, which observes [recentTopics], tells nothing.
 */
@Suppress("TooManyFunctions")
@AccountScoped
class TdlibForumTopicRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        @ApplicationScope private val scope: CoroutineScope,
        private val reads: ForumReads,
    ) : ForumTopicRepository {
        private val store = UpdateStore(client, scope, TOPIC_UPDATES, TopicCache(), TopicCache::reduce)

        private val pageLoads = TopicPageLoads(scope)

        /** The single topics being fetched, by forum and topic, with what was read of each as it was asked for. */
        private val fetches = ConcurrentHashMap<Pair<Long, Int>, Long>()

        /** The forums whose lost topics are being asked for, each by one job however many want it ([restore]). */
        private val reloads = ConcurrentHashMap<Long, Job>()

        init {
            client.updateRouter(scope).onUpdates(setOf(TdApi.UpdateAuthorizationState::class)) { update ->
                if (update.closesTdlib()) pageLoads.stop()
            }
            client.updateRouter(scope).onUpdates(REFETCH_UPDATES) { update ->
                refetchFor(update)
            }
        }

        override fun topics(chatId: Long): Flow<ForumTopicList> =
            observing(chatId, whileObserved = { tellWhenRead(chatId) }) { cache, _ ->
                cache.forums[chatId]?.list() ?: EMPTY_LIST
            }

        override fun recentTopics(
            chatId: Long,
            unreadMessages: Flow<Int>,
        ): Flow<List<ForumTopic>?> =
            observing(
                chatId,
                whileObserved = { followUnread(chatId, unreadMessages) },
            ) { cache, _ -> cache.forums[chatId]?.takeIf { it.next != null }?.recent() }

        override fun topic(
            chatId: Long,
            topicId: Int,
        ): Flow<ForumTopic?> = topicOrError(chatId, topicId).map { it.getOrNull() }.distinctUntilChanged()

        override fun topicOrError(
            chatId: Long,
            topicId: Int,
        ): Flow<Outcome<ForumTopic>> =
            observing(chatId, fetch = topicId, whileObserved = { tellWhenRead(chatId) }) { cache, failure ->
                val topic = cache.forums[chatId]?.topics?.get(topicId)
                if (topic == null) Outcome.Failure(failure ?: DomainError.NotFound) else Outcome.Success(topic)
            }

        /** Topic [topicId] of forum [chatId] as it was last reported, if it is loaded; asks TDLib nothing. */
        internal fun known(
            chatId: Long,
            topicId: Int,
        ): ForumTopic? =
            store.state.value.forums[chatId]
                ?.topics
                ?.get(topicId)

        private suspend fun tellWhenRead(chatId: Long) =
            reads.follow(chatId, store.state.map { it.forums[chatId]?.readUpTo() }.distinctUntilChanged())

        override suspend fun loadMore(
            chatId: Long,
            isRetry: Boolean,
        ): Outcome<Unit> = loadPage(chatId, PAGE_SIZE, isRetry)

        /** The next page of forum [chatId]'s topics, [limit] of them unless it is on its way already. */
        private suspend fun loadPage(
            chatId: Long,
            limit: Int,
            isRetry: Boolean = false,
        ): Outcome<Unit> {
            val next = nextPage(chatId)
            if (next == PageOffsets.END) return Outcome.Success(Unit)
            return pageLoads.load(TopicPage(chatId, next), isRetry) { requestPage(chatId, next, limit) }
        }

        private fun nextPage(chatId: Long): PageOffsets =
            store.state.value.forums[chatId]
                ?.next ?: PageOffsets.FIRST

        /** Asks TDLib for the page [from], with no time limit ([TopicPageLoads]), unless it has come meanwhile. */
        private suspend fun requestPage(
            chatId: Long,
            from: PageOffsets,
            limit: Int,
        ): Outcome<Unit> {
            if (nextPage(chatId) != from) return Outcome.Success(Unit)
            val request = TdApi.GetForumTopics(chatId, "", from.date, from.messageId, from.topicId, limit)
            val asked = loaded(chatId)
            return client.send(request).toOutcome().map { page ->
                store.update { cache -> cache.withPage(chatId, page, from, asked) }
                // Every forum has General; TDLib may leave a hidden one out of the pages (it shows above the list).
                val topics =
                    store.state.value.forums[chatId]
                        ?.topics
                if (from == PageOffsets.FIRST && topics != null && topics.values.none { it.isGeneral }) {
                    refetchInTime(chatId, MessageTopic.GENERAL_TOPIC_ID)
                }
                restore(chatId)
            }
        }

        override suspend fun createTopic(
            chatId: Long,
            name: String,
            color: TopicColor,
        ): Outcome<Int> {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return Outcome.Failure(DomainError.TitleInvalid)
            val icon = TdApi.ForumTopicIcon(color.toTdColor(), 0)
            return client.request(TdApi.CreateForumTopic(chatId, trimmed, false, icon)).map { info ->
                // Its updateForumTopicInfo may come before the forum is observed again; fetch it for the list.
                if (chatId in store.state.value.forums) refetchLater(chatId to info.forumTopicId)
                info.forumTopicId
            }
        }

        override suspend fun renameTopic(
            chatId: Long,
            topicId: Int,
            name: String,
        ): Outcome<Unit> {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return Outcome.Failure(DomainError.TitleInvalid)
            // editIconCustomEmoji false keeps the icon: Pingogram offers no custom emoji icons.
            return client.request(TdApi.EditForumTopic(chatId, topicId, trimmed, false, 0)).map {}
        }

        override suspend fun setClosed(
            chatId: Long,
            topicId: Int,
            isClosed: Boolean,
        ): Outcome<Unit> = client.request(TdApi.ToggleForumTopicIsClosed(chatId, topicId, isClosed)).map {}

        override suspend fun setPinned(
            chatId: Long,
            topicId: Int,
            isPinned: Boolean,
        ): Outcome<Unit> = client.request(TdApi.ToggleForumTopicIsPinned(chatId, topicId, isPinned)).map {}

        override suspend fun reorderPinned(
            chatId: Long,
            topicIds: List<Int>,
        ): Outcome<Unit> =
            client.request(TdApi.SetPinnedForumTopics(chatId, topicIds.toIntArray())).map {
                // TDLib reports the new order of no topic: put the loaded ones in it.
                store.update { cache -> cache.reordering(chatId, topicIds) }
            }

        override suspend fun deleteTopic(
            chatId: Long,
            topicId: Int,
        ): Outcome<Unit> =
            client.request(TdApi.DeleteForumTopic(chatId, topicId)).map {
                // No update says a topic is gone, only that its messages are.
                store.update { cache -> cache.removing(chatId, topicId) }
            }

        override suspend fun setGeneralHidden(
            chatId: Long,
            isHidden: Boolean,
        ): Outcome<Unit> = client.request(TdApi.ToggleGeneralForumTopicIsHidden(chatId, isHidden)).map {}

        /**
         * What [select] takes of the cache, then every change, while forum [chatId] counts one more observer; topic
         * [fetch] of it is fetched first when it is not loaded, with why that failed, if it did, for [select], and
         * [whileObserved] runs from the first value on, for as long as it is observed.
         */
        private fun <T> observing(
            chatId: Long,
            fetch: Int? = null,
            whileObserved: (suspend () -> Unit)? = null,
            select: (TopicCache, DomainError?) -> T,
        ): Flow<T> =
            flow {
                store.update { cache -> cache.observing(chatId) }
                restore(chatId)
                try {
                    coroutineScope {
                        val running = whileObserved?.let { launch(start = CoroutineStart.LAZY) { it() } }
                        val missing = fetch?.takeIf { known(chatId, it) == null }
                        val failure = (missing?.let { refetchInTime(chatId, it) } as? Outcome.Failure)?.error
                        emitAll(
                            store.state
                                .map { cache -> select(cache, failure) }
                                .distinctUntilChanged()
                                .onEach { running?.start() },
                        )
                    }
                } finally {
                    store.update { cache -> cache.releasing(chatId) }
                }
            }

        /**
         * Loads what the chat list needs of forum [chatId] ([loadUnreadPages]), and again on each new count of its
         * [unreadMessages] after that. One that comes meanwhile stops no page on its way, and repeats none that failed.
         */
        private suspend fun followUnread(
            chatId: Long,
            unreadMessages: Flow<Int>,
        ) = coroutineScope {
            val unread = unreadMessages.stateIn(this)
            while (true) {
                val seen = loadUnreadPages(chatId, unread)
                unread.first { it != seen }
            }
        }

        /**
         * Loads forum [chatId]'s first page of topics if none is loaded, then the next ones until the loaded topics
         * hold the forum's [unreadMessages], up to [UNREAD_COUNT_PAGES] more pages of [MAX_PAGE_SIZE]: topics
         * come by their newest message, and a read one can come before unread ones, so only the forum's own count says
         * when every unread topic is loaded. Stops at a failure, and once nobody observes the forum. Returns the count
         * it went by last.
         */
        private suspend fun loadUnreadPages(
            chatId: Long,
            unreadMessages: StateFlow<Int>,
        ): Int {
            val isFirst =
                store.state.value.forums[chatId]
                    ?.next == null
            var page = if (isFirst) loadMore(chatId) else Outcome.Success(Unit)
            var pages = 0
            var count = unreadMessages.value
            while (page is Outcome.Success && pages < UNREAD_COUNT_PAGES && moreUnread(chatId, count)) {
                page = loadPage(chatId, MAX_PAGE_SIZE)
                pages++
                count = unreadMessages.value
            }
            return count
        }

        /** Forum [chatId] is observed, has topics to load, and the loaded ones hold fewer than [unreadMessages]. */
        private fun moreUnread(
            chatId: Long,
            unreadMessages: Int,
        ): Boolean {
            val forum = store.state.value.forums[chatId] ?: return false
            return forum.next != null &&
                forum.next != PageOffsets.END &&
                forum.topics.values.sumOf { it.unreadCount } < unreadMessages
        }

        /** [refetch] of [target], a forum and its topic; after a failure, a lost topic is asked for with the others. */
        private fun refetchLater(target: Pair<Long, Int>) {
            scope.launch {
                if (refetch(target.first, target.second) is Outcome.Failure) restore(target.first)
            }
        }

        /** The loaded topics of forum [chatId], by id. */
        private fun loaded(chatId: Long): Map<Int, ForumTopic> =
            store.state.value.forums[chatId]
                ?.topics
                .orEmpty()

        private fun lost(chatId: Long): Set<Int> =
            store.state.value.forums[chatId]
                ?.lost()
                .orEmpty()

        /**
         * Gets the topics of forum [chatId] again of which only TDLib can say how they are ([ForumState.counted]).
         * Most are topics TDLib dropped: it unloads the messages of a chat that is not open, and with a topic's last
         * one all it knows of the topic. It reports no change of it any more, nor takes its messages as read
         * (`ForumTopicManager::on_topic_message_count_changed`).
         */
        private fun restore(chatId: Long) {
            if (lost(chatId).isEmpty()) return
            reloads.compute(chatId) { _, job -> job?.takeIf { it.isActive } ?: scope.launch { reload(chatId) } }
        }

        /**
         * Asks for the lost topics of forum [chatId] until they are back, [RELOAD_DELAY] apart or Telegram's
         * `FLOOD_WAIT`; gives up after [RELOAD_ROUNDS] rounds, until the next observer, if nobody observes the forum.
         */
        private suspend fun reload(chatId: Long) {
            var rounds = 0
            do {
                val error = (askForLost(chatId) as? Outcome.Failure)?.error
                if (lost(chatId).isEmpty()) return
                delay(maxOf(RELOAD_DELAY, ((error as? DomainError.FloodWait)?.seconds ?: 0L).seconds))
                rounds++
                val forum = store.state.value.forums[chatId]
                val isOpen = forum != null && forum.observers > 0
            } while (lost(chatId).isNotEmpty() && (isOpen || rounds < RELOAD_ROUNDS))
        }

        /** Loads the loaded topics again by pages if several are lost, then fetches singly those no page brought. */
        private suspend fun askForLost(chatId: Long): Outcome<Unit> {
            val brought = mutableSetOf<Int>()
            val forum = store.state.value.forums[chatId]
            // Without a page, a forum has only the topics of conversations.
            if (forum?.next != null && forum.lost().size > 1) {
                val page = TopicPage(chatId, PageOffsets.LOADED)
                val result = pageLoads.load(page, isRetry = false) { requestLoaded(chatId, brought) }
                if (result is Outcome.Failure) return result
            } else {
                pageLoads.join(chatId)
            }
            // A topic that a page brought can be dropped again by now: fetched one by one, those would be many.
            return (lost(chatId) - brought).fold<Int, Outcome<Unit>>(Outcome.Success(Unit)) { result, topicId ->
                // One that is gone stops nothing.
                val isStopped = result is Outcome.Failure && result.error != DomainError.NotFound
                if (isStopped) result else refetchOnce(chatId to topicId)
            }
        }

        /** The pages that hold as many topics as are loaded; [brought] gets the topics that are not lost after them. */
        private suspend fun requestLoaded(
            chatId: Long,
            brought: MutableSet<Int>,
        ): Outcome<Unit> {
            val count = loaded(chatId).size
            val limit = count.coerceIn(PAGE_SIZE, MAX_PAGE_SIZE)
            var from = PageOffsets.FIRST
            var left = count
            while (left > 0) {
                val request = TdApi.GetForumTopics(chatId, "", from.date, from.messageId, from.topicId, limit)
                val asked = loaded(chatId)
                val answer = client.send(request).toOutcome()
                val found = answer.getOrNull() ?: return answer.map {}
                val topics = found.topics.filterNotNull().map { it.toForumTopic() }
                store.update { cache -> topics.fold(cache) { now, topic -> now.putting(topic, asked) } }
                brought += topics.map { it.id } - lost(chatId)
                left = if (topics.isEmpty()) 0 else left - limit
                from = found.nextOffsets()
            }
            return Outcome.Success(Unit)
        }

        /**
         * Fetches [target], a forum and its topic, if an update left it outdated ([ForumState.outdated]), unless it is
         * being fetched as it is now. A page of its forum on the way may bring it, so that comes first. A lost one
         * waits for its turn ([restore]): TDLib reports each topic of a page, which would make as many fetches.
         */
        private fun fetchIfOutdated(target: Pair<Long, Int>) {
            val (chatId, topicId) = target
            if (outdated(chatId, topicId) == null) return
            scope.launch {
                pageLoads.join(chatId)
                if (topicId in lost(chatId)) restore(chatId) else refetchOnce(target)
            }
        }

        /** [refetch] of [target], a forum and its topic, if it is outdated and not being fetched as it is now. */
        private suspend fun refetchOnce(target: Pair<Long, Int>): Outcome<Unit> {
            val (chatId, topicId) = target
            val readUpTo = outdated(chatId, topicId)
            val isNeeded = readUpTo != null && fetches.put(target, readUpTo) != readUpTo
            return if (isNeeded) refetch(chatId, topicId) else Outcome.Success(Unit)
        }

        /** [ForumState.outdated] of topic [topicId], if its forum [chatId] is observed or still kept. */
        private fun outdated(
            chatId: Long,
            topicId: Int,
        ): Long? =
            store.state.value.forums[chatId]
                ?.outdated(topicId)

        /**
         * `getForumTopic`, its answer kept if the forum is still observed; a failure keeps what was there, unless the
         * topic is gone. It waits for as long as TDLib takes: TDLib reports the topic with a late answer too, and with
         * that answer dropped the report would ask for the topic again.
         */
        private suspend fun refetch(
            chatId: Long,
            topicId: Int,
        ): Outcome<Unit> {
            val target = chatId to topicId
            val asked = loaded(chatId)
            val readUpTo = asked[topicId]?.lastReadInboxMessageId ?: ForumState.NOT_LOADED
            fetches[target] = readUpTo
            return try {
                val answer = client.send(TdApi.GetForumTopic(chatId, topicId)).toOutcome().map { it.toForumTopic() }
                // No update says that a topic was deleted on another device.
                val isGone = (answer as? Outcome.Failure)?.error == DomainError.NotFound
                if (isGone) store.update { cache -> cache.removing(chatId, topicId) }
                answer.map { topic ->
                    store.update { cache -> cache.putting(topic, asked) }
                    // It changed while it was fetched: once more, which each time takes a new change.
                    if (topicId in lost(chatId)) refetchLater(target)
                }
            } finally {
                fetches.remove(target, readUpTo)
            }
        }

        /** [refetch] for someone who waits for it, [REQUEST_TIMEOUT] at most. */
        private suspend fun refetchInTime(
            chatId: Long,
            topicId: Int,
        ): Outcome<Unit> =
            withTimeoutOrNull(REQUEST_TIMEOUT) { refetch(chatId, topicId) } ?: Outcome.Failure(DomainError.Network)

        /** Fetches what [update] leaves outdated of the loaded topics, and new ones, in observed forums only. */
        private fun refetchFor(update: TdApi.Update) {
            when (update) {
                is TdApi.UpdateForumTopic -> {
                    fetchIfOutdated(update.chatId to update.forumTopicId)
                }

                is TdApi.UpdateForumTopicInfo -> {
                    val info = update.info
                    if (known(info.chatId, info.forumTopicId) == null) fetchIfOutdated(info.chatId to info.forumTopicId)
                }

                is TdApi.UpdateDeleteMessages -> {
                    val topics = loaded(update.chatId).values.lastingIn(update)
                    when {
                        // An answer on its way may still have the deleted message: this asks for a new one.
                        !update.fromCache -> topics.forEach { refetchLater(update.chatId to it.id) }

                        topics.isNotEmpty() -> restore(update.chatId)
                    }
                }
            }
        }

        private companion object {
            /** Topics per page: a screen and a half of rows. */
            const val PAGE_SIZE = 20

            /** The most pages loaded after the first to find a forum's unread topics: 500 topics. */
            const val UNREAD_COUNT_PAGES = 5

            /** Topics per page loaded to find a forum's unread topics, or again: td_api.tl's most. */
            const val MAX_PAGE_SIZE = 100

            const val RELOAD_ROUNDS = 3
            val RELOAD_DELAY = 1.minutes

            val EMPTY_LIST = ForumTopicList(persistentListOf(), reachedEnd = false)
        }
    }

/** Where the next page of a forum's topics starts (td_api.tl `forumTopics.next_offset_*`). */
internal data class PageOffsets(
    val date: Int,
    val messageId: Long,
    val topicId: Int,
) {
    companion object {
        val FIRST = PageOffsets(0, 0, 0)

        /** Every topic is loaded. */
        val END = PageOffsets(-1, -1, -1)

        /** No page of its own: the topics that are loaded, again. */
        val LOADED = PageOffsets(-2, -2, -2)
    }
}

private fun TdApi.ForumTopics.nextOffsets() = PageOffsets(nextOffsetDate, nextOffsetMessageId, nextOffsetForumTopicId)

/** The topics whose last message is among those [update] takes away. */
private fun Collection<ForumTopic>.lastingIn(update: TdApi.UpdateDeleteMessages): List<ForumTopic> {
    val gone = update.messageIds.toSet()
    return filter { it.lastMessage?.id in gone }
}

/** The forums someone observes, by chat id. */
internal data class TopicCache(
    val forums: PersistentMap<Long, ForumState> = persistentMapOf(),
    val recentUnobserved: PersistentList<Long> = persistentListOf(),
) {
    fun reduce(update: TdApi.Update): TopicCache = watching(update).reduceTopics(update)

    private fun reduceTopics(update: TdApi.Update): TopicCache =
        when (update) {
            is TdApi.UpdateForumTopicInfo -> {
                editing(update.info.chatId, update.info.forumTopicId) { it.withInfo(update.info) }
            }

            is TdApi.UpdateForumTopic -> {
                editing(update.chatId, update.forumTopicId) { topic ->
                    val last = topic.lastMessage?.id
                    // Reported with an answer from before the topic was read, it goes back: only the answer can say so.
                    val readUpTo = maxOf(topic.lastReadInboxMessageId, update.lastReadInboxMessageId)
                    val read = last != null && readUpTo >= last
                    topic.copy(
                        isPinned = update.isPinned,
                        lastReadInboxMessageId = readUpTo,
                        lastReadOutboxMessageId = update.lastReadOutboxMessageId,
                        unreadMentionCount = update.unreadMentionCount,
                        unreadCount = if (read) 0 else topic.unreadCount,
                        muteFor = update.notificationSettings.topicMuteFor(),
                    )
                }
            }

            is TdApi.UpdateNewMessage -> {
                val message = update.message
                val topicId = message.forumTopicId()
                if (topicId == null || message.schedulingState != null) {
                    this
                } else {
                    editing(message.chatId, topicId) { it.withNewMessage(message.toMessage()) }
                }
            }

            is TdApi.UpdateMessageSendSucceeded -> {
                val message = update.message
                val topicId = message.forumTopicId() ?: return this
                editing(message.chatId, topicId) { topic ->
                    val sent = topic.lastMessage?.id == update.oldMessageId
                    if (sent) topic.copy(lastMessage = message.toMessage()) else topic
                }
            }

            is TdApi.UpdateDeleteMessages -> {
                val forum = forums[update.chatId]?.withoutLast(update)
                if (forum == null) this else copy(forums = forums.putting(update.chatId, forum))
            }

            is TdApi.UpdateMessageContent -> {
                val topics = forums[update.chatId]?.topics?.values.orEmpty()
                topics.firstOrNull { it.lastMessage?.id == update.messageId }?.let { topic ->
                    editing(update.chatId, topic.id) { changed ->
                        val last = changed.lastMessage ?: return@editing changed
                        val content = update.newContent.toMessageContent(last.sender, last.isChannelPost)
                        changed.copy(lastMessage = last.copy(content = content))
                    }
                } ?: this
            }

            else -> {
                this
            }
        }

    /** One more observer of forum [chatId]; its state is created if missing. */
    fun observing(chatId: Long): TopicCache {
        val forum = forums[chatId] ?: ForumState()
        return copy(
            forums = forums.putting(chatId, forum.copy(observers = forum.observers + 1)),
            recentUnobserved = recentUnobserved.removing(chatId),
        )
    }

    /**
     * One observer of forum [chatId] left; the last one drops an empty forum at once and otherwise keeps its loaded
     * topics in a bounded LRU cache of [MAX_CACHED_FORUMS] unobserved forums.
     */
    fun releasing(chatId: Long): TopicCache {
        val forum = forums[chatId] ?: return this
        return when {
            forum.observers > 1 -> {
                copy(forums = forums.putting(chatId, forum.copy(observers = forum.observers - 1)))
            }

            forum.topics.isEmpty() && forum.next == null -> {
                copy(forums = forums.removing(chatId), recentUnobserved = recentUnobserved.removing(chatId))
            }

            else -> {
                cacheUnobserved(chatId, forum.copy(observers = 0))
            }
        }
    }

    /**
     * The topics of [page], requested [from] those offsets, added to forum [chatId], with the offsets of the next page;
     * retained in the unobserved cache even if every observer left while the request was in flight. A page that no
     * longer follows the forum's loaded ones is dropped: its forum was evicted meanwhile, and keeping it would leave
     * out the pages before it. [asked] are the topics that were loaded as it was asked for ([ForumState.with]), those
     * of now unless given.
     */
    fun withPage(
        chatId: Long,
        page: TdApi.ForumTopics,
        from: PageOffsets,
        asked: Map<Int, ForumTopic> = forums[chatId]?.topics.orEmpty(),
    ): TopicCache {
        val forum = forums[chatId] ?: ForumState()
        if ((forum.next ?: PageOffsets.FIRST) != from) return this
        val topics = page.topics.filterNotNull().map { it.toForumTopic() }
        val merged = topics.fold(forum) { now, topic -> now.with(topic, asked[topic.id]) }
        // Where each topic stands in the pages, which list the pinned ones in the forum's pin order.
        val ranks =
            topics.foldIndexed(forum.ranks) { index, ranked, topic ->
                if (topic.id in ranked) ranked else ranked.putting(topic.id, forum.ranks.size + index)
            }
        val done = topics.isEmpty() || merged.topics.size >= page.totalCount
        val next =
            if (done) {
                PageOffsets.END
            } else {
                page.nextOffsets()
            }
        // A hidden General counts only where a page listed it: it was fetched apart.
        val listed = merged.topics.values.count { !it.isGeneral || it.id in ranks }
        val missing = if (topics.isEmpty()) 0 else (page.totalCount - listed).coerceAtLeast(0)
        val unknowns = forum.unknowns.copy(missing = missing)
        val updated = merged.copy(next = next, ranks = ranks, unknowns = unknowns)
        return if (updated.observers == 0) {
            cacheUnobserved(chatId, updated)
        } else {
            copy(forums = forums.putting(chatId, updated))
        }
    }

    private fun cacheUnobserved(
        chatId: Long,
        forum: ForumState,
    ): TopicCache {
        var nextRecent = recentUnobserved.removing(chatId).adding(chatId)
        var nextForums = forums.putting(chatId, forum)
        if (nextRecent.size > MAX_CACHED_FORUMS) {
            val evicted = nextRecent.first()
            nextRecent = nextRecent.removingAt(0)
            nextForums = nextForums.removing(evicted)
        }
        return copy(forums = nextForums, recentUnobserved = nextRecent)
    }

    /** [topic], fetched, in its forum while it is observed or kept; [asked] as for [withPage]. */
    fun putting(
        topic: ForumTopic,
        asked: Map<Int, ForumTopic> = forums[topic.chatId]?.topics.orEmpty(),
    ): TopicCache {
        val forum = forums[topic.chatId] ?: return this
        return copy(forums = forums.putting(topic.chatId, forum.with(topic, asked[topic.id])))
    }

    /** The loaded pinned topics of forum [chatId] in the order of [topicIds], once TDLib took it. */
    fun reordering(
        chatId: Long,
        topicIds: List<Int>,
    ): TopicCache {
        val forum = forums[chatId]
        val loaded = topicIds.mapNotNull { forum?.topics?.get(it) }
        if (forum == null || loaded.isEmpty()) return this
        // Orders only rank the pinned topics among themselves (ForumState.list): keep the highest one, rank the others
        // below it in the new order.
        val top = loaded.maxOf { it.order }
        val reordered = loaded.mapIndexed { index, topic -> topic.copy(order = top - index) }
        // Ranked before every page's topics, in the new order.
        val ranks =
            forum.ranks.puttingAll(
                topicIds.withIndex().associate { (index, id) ->
                    id to index - topicIds.size
                },
            )
        return copy(
            forums =
                forums.putting(
                    chatId,
                    forum.copy(topics = forum.topics.puttingAll(reordered.associateBy { it.id }), ranks = ranks),
                ),
        )
    }

    /** Forum [chatId] without topic [topicId], deleted. */
    fun removing(
        chatId: Long,
        topicId: Int,
    ): TopicCache {
        val forum = forums[chatId] ?: return this
        return copy(forums = forums.putting(chatId, forum.copy(topics = forum.topics.removing(topicId))))
    }

    private inline fun editing(
        chatId: Long,
        topicId: Int,
        edit: (ForumTopic) -> ForumTopic,
    ): TopicCache {
        val forum = forums[chatId]
        val topic = forum?.topics?.get(topicId)
        val edited = topic?.let(edit)
        return if (forum == null || edited == null || edited == topic) {
            this
        } else {
            copy(forums = forums.putting(chatId, forum.copy(topics = forum.topics.putting(topicId, edited))))
        }
    }
}

/**
 * One observed forum: its loaded [topics] by id, where the next page starts ([next], [PageOffsets.END] once every
 * topic is loaded; null before the first page), how many observe it, and where each topic stood in the pages
 * ([ranks], lower first; the pinned ones moved since, negative, in their new order). [unknowns] is what the loaded
 * topics may not show of its messages, [counted] up to which message each topic was read when TDLib last gave it, and
 * with it its unread count; a topic has none once its last message was deleted or unloaded, or an answer came too late.
 */
internal data class ForumState(
    val topics: PersistentMap<Int, ForumTopic> = persistentMapOf(),
    val next: PageOffsets? = null,
    val observers: Int = 0,
    val ranks: PersistentMap<Int, Int> = persistentMapOf(),
    val unknowns: ForumUnknowns = ForumUnknowns(),
    val counted: PersistentMap<Int, Long> = persistentMapOf(),
) {
    /**
     * The forum with topic [fetched] as TDLib gave it. Where it has moved on since it was [asked] for, the answer can
     * be from before: how far it is read, its newest message and the unread count stay as they are, and it is [lost].
     */
    fun with(
        fetched: ForumTopic,
        asked: ForumTopic?,
    ): ForumState {
        val loaded = topics[fetched.id]
        return if (loaded != null && loaded.isAheadOf(fetched, asked)) {
            val ahead =
                fetched.copy(
                    lastMessage = listOfNotNull(loaded.lastMessage, fetched.lastMessage).maxByOrNull { it.id },
                    lastReadInboxMessageId = maxOf(loaded.lastReadInboxMessageId, fetched.lastReadInboxMessageId),
                    unreadCount = loaded.unreadCount,
                )
            copy(topics = topics.putting(fetched.id, ahead), counted = counted.removing(fetched.id))
        } else {
            copy(
                topics = topics.putting(fetched.id, fetched),
                counted = counted.putting(fetched.id, fetched.lastReadInboxMessageId),
            )
        }
    }

    /** The topics TDLib has to give again, by id: what it gave of them no longer holds. */
    fun lost(): Set<Int> = topics.keys - counted.keys

    /** The forum after [update]: what TDLib gave of a topic no longer holds without its last message. */
    fun withoutLast(update: TdApi.UpdateDeleteMessages) =
        copy(counted = topics.values.lastingIn(update).fold(counted) { left, topic -> left.removing(topic.id) })

    /**
     * The topics in the forum's order: General first (also when the administrators hid it, as Telegram shows it above
     * the list), then the pinned ones in the forum's pin order (where the pages listed them, [ranks]; one pinned since
     * first, as Telegram puts it), then the others by their newest message.
     */
    fun list(): ForumTopicList {
        val sorted =
            topics.values.sortedWith(
                compareByDescending<ForumTopic> { it.isGeneral }
                    .thenByDescending { it.isPinned }
                    .thenBy { if (it.isPinned) ranks[it.id] ?: Int.MIN_VALUE else 0 }
                    .thenByDescending { if (it.isPinned) it.order else it.lastMessage?.id ?: 0L },
            )
        return ForumTopicList(sorted.toImmutableList(), reachedEnd = next == PageOffsets.END)
    }

    /**
     * The loaded topics, the newest message first, those without a last message last. The fallbacks are `0L`, as the
     * dates and ids are: an `Int` 0 beside a `Long` makes the selector compare a boxed Integer with a Long and throw.
     */
    fun recent(): List<ForumTopic> =
        topics.values
            .sortedWith(
                compareByDescending<ForumTopic> { it.lastMessage?.date ?: 0L }
                    .thenByDescending { it.lastMessage?.id ?: 0L },
            )

    /**
     * Up to which message topic [topicId] is read, if only TDLib can say the rest of it: it is not loaded
     * ([NOT_LOADED]), it lost its last message, or its read position moved, which leaves its unread count open
     * unless it is 0. Null if what is loaded of it holds.
     */
    fun outdated(topicId: Int): Long? {
        val topic = topics[topicId] ?: return NOT_LOADED
        val isKnown = counted[topicId]?.let { topic.unreadCount == 0 || it == topic.lastReadInboxMessageId } == true
        return topic.lastReadInboxMessageId.takeUnless { isKnown }
    }

    companion object {
        /** In place of a read position, for a topic that is not loaded. */
        const val NOT_LOADED = -1L
    }
}

/** The forum topic [this] message is in; null for a message without one. */
internal fun TdApi.Message.forumTopicId(): Int? =
    when (val topic = topicId) {
        is TdApi.MessageTopicForum -> topic.forumTopicId
        else -> null
    }

/**
 * [this] topic after [message]: its last message if newer, one more unread if incoming. Not one that was read elsewhere
 * already: TDLib can report that before the message, as it catches up with the forum.
 */
private fun ForumTopic.withNewMessage(message: Message): ForumTopic {
    val newer = message.id > (lastMessage?.id ?: 0)
    if (!newer) return this
    val isRead = message.isOutgoing || message.sendingState != null || message.id <= lastReadInboxMessageId
    return copy(lastMessage = message, unreadCount = if (isRead) unreadCount else unreadCount + 1)
}

/** [this] topic, loaded, was read further than [answer] says, or got a newer message, since it was [asked] for. */
private fun ForumTopic.isAheadOf(
    answer: ForumTopic,
    asked: ForumTopic?,
): Boolean {
    val newest = lastMessage?.id ?: 0L
    val isReadFurther = lastReadInboxMessageId > answer.lastReadInboxMessageId
    val isNewer = newest > (answer.lastMessage?.id ?: 0L)
    return (isReadFurther && lastReadInboxMessageId != asked?.lastReadInboxMessageId) ||
        (isNewer && newest != asked?.lastMessage?.id)
}

/** The updates [TdlibForumTopicRepository] reads a topic again on. */
private val REFETCH_UPDATES =
    setOf(TdApi.UpdateDeleteMessages::class, TdApi.UpdateForumTopic::class, TdApi.UpdateForumTopicInfo::class)

/** Unobserved forums whose loaded topic lists stay warm for quick re-entry. */
internal const val MAX_CACHED_FORUMS = 10

/** The updates its store's reducer handles. */
private val TOPIC_UPDATES: Set<KClass<out TdApi.Update>> =
    setOf(
        TdApi.UpdateChatLastMessage::class,
        TdApi.UpdateDeleteMessages::class,
        TdApi.UpdateForumTopic::class,
        TdApi.UpdateForumTopicInfo::class,
        TdApi.UpdateMessageContent::class,
        TdApi.UpdateMessageSendSucceeded::class,
        TdApi.UpdateNewMessage::class,
    )
