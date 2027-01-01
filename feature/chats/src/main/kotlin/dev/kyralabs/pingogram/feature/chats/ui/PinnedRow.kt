package dev.kyralabs.pingogram.feature.chats.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.kyralabs.pingogram.core.ui.component.ListReorderState
import dev.kyralabs.pingogram.core.ui.component.RowCarry
import dev.kyralabs.pingogram.core.ui.component.carriedRow
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.toImmutableList

/**
 * The row of [chatId], a pinned chat that is moved by holding it. Its long press ([onLongClick]) lifts it; the finger
 * then takes it along, and neither the row nor the list nor the folders swipe or scroll. Let go where it was, the chat
 * is selected. Without a finger (a keyboard, a screen reader) and in selection mode a long press does what it does on
 * any row.
 */
@Stable
internal class PinnedRow(
    private val chatId: Long,
    private val reorder: ListReorderState<Long>,
    private val carry: RowCarry,
    private val slop: Float,
    private val onEvent: (ChatListEvent) -> Unit,
) {
    /** Changes only as the row is taken, and once it is in its place. */
    val isMoving by derivedStateOf { reorder.draggedId == chatId }

    private val lifted by derivedStateOf { carry.held == chatId }

    /** Whether the row is in the hand, on `secondaryContainer`: until it is down in its place. Read it as it draws. */
    val isLifted = { lifted }

    /** Where the finger on the row came down; null without one. */
    private var finger: Offset? = null
    private var way = Offset.Zero
    private var hasMoved = false
    private var isHeld = false

    fun onLongClick(isSelecting: Boolean) {
        val finger = finger
        if (finger == null || isSelecting) {
            onEvent(ChatListEvent.ChatLongClicked(chatId))
        } else {
            // The list item's long press is felt already.
            reorder.start(chatId, grip = finger.y, isFelt = false)
            // Not while another finger holds another chat.
            isHeld = reorder.held == chatId
        }
    }

    /** "Move up" and "Move down" for screen readers, where there is a place to move to. */
    fun actions(resources: Resources): List<CustomAccessibilityAction> {
        val order = reorder.order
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

    /**
     * Moves the row, and shows it as it is carried. While it can be taken ([enabled]), it gives under a finger. Its
     * list item has the [interactions], and hears from them that it is dragged.
     */
    @Composable
    fun Modifier.movable(
        interactions: MutableInteractionSource,
        enabled: Boolean,
    ): Modifier =
        pointerInput(this@PinnedRow) { awaitEachGesture { follow() } }
            .carriedRow(reorder, chatId, interactions, rowInsets(), enabled)

    /** Follows a finger from when it comes down until it lifts, ahead of the row's swipe, the folders' and the list. */
    private suspend fun AwaitPointerEventScope.follow() {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        finger = down.position
        way = Offset.Zero
        hasMoved = false
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (isHeld && change != null) hold(change, event)
            } while (change?.pressed == true)
        } finally {
            finger = null
            if (isHeld) letGo(uptimeMillis = null, isLifted = false)
        }
    }

    /** The held row goes where its finger does ([change]); nothing else hears of the [event]. */
    private fun hold(
        change: PointerInputChange,
        event: PointerEvent,
    ) {
        if (change.pressed) {
            val moved = change.positionChange()
            way += moved
            hasMoved = hasMoved || way.getDistance() > slop
            if (reorder.held == chatId) reorder.drag(moved.y, change.uptimeMillis, sideways = moved.x)
        } else {
            // A touch the system took away comes consumed.
            letGo(change.uptimeMillis, isLifted = !change.isConsumed)
        }
        event.changes.forEach { it.consume() }
    }

    private fun letGo(
        uptimeMillis: Long?,
        isLifted: Boolean,
    ) {
        isHeld = false
        if (reorder.held == chatId) reorder.end(uptimeMillis)
        if (isLifted && !hasMoved) onEvent(ChatListEvent.ChatLongClicked(chatId))
    }
}

/** This row, moved by a finger if it is a [pinned] chat's ([PinnedRow.movable]). */
@Composable
internal fun Modifier.movedByHand(
    pinned: PinnedRow?,
    interactions: MutableInteractionSource,
    enabled: Boolean,
): Modifier = if (pinned == null) this else with(pinned) { movable(interactions, enabled) }

/** The place of row [index] in the group of the [count] pinned chats, which come first; null for the others. */
internal fun pinnedSegment(
    index: Int,
    count: Int,
): RowSegment? = if (index < count) RowSegment(index, count) else null

/** A pinned chat in the hand. */
@PingogramPreviews
@Composable
private fun PinnedRowPreview() =
    // Without a ripple, as the list shows it (CarriedRowRipple).
    CompositionLocalProvider(LocalRippleConfiguration provides null) { HeldRow() }

@Composable
private fun HeldRow() {
    val interactions = remember { MutableInteractionSource() }
    LaunchedEffect(interactions) { interactions.emit(DragInteraction.Start()) }
    PingogramPreview {
        ChatListItem(
            item = ChatListPreviewData.items.first(),
            onClick = {},
            segment = RowSegment(0, 2),
            interactions = interactions,
            isLifted = { true },
        )
    }
}
