package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatSearchFilter
import dev.kyralabs.pingogram.core.domain.model.FoundChats
import dev.kyralabs.pingogram.core.domain.model.FoundMessage
import dev.kyralabs.pingogram.core.domain.model.FoundMessages
import dev.kyralabs.pingogram.core.domain.model.MessageSearchFilter
import dev.kyralabs.pingogram.core.domain.model.PublicPostSearchLimits
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

/** What search found, before [SearchViewModel] maps it to rows. */
internal sealed interface SearchState {
    /** Suggestions for an empty query; see [SearchContent.Suggestions]. */
    data class Suggestions(
        val topPeople: List<Chat> = emptyList(),
        val recents: List<Chat> = emptyList(),
        val isLoading: Boolean = true,
    ) : SearchState

    /** The sections of [query]'s results under [filter]; see [SearchContent.Results]. */
    data class Results(
        val query: String,
        val filter: SearchFilter = SearchFilter.Chats,
        val chats: SearchSection<Chat> = SearchSection.Loading,
        val contacts: SearchSection<Chat> = SearchSection.Loading,
        val global: SearchSection<Chat> = SearchSection.Loading,
        val messages: MessagePages = MessagePages(),
        val posts: PostGate = PostGate.None,
        val postLimits: PostLimits? = null,
        val globalNext: GlobalPage = GlobalPage(),
    ) : SearchState {
        override fun toString() = "Results(chats=$chats, contacts=$contacts, global=$global, messages=$messages, …)"
    }
}

/**
 * Where a search of public channels' posts stands ([SearchFilter.Posts]) before its results, which come as the
 * messages' pages: Telegram's limits being read ([Checking]), a free search offered ([Offered]: it runs only on the
 * user's tap, as each spends one of the day's free searches), none left ([Exhausted]), or the limits not read
 * ([Failed]). [None] under the other filters, and once the posts are searched.
 */
internal sealed interface PostGate {
    data object None : PostGate

    data object Checking : PostGate

    data class Offered(
        val limits: PostLimits,
    ) : PostGate

    data class Exhausted(
        val limits: PostLimits,
    ) : PostGate

    data class Failed(
        val error: DomainError,
    ) : PostGate
}

/**
 * The page of popular apps after those in [SearchState.Results.global]: from [nextOffset] (null for none), loading
 * ([isLoading]), or failed with [error].
 */
internal data class GlobalPage(
    val nextOffset: String? = null,
    val isLoading: Boolean = false,
    val error: DomainError? = null,
)

/**
 * Telegram's limits of public post search as read at [readAt] (Unix time): [dailyFree] searches a day, [left] of them
 * left, the next free one at [nextFreeAt] (Unix time) once none are.
 */
internal data class PostLimits(
    val dailyFree: Int,
    val left: Int,
    val nextFreeAt: Long,
)

/**
 * The pages of messages found so far ([found], every page in order), what the next page starts from ([nextOffset],
 * null once there is none), whether the first page arrived ([hasFirstPage]), and the state of the page asked for
 * last: [isLoading], or failed with [error].
 */
internal data class MessagePages(
    val found: PersistentList<FoundMessage> = persistentListOf(),
    val nextOffset: String? = null,
    val hasFirstPage: Boolean = false,
    val isLoading: Boolean = true,
    val error: DomainError? = null,
) {
    /** There is a page after the ones found. */
    val hasNext: Boolean get() = hasFirstPage && nextOffset != null

    /** These pages with [page] after them; a message found again is not repeated, as rows are keyed by message. */
    fun adding(page: FoundMessages): MessagePages {
        val known = found.mapTo(HashSet()) { it.chat.id to it.message.id }
        val new = page.messages.filter { (it.chat.id to it.message.id) !in known }
        return copy(
            found = found.addingAll(new),
            nextOffset = page.nextOffset,
            hasFirstPage = true,
            isLoading = false,
        )
    }

    override fun toString() = "MessagePages(found=${found.size}, hasFirstPage=$hasFirstPage, isLoading=$isLoading, …)"

    companion object {
        /** No messages, none to load: a search whose filter leaves them out. */
        val None = MessagePages(hasFirstPage = true, isLoading = false)
    }
}

