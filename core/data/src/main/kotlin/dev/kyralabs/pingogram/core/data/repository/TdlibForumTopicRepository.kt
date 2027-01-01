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
import kotlinx.coroutines.coroutineScope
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
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.reflect.KClass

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
 * - **Fetched again** (`getForumTopic`), where no update says it all: a topic whose read state or pin changed (TDLib
 *   reports no unread count and no order with it), one whose last message was deleted, and one TDLib reports that is
 *   not loaded (a new one). TDLib also reports each topic it gets, changed or not, just before its answer: those
 *   reports fetch nothing ([fetchIfOutdated]), or each answer would ask for the next, without an end.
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

        /** The single topics being fetched, by forum and topic, with what each was as it was asked for. */
        private val fetches = ConcurrentHashMap<Pair<Long, Int>, TopicStand>()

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
            return client.send(request).toOutcome().map { page ->
                store.update { cache -> cache.withPage(chatId, page, from) }
                // Every forum has General; TDLib may leave a hidden one out of the pages (it shows above the list).
                val topics =
                    store.state.value.forums[chatId]
                        ?.topics
                if (from == PageOffsets.FIRST && topics != null && topics.values.none { it.isGeneral }) {
                    refetch(chatId, MessageTopic.GENERAL_TOPIC_ID)
                }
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
                try {
                    coroutineScope {
                        val running = whileObserved?.let { launch(start = CoroutineStart.LAZY) { it() } }
                        val missing = fetch?.takeIf { known(chatId, it) == null }
                        val failure = (missing?.let { refetch(chatId, it) } as? Outcome.Failure)?.error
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
         * hold the forum's [unreadMessages], up to [UNREAD_COUNT_PAGES] more pages of [UNREAD_COUNT_PAGE_SIZE]: topics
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
                page = loadPage(chatId, UNREAD_COUNT_PAGE_SIZE)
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

        private fun refetchLater(target: Pair<Long, Int>) {
            scope.launch { refetch(target.first, target.second) }
        }

        /**
         * Fetches [target], a forum and its topic, if an update left it outdated ([ForumState.outdated]), unless it is
         * being fetched as it is now. One that is not loaded waits for its forum's page on the way, which may bring it.
         */
        private fun fetchIfOutdated(target: Pair<Long, Int>) {
            val (chatId, topicId) = target
            if (outdated(chatId, topicId) == null) return
            scope.launch {
                if (known(chatId, topicId) == null) pageLoads.join(chatId)
                val stand = outdated(chatId, topicId)
                if (stand != null && fetches.put(target, stand) != stand) refetch(chatId, topicId)
            }
        }

        /** [ForumState.outdated] of topic [topicId], if its forum [chatId] is observed or still kept. */
        private fun outdated(
            chatId: Long,
            topicId: Int,
        ): TopicStand? =
            store.state.value.forums[chatId]
                ?.outdated(topicId)

        /** `getForumTopic`, its answer kept if the forum is still observed; a failure keeps what was there. */
        private suspend fun refetch(
            chatId: Long,
            topicId: Int,
        ): Outcome<Unit> {
            val target = chatId to topicId
            val stand = known(chatId, topicId)?.stand() ?: TopicStand.UNKNOWN
            fetches[target] = stand
            return try {
                client.request(TdApi.GetForumTopic(chatId, topicId)).map { answer ->
                    val topic = answer.toForumTopic()
                    store.update { cache -> cache.putting(topic) }
                }
            } finally {
                fetches.remove(target, stand)
            }
        }

        /** Fetches what [update] leaves outdated of the loaded topics, and new ones, in observed forums only. */
        private fun refetchFor(update: TdApi.Update) {
            val forums = store.state.value.forums
            when (update) {
                is TdApi.UpdateForumTopic -> {
                    fetchIfOutdated(update.chatId to update.forumTopicId)
                }

                is TdApi.UpdateForumTopicInfo -> {
                    val info = update.info
                    if (known(info.chatId, info.forumTopicId) == null) fetchIfOutdated(info.chatId to info.forumTopicId)
                }

                is TdApi.UpdateDeleteMessages -> {
                    val topics = forums[update.chatId]?.topics?.values.orEmpty()
                    val deleted = update.messageIds.toSet()
                    topics.filter { it.lastMessage?.id in deleted }.forEach { refetchLater(update.chatId to it.id) }
                }
            }
        }

        private companion object {
            /** Topics per page: a screen and a half of rows. */
            const val PAGE_SIZE = 20

            /** The most pages loaded after the first to find a forum's unread topics: 500 topics. */
            const val UNREAD_COUNT_PAGES = 5

            /** Topics per page loaded to find a forum's unread topics: td_api.tl's most. */
            const val UNREAD_COUNT_PAGE_SIZE = 100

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
    }
}

/** What a topic's unread count ([readUpTo], the last message read) and its order ([isPinned]) go with. */
internal data class TopicStand(
    val readUpTo: Long,
    val isPinned: Boolean,
) {
    companion object {
        /** Of a topic that is not loaded. */
        val UNKNOWN = TopicStand(readUpTo = -1, isPinned = false)
    }
}

private fun ForumTopic.stand() = TopicStand(lastReadInboxMessageId, isPinned)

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
                    val read = last != null && update.lastReadInboxMessageId >= last
                    topic.copy(
                        isPinned = update.isPinned,
                        lastReadInboxMessageId = update.lastReadInboxMessageId,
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
     * out the pages before it.
     */
    fun withPage(
        chatId: Long,
        page: TdApi.ForumTopics,
        from: PageOffsets,
    ): TopicCache {
        val forum = forums[chatId] ?: ForumState()
        if ((forum.next ?: PageOffsets.FIRST) != from) return this
        val topics = page.topics.filterNotNull().map { it.toForumTopic() }
        val merged = forum.topics.puttingAll(topics.associateBy { it.id })
        // Where each topic stands in the pages, which list the pinned ones in the forum's pin order.
        val ranks =
            topics.foldIndexed(forum.ranks) { index, ranked, topic ->
                if (topic.id in ranked) ranked else ranked.putting(topic.id, forum.ranks.size + index)
            }
        val done = topics.isEmpty() || merged.size >= page.totalCount
        val next =
            if (done) {
                PageOffsets.END
            } else {
                PageOffsets(page.nextOffsetDate, page.nextOffsetMessageId, page.nextOffsetForumTopicId)
            }
        // A hidden General counts only where a page listed it: it was fetched apart.
        val listed = merged.values.count { !it.isGeneral || it.id in ranks }
        val missing = if (topics.isEmpty()) 0 else (page.totalCount - listed).coerceAtLeast(0)
        val unknowns = forum.unknowns.copy(missing = missing)
        val wholes = forum.wholes.puttingAll(topics.associate { it.id to it.stand() })
        val updated = forum.copy(topics = merged, next = next, ranks = ranks, unknowns = unknowns, wholes = wholes)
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

    /** [topic], fetched, in its forum while it is observed. */
    fun putting(topic: ForumTopic): TopicCache {
        val forum = forums[topic.chatId] ?: return this
        val topics = forum.topics.putting(topic.id, topic)
        val wholes = forum.wholes.putting(topic.id, topic.stand())
        return copy(forums = forums.putting(topic.chatId, forum.copy(topics = topics, wholes = wholes)))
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
 * topics may not show of its messages, [wholes] what each topic was when TDLib last gave all of it.
 */
internal data class ForumState(
    val topics: PersistentMap<Int, ForumTopic> = persistentMapOf(),
    val next: PageOffsets? = null,
    val observers: Int = 0,
    val ranks: PersistentMap<Int, Int> = persistentMapOf(),
    val unknowns: ForumUnknowns = ForumUnknowns(),
    val wholes: PersistentMap<Int, TopicStand> = persistentMapOf(),
) {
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
     * What topic [topicId] is now, if only TDLib can say the rest of it: it is not loaded, its read position moved,
     * which leaves its unread count open unless it is 0, or its pin changed, which leaves its order open. Null if what
     * is loaded of it holds.
     */
    fun outdated(topicId: Int): TopicStand? {
        val topic = topics[topicId] ?: return TopicStand.UNKNOWN
        val stand = topic.stand()
        val whole = wholes[topicId]
        val isCounted = topic.unreadCount == 0 || whole?.readUpTo == stand.readUpTo
        return stand.takeUnless { isCounted && whole?.isPinned == stand.isPinned }
    }
}

/** The forum topic [this] message is in; null for a message without one. */
internal fun TdApi.Message.forumTopicId(): Int? =
    when (val topic = topicId) {
        is TdApi.MessageTopicForum -> topic.forumTopicId
        else -> null
    }

/** [this] topic after [message]: its last message if newer, one more unread if incoming. */
private fun ForumTopic.withNewMessage(message: Message): ForumTopic {
    val newer = message.id > (lastMessage?.id ?: 0)
    if (!newer) return this
    val unread = if (message.isOutgoing || message.sendingState != null) unreadCount else unreadCount + 1
    return copy(lastMessage = message, unreadCount = unread)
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
