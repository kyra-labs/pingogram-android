package dev.kyralabs.pingogram.feature.chats.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** The row of [chatId], a pinned chat that can change places with the others of its list, in [order]. */
@Immutable
internal data class PinnedRow(
    private val chatId: Long,
    private val order: ImmutableList<Long>,
) {
    /** "Move up" and "Move down" for screen readers, where there is a place to move to. */
    fun actions(
        resources: Resources,
        onEvent: (ChatListEvent) -> Unit,
    ): List<CustomAccessibilityAction> {
        val at = order.indexOf(chatId)

        fun move(
            @StringRes label: Int,
            to: Int,
        ) = if (to in order.indices) {
            CustomAccessibilityAction(resources.getString(label)) {
                val moved = order.toMutableList().apply { add(to, removeAt(at)) }
                onEvent(ChatListEvent.ReorderPinned(moved.toImmutableList()))
                true
            }
        } else {
            null
        }
        return listOfNotNull(move(R.string.chat_list_move_up, at - 1), move(R.string.chat_list_move_down, at + 1))
    }
}

/** The [PinnedRow]s of a list's [items] by their chats: the first [count] of them. */
internal fun pinnedRows(
    items: List<ChatListItemModel>,
    count: Int,
): Map<Long, PinnedRow> {
    val order = items.subList(0, count).map { it.id }.toImmutableList()
    return order.associateWith { PinnedRow(it, order) }
}

/** The place of row [index] in the group of the [count] pinned chats, which come first; null for the others. */
internal fun pinnedSegment(
    index: Int,
    count: Int,
): RowSegment? = if (index < count) RowSegment(index, count) else null