/**
 * The search of one [query] under [filter] (`REQUIREMENTS.md` FR-L6), the sections the filter shows searched at once
 * and each on its own (the others found nothing), in [scope]:
 * the scope of the query's flow, which a new query cancels, and with it every request still waiting (TDLib's late
 * answers are dropped). Its [state] changes as answers arrive.
 *
 * - **Chats** follow [SearchRepository.searchChats]: the chats on the device, then those the server adds; the chats
 *   whose name on this phone matches ([localChats], `REQUIREMENTS.md` FR-X20) come first. Without a query, the
 *   Channels tab lists the channels of the chat lists ([SearchRepository.channels]) and no public ones, the Apps tab
 *   the user's bots ([SearchRepository.apps]), then the popular ones a page at a time ([SearchRepository.popularApps]).
 * - **Messages**, and popular apps, load a page at a time: the first at once, the next on [loadMore] while there is
 *   one, never two at a time, and never after a page failed until [retry].
 * - **Retry** searches the failed sections again, and loads the failed page of messages again.
 */
internal class QuerySearch(
    private val query: String,
    private val filter: SearchFilter,
    private val repository: SearchRepository,
    private val scope: CoroutineScope,
    private val now: () -> Instant = Instant::now,
    private val localChats: suspend () -> List<Chat> = { emptyList() },
) {
    private val mutableState = MutableStateFlow(SearchState.Results(query, filter))
    val state: StateFlow<SearchState.Results> = mutableState

    /** Searches every section the filter shows; the others find nothing. */
    fun start() {
        val nothing = SearchSection.Items(persistentListOf<Chat>())
        val searchesChats = filter.chats != null
        if (searchesChats) searchChats() else mutableState.update { it.copy(chats = nothing) }
        // Public chats need a query: without one, the Channels tab lists only the user's channels, the Apps tab
        // popular apps.
        val searchesGlobal = searchesChats && (query.isNotEmpty() || filter == SearchFilter.Apps)
        if (searchesGlobal) searchGlobal() else mutableState.update { it.copy(global = nothing) }
        if (filter.searchesContacts) searchContacts() else mutableState.update { it.copy(contacts = nothing) }
        if (filter.messages != null) loadMessages() else mutableState.update { it.copy(messages = MessagePages.None) }
        if (filter == SearchFilter.Posts) checkPosts()
    }

    /** Searches the posts of public channels, where a free search is offered; spends one of the day's. */
    fun searchPosts() {
        if (mutableState.value.posts !is PostGate.Offered) return
        mutableState.update { it.copy(posts = PostGate.None, messages = MessagePages()) }
        loadPosts()
    }

    /** Searches the failed sections again, and loads the failed page of messages again. */
    fun retry() {
        val current = mutableState.value
        if (current.chats is SearchSection.Failed) searchChats()
        if (current.contacts is SearchSection.Failed) searchContacts()
        if (current.global is SearchSection.Failed) searchGlobal()
        if (current.globalNext.error != null) searchGlobal()
        if (current.posts is PostGate.Failed) checkPosts()
        if (current.messages.error != null) {
            if (filter == SearchFilter.Posts) {
                loadPosts()
            } else {
                loadMessages()
            }
        }
    }

    /** Loads the next page of messages or popular apps, unless one loads, none is left, or the last one failed. */
    fun loadMore() {
        val next = mutableState.value.globalNext
        if (next.nextOffset != null && !next.isLoading && next.error == null) searchGlobal()
        val pages = mutableState.value.messages
        if (!pages.hasNext || pages.isLoading || pages.error != null) return
        if (filter == SearchFilter.Posts) loadPosts() else loadMessages()
    }

    private fun searchChats() {
        val kind = filter.chats ?: return
        mutableState.update { it.copy(chats = SearchSection.Loading) }
        scope.launch {
            if (query.isEmpty()) {
                val found = if (filter == SearchFilter.Apps) repository.apps() else repository.channels()
                mutableState.update { it.copy(chats = found.toSection()) }
                return@launch
            }
            // The names on this phone are contacts' (FR-X20), never a channel's.
            val local = if (kind == ChatSearchFilter.All) localChats() else emptyList()
            repository.searchChats(query, kind).collect { found ->
                mutableState.update { it.copy(chats = found.after(local).toSection()) }
            }
        }
    }

    private fun searchContacts() {
        mutableState.update { it.copy(contacts = SearchSection.Loading) }
        scope.launch {
            // Without a query, the Contacts tab lists every contact.
            val found = if (query.isEmpty()) repository.contacts() else repository.searchContacts(query)
            mutableState.update { it.copy(contacts = found.toSection()) }
        }
    }

    /** Public chats for the query; without one, the first page of popular apps, or the page after those found. */
    private fun searchGlobal() {
        val kind = filter.chats ?: return
        val current = mutableState.value
        val offset =
            when {
                query.isNotEmpty() -> null
                current.global !is SearchSection.Items -> ""
                else -> current.globalNext.nextOffset ?: return
            }
        mutableState.update {
            if (offset.isNullOrEmpty()) {
                it.copy(global = SearchSection.Loading)
            } else {
                it.copy(globalNext = it.globalNext.copy(isLoading = true, error = null))
            }
        }
        scope.launch {
            if (offset == null) {
                val found = repository.searchPublicChats(query, kind)
                mutableState.update { it.copy(global = found.toSection()) }
            } else {
                val page = repository.popularApps(offset)
                mutableState.update { it.withPopularApps(page, isFirst = offset.isEmpty()) }
            }
        }
    }

    /** The first page, or the page after the last one loaded. */
    private fun loadMessages() {
        val offset = mutableState.value.messages.nextOffset
        mutableState.update { it.copy(messages = it.messages.copy(isLoading = true, error = null)) }
        scope.launch {
            val page = repository.searchMessages(query, offset, filter.messages ?: MessageSearchFilter.All)
            mutableState.update { state ->
                val pages = state.messages
                val loaded =
                    when (page) {
                        is Outcome.Success -> pages.adding(page.value)
                        is Outcome.Failure -> pages.copy(isLoading = false, error = page.error)
                    }
                state.copy(messages = loaded)
            }
        }
    }

    /** Reads Telegram's limits for the query: a free search offered, or none left. */
    private fun checkPosts() {
        mutableState.update { it.copy(posts = PostGate.Checking) }
        scope.launch {
            val gate =
                when (val limits = repository.publicPostSearchLimits(query)) {
                    is Outcome.Success -> {
                        val read = limits.value.read(now())
                        if (limits.value.isQueryFree) PostGate.Offered(read) else PostGate.Exhausted(read)
                    }

                    is Outcome.Failure -> {
                        PostGate.Failed(limits.error)
                    }
                }
            val read = (gate as? PostGate.Offered)?.limits ?: (gate as? PostGate.Exhausted)?.limits
            mutableState.update { it.copy(posts = gate, postLimits = read ?: it.postLimits) }
        }
    }

    /** The first page of posts, or the page after the last; none left ends them with the limits. */
    private fun loadPosts() {
        val offset = mutableState.value.messages.nextOffset
        mutableState.update { it.copy(messages = it.messages.copy(isLoading = true, error = null)) }
        scope.launch {
            val found = repository.searchPublicPosts(query, offset)
            mutableState.update { state ->
                val pages = state.messages
                when (found) {
                    is Outcome.Failure -> {
                        state.copy(messages = pages.copy(isLoading = false, error = found.error))
                    }

                    is Outcome.Success -> {
                        // Null when they did not change (the same query again).
                        val limits = found.value.limits?.read(now()) ?: state.postLimits
                        if (found.value.areLimitsExceeded && limits != null) {
                            val ended = if (pages.hasFirstPage) pages.ended() else MessagePages.None
                            state.copy(messages = ended, posts = PostGate.Exhausted(limits), postLimits = limits)
                        } else {
                            state.copy(messages = pages.adding(found.value.posts), postLimits = limits)
                        }
                    }
                }
            }
        }
    }
}

