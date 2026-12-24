package dev.kyralabs.pingogram.core.domain.usecase

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The chats a sheet that picks chats offers. Without a [query], those of [lists], one list after the other in TDLib's
 * order, as far as they are loaded; [loadMore] loads the next page in [scope], the view model's. With one, the chats
 * [named] on this phone to match it, then those [SearchRepository.searchChats] finds, loaded or not, once it has not
 * changed for [DEBOUNCE_MILLIS], the previous search cancelled.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class PickableChats(
    private val chats: ChatRepository,
    private val search: SearchRepository,
    private val query: Flow<String>,
    private val scope: CoroutineScope,
    private val lists: List<ChatListType> = listOf(ChatListType.Main, ChatListType.Archive),
    private val named: suspend (query: String) -> List<Chat> = { emptyList() },
) {
    private val paging = MutableStateFlow(Paging())

    /** Loads the next page, one at a time, until TDLib has no more of any list; whether one loads now. */
    fun loadMore(): Boolean {
        val before =
            paging.getAndUpdate {
                if (it.isLoading || it.list > lists.lastIndex) it else it.copy(isLoading = true, error = null)
            }
        if (before.isLoading || before.list > lists.lastIndex) return before.isLoading
        scope.launch {
            var loaded = chats.loadChats(lists[before.list])
            // A complete list gives way to the first page of the next one.
            while ((loaded as? Outcome.Success)?.value == false) {
                val next = paging.value.list + 1
                paging.update { it.copy(list = next) }
                loaded = lists.getOrNull(next)?.let { chats.loadChats(it) } ?: break
            }
            // A failed page counts for none: the list asks again as it scrolls, not over and over.
            val pages = if (loaded is Outcome.Success) 1 else 0
            val error = (loaded as? Outcome.Failure)?.error
            paging.update { it.copy(isLoading = false, pages = it.pages + pages, error = error) }
        }
        return true
    }

    /**
     * The chats as the query and the chats change: [browsed] without a query, by default the lists' chats; with one,
     * what it finds and then what [alsoFound] gives for it. A search that fails is an error only while nothing else
     * was found.
     */
    fun offered(
        browsed: Flow<List<Chat>> = listed(),
        alsoFound: (query: String) -> Flow<List<Chat>> = { flowOf(emptyList()) },
    ): Flow<OfferedChats> =
        query
            .map { it.trim() }
            .distinctUntilChanged()
            .debounce { if (it.isEmpty()) 0L else DEBOUNCE_MILLIS }
            .distinctUntilChanged()
            .flatMapLatest { text -> if (text.isEmpty()) browsing(browsed) else searching(text, alsoFound(text)) }

    /**
     * The chats of a picker of the lists' own chats while it is open; none while [picked] is null, as it is closed. The
     * chats picked since it opened come first while their page is not loaded, so they always show, unpicked ones too.
     * A query finds only chats of the lists and those; what shows stays until its first answer, which comes from the
     * device, so the chats both show keep their places. The chats [hidden] now, the locked ones
     * ([ChatLockRepository.hiddenChatIds]), are never among them, picked or not; until they are known, nothing is
     * offered.
     */
    fun offeredWith(
        picked: Flow<Collection<Long>?>,
        hidden: Flow<Set<Long>?>,
    ): Flow<OfferedChats> =
        picked.map { it != null }.distinctUntilChanged().flatMapLatest { isOpen ->
            if (isOpen) {
                val chats =
                    combine(offered().flatMapLatest(::current), known(picked.filterNotNull())) { offered, known ->
                        val ids = known.mapTo(HashSet()) { it.id }
                        if (offered.load.isSearch) {
                            offered.copy(chats = offered.chats.filter { it.id in ids || isListed(it) })
                        } else {
                            val listed = offered.chats.mapTo(HashSet()) { it.id }
                            offered.copy(chats = known.filter { it.id !in listed } + offered.chats)
                        }
                    }.onStart { emit(OfferedChats(load = OfferedChats.Load(isLoading = true))) }
                        .runningReduce { shown, now -> if (now.load.isSearch && now.load.isLoading) shown else now }
                // Last, so that nothing else can bring a locked chat back.
                combine(chats, hidden, paging.map { it.error }, ::shownOf).distinctUntilChanged()
            } else {
                flowOf(OfferedChats())
            }
        }

    /** The lists' chats; a list's once the ones before it are complete, so that no page is put above the user. */
    private fun listed(): Flow<List<Chat>> =
        paging.map { minOf(it.list, lists.lastIndex) }.distinctUntilChanged().flatMapLatest { last ->
            combine(lists.take(last + 1).map(chats::chatList)) { shown ->
                shown.asList().flatten().distinctBy { it.id }
            }
        }

    private fun browsing(browsed: Flow<List<Chat>>): Flow<OfferedChats> =
        combine(browsed, paging) { chats, paging ->
            OfferedChats(chats, OfferedChats.Load(isLoading = paging.isLoading, pages = paging.pages))
        }

    private fun searching(
        text: String,
        alsoFound: Flow<List<Chat>>,
    ): Flow<OfferedChats> =
        combine(search.searchChats(text), flow { emit(named(text)) }, alsoFound) { result, named, also ->
            val found = named + (result as? Outcome.Success)?.value.orEmpty() + also
            val error = (result as? Outcome.Failure)?.error.takeIf { found.isEmpty() }
            OfferedChats(found.distinctBy { it.id }, OfferedChats.Load(isSearch = true, error = error))
        }.onStart { emit(OfferedChats(load = OfferedChats.Load(isSearch = true, isLoading = true))) }

    /**
     * What a search found, as TDLib knows it now: a chat only the server found is in no list at first, as TDLib asks
     * for its place after it answered the search.
     */
    private fun current(offered: OfferedChats): Flow<OfferedChats> =
        if (offered.load.isSearch) {
            chats.chats(offered.chats.mapTo(HashSet()) { it.id }).map { now ->
                offered.copy(chats = offered.chats.map { now[it.id] ?: it })
            }
        } else {
            flowOf(offered)
        }

    /** The chats that were among [ids] at any time, in that order, asked for where TDLib has not announced them. */
    private fun known(ids: Flow<Collection<Long>>): Flow<List<Chat>> =
        ids.runningFold(emptySet<Long>()) { seen, now -> seen + now }.distinctUntilChanged().flatMapLatest { seen ->
            channelFlow {
                launch { seen.forEach { chats.getChat(it) } }
                chats.chats(seen).collect { known -> send(seen.mapNotNull(known::get)) }
            }
        }

    /** What a picker shows of [offered]: no chat [hidden] now, and with none left why the last page [failed]. */
    private fun shownOf(
        offered: OfferedChats,
        hidden: Set<Long>?,
        failed: DomainError?,
    ): OfferedChats {
        if (hidden == null) return OfferedChats(load = OfferedChats.Load(isLoading = true))
        val chats = offered.chats.filterNot { it.id in hidden }
        val error = offered.load.error ?: failed.takeIf { chats.isEmpty() && !offered.load.isSearch }
        return OfferedChats(chats, offered.load.copy(error = error))
    }

    private fun isListed(chat: Chat) = lists.any { it in chat.lists || chat.positionIn(it) != null }

    /**
     * Which of the lists loads now (past the last once all are complete), whether a page does, how many did, and why
     * the last one failed.
     */
    private data class Paging(
        val list: Int = 0,
        val isLoading: Boolean = false,
        val pages: Int = 0,
        val error: DomainError? = null,
    )

    companion object {
        /** How long the query must stay unchanged before it is searched. */
        const val DEBOUNCE_MILLIS = 300L
    }
}
