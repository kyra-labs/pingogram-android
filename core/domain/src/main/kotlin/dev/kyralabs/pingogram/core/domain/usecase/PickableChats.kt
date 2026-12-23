package dev.kyralabs.pingogram.core.domain.usecase

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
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
    private val lists: List<ChatListType>,
    private val named: suspend (query: String) -> List<Chat> = { emptyList() },
) {
    private val paging = MutableStateFlow(Paging())

    /** Loads the next page, one at a time, until TDLib has no more of any list. */
    fun loadMore() {
        val current = paging.value
        if (current.isLoading || current.list > lists.lastIndex) return
        paging.value = current.copy(isLoading = true)
        scope.launch {
            var loaded = chats.loadChats(lists[current.list])
            // A complete list gives way to the first page of the next one.
            while ((loaded as? Outcome.Success)?.value == false) {
                val next = paging.value.list + 1
                paging.update { it.copy(list = next) }
                loaded = lists.getOrNull(next)?.let { chats.loadChats(it) } ?: break
            }
            paging.update { it.copy(isLoading = false) }
        }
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

    /** The lists' chats; a list's once the ones before it are complete, so that no page is put above the user. */
    private fun listed(): Flow<List<Chat>> =
        paging.map { minOf(it.list, lists.lastIndex) }.distinctUntilChanged().flatMapLatest { last ->
            combine(lists.take(last + 1).map(chats::chatList)) { shown ->
                shown.asList().flatten().distinctBy { it.id }
            }
        }

    private fun browsing(browsed: Flow<List<Chat>>): Flow<OfferedChats> =
        combine(browsed, paging) { chats, paging ->
            OfferedChats(chats, OfferedChats.Load(isLoading = paging.isLoading))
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

    /** Which of the lists loads now (past the last once all are complete), and whether a page does. */
    private data class Paging(
        val list: Int = 0,
        val isLoading: Boolean = false,
    )

    companion object {
        /** How long the query must stay unchanged before it is searched. */
        const val DEBOUNCE_MILLIS = 300L
    }
}