/**
 * These results with a [page] of popular apps after those found, an app found again not repeated; the first page
 * ([isFirst]) failing fails the section, a later one only that page.
 */
private fun SearchState.Results.withPopularApps(
    page: Outcome<FoundChats>,
    isFirst: Boolean,
): SearchState.Results =
    when (page) {
        is Outcome.Success -> {
            val before = (global as? SearchSection.Items)?.items.orEmpty()
            val apps = (before + page.value.chats).distinctBy { it.id }.toPersistentList()
            copy(global = SearchSection.Items(apps), globalNext = GlobalPage(page.value.nextOffset))
        }

        is Outcome.Failure -> {
            if (isFirst) {
                copy(global = SearchSection.Failed(page.error))
            } else {
                copy(globalNext = globalNext.copy(isLoading = false, error = page.error))
            }
        }
    }

/** These limits as read at [now], the next free search's time made absolute. */
private fun PublicPostSearchLimits.read(now: Instant): PostLimits =
    PostLimits(dailyFreeQueries, remainingFreeQueries, now.epochSecond + nextFreeQueryInSeconds)

/** These pages, with no page after them. */
private fun MessagePages.ended() = copy(nextOffset = null, isLoading = false)

/** [local] chats, then these; a failure stays one, as retry searches TDLib's chats again. */
private fun Outcome<ImmutableList<Chat>>.after(local: List<Chat>): Outcome<ImmutableList<Chat>> =
    if (local.isEmpty() || this !is Outcome.Success) this else Outcome.Success((local + value).toImmutableList())

private fun Outcome<ImmutableList<Chat>>.toSection(): SearchSection<Chat> =
    when (this) {
        is Outcome.Success -> SearchSection.Items(value.distinctBy { it.id }.toPersistentList())
        is Outcome.Failure -> SearchSection.Failed(error)
    }
