package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalViewConfiguration
import dev.kyralabs.pingogram.core.ui.component.CarriedRowRipple
import dev.kyralabs.pingogram.core.ui.component.ListReorderState
import dev.kyralabs.pingogram.core.ui.component.rememberListReorderState
import dev.kyralabs.pingogram.core.ui.component.rememberRowCarry
import kotlinx.collections.immutable.toImmutableList

/**
 * Moving the pinned chats [ids] of a list, its first rows, by holding them (`REQUIREMENTS.md` FR-L8a): [reorder]
 * carries their [rows] (`docs/DESIGN_SYSTEM.md` §5 "Carried rows").
 */
@Stable
internal class PinnedMoves(
    private val reorder: ListReorderState<Long>,
    private val ids: List<Long>,
    private val rows: (chatId: Long) -> PinnedRow,
) {
    /** [items] as they show: the pinned ones where the finger has taken them, until the list has that order itself. */
    fun shown(items: List<ChatListItemModel>): List<ChatListItemModel> {
        val order = reorder.order
        if (order == ids) return items
        val pinned = items.subList(0, ids.size).associateBy { it.id }
        return order.mapNotNull(pinned::get) + items.subList(ids.size, items.size)
    }

    /**
     * Shows [chatId] as [content] does, without a ripple while it is in the hand. [content] gets what moves the row,
     * null if the chat is not pinned or has nothing to change places with, and its list item's interactions.
     */
    @Composable
    fun CarriedRow(
        chatId: Long,
        content: @Composable (PinnedRow?, MutableInteractionSource) -> Unit,
    ) {
        val row = if (ids.size > 1 && chatId in ids) rows(chatId) else null
        // The same one pinned or not: a chat unpinned while it is held is not dragged anymore.
        val interactions = remember { MutableInteractionSource() }
        CarriedRowRipple(reorder.takeIf { row != null }, chatId) { content(row, interactions) }
    }
}

/**
 * The [PinnedMoves] of a list's [items], the first [count] of them pinned. One more of [refusedOrders] shows the list's
 * own order again ([ChatListUiState.refusedPinnedOrders]).
 */
@Composable
internal fun rememberPinnedMoves(
    items: List<ChatListItemModel>,
    count: Int,
    refusedOrders: Int,
    listState: LazyListState,
    onEvent: (ChatListEvent) -> Unit,
): PinnedMoves {
    val ids = remember(items, count) { items.subList(0, count).map { it.id } }
    val carry = rememberRowCarry()
    val reorder =
        rememberListReorderState(listState, ids, rowKey = { it }, carry) { order ->
            if (order != ids) onEvent(ChatListEvent.ReorderPinned(order.toImmutableList()))
        }
    LaunchedEffect(refusedOrders) { if (refusedOrders > 0) reorder.takeBack() }
    val slop = LocalViewConfiguration.current.touchSlop
    val currentOnEvent by rememberUpdatedState(onEvent)
    val rows =
        remember(reorder, carry, slop) {
            val made = HashMap<Long, PinnedRow>()
            val rowOf = { id: Long -> made.getOrPut(id) { PinnedRow(id, reorder, carry, slop) { currentOnEvent(it) } } }
            rowOf
        }
    return remember(reorder, ids, rows) { PinnedMoves(reorder, ids, rows) }
}
