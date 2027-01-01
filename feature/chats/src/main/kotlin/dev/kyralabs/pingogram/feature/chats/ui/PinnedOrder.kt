package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The order the user gives a list's pinned chats ([ChatListEvent.ReorderPinned]), a part of [ChatListViewModel]: the
 * [chatRepository] shows it at once. Refused, it is a snackbar ([effects]), and [refused] counts up, for a list that
 * showed the new order by itself. Its work runs in [scope], the view model's.
 */
internal class PinnedOrder(
    private val scope: CoroutineScope,
    private val chatRepository: ChatRepository,
    private val effects: SendChannel<ChatListEffect>,
) {
    private val refusals = MutableStateFlow(0)

    /** [ChatListUiState.refusedPinnedOrders]. */
    val refused: StateFlow<Int> = refusals.asStateFlow()

    fun set(
        list: ChatListType,
        chatIds: List<Long>,
    ) {
        scope.launch {
            chatRepository.reorderPinned(list, chatIds).onFailure { error ->
                refusals.update { it + 1 }
                effects.trySend(ChatListEffect.ShowError(error))
            }
        }
    }
}
