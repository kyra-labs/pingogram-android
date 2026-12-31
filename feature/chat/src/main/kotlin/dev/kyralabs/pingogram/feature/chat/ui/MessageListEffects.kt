package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

// What the message list reports and follows, read from its layout, outside the items (docs/PERFORMANCE.md §4).

/**
 * Reports whether [listState] shows its oldest entry, or one within [LOAD_MORE_THRESHOLD] of it
 * ([ChatEvent.NearOldestChanged]), and the same for its newest one ([ChatEvent.NearNewestChanged]): on every change,
 * read from the layout with the load that layout shows ([MessageJumpState.laidOutLoad]), so also after a page that
 * leaves the list as it was, and false for both once the list leaves the screen. The newest one is reported anew as the
 * history comes to reach the chat's end or no longer does ([reachedEnd]): a list that was there already then loads the
 * messages that were missed after it.
 */
@Composable
internal fun ReportNearEnds(
    listState: LazyListState,
    jumpState: MessageJumpState,
    reachedEnd: Boolean,
    onEvent: (ChatEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState, jumpState) {
        try {
            snapshotFlow {
                val layout = listState.layoutInfo
                val count = layout.totalItemsCount
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                val isNear = count > 0 && lastVisible >= count - 1 - LOAD_MORE_THRESHOLD
                ChatEvent.NearOldestChanged(isNear, jumpState.laidOutLoad)
            }.distinctUntilChanged()
                .collect { currentOnEvent(it) }
        } finally {
            // Leaving the screen, or the list.
            currentOnEvent(ChatEvent.NearOldestChanged(false, jumpState.laidOutLoad))
        }
    }
    LaunchedEffect(listState, jumpState, reachedEnd) {
        try {
            snapshotFlow {
                val layout = listState.layoutInfo
                val firstVisible = layout.visibleItemsInfo.firstOrNull()?.index ?: Int.MAX_VALUE
                val isNear = layout.totalItemsCount > 0 && firstVisible <= LOAD_MORE_THRESHOLD
                ChatEvent.NearNewestChanged(isNear, jumpState.laidOutLoad)
            }.distinctUntilChanged()
                .collect { currentOnEvent(it) }
        } finally {
            currentOnEvent(ChatEvent.NearNewestChanged(false, jumpState.laidOutLoad))
        }
    }
}

/**
 * Reports the messages of the entries [listState] shows, wholly or in part ([ChatEvent.MessagesVisible]): on every
 * change of them, as the list scrolls or messages come and go, and none once the list leaves the screen. Read from the
 * layout, outside the items (`docs/PERFORMANCE.md` §4). A frame of a scroll only compares the keys of the entries at
 * both ends of the screen; the ids are gathered, by key, when those or the items change. With them goes the load that
 * layout shows ([MessageJumpState.laidOutLoad]). While [held] (the message menu covers the list), the last report
 * stands: nothing that comes on screen then counts as read before the menu is gone.
 */
@Composable
internal fun ReportVisibleMessages(
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
    jumpState: MessageJumpState,
    held: () -> Boolean,
    onEvent: (ChatEvent) -> Unit,
) {
    val currentItems by rememberUpdatedState(items)
    val currentHeld by rememberUpdatedState(held)
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState, jumpState) {
        try {
            val ends =
                snapshotFlow {
                    val visible = listState.layoutInfo.visibleItemsInfo
                    Triple(visible.firstOrNull()?.key, visible.lastOrNull()?.key, jumpState.laidOutLoad)
                }
            // By key, as the layout can be a frame behind the items: a new message shifts every index.
            val itemsByKey = snapshotFlow { currentItems }.map { items -> items.associateBy { it.key } }
            combine(ends, itemsByKey, snapshotFlow { currentHeld() }) { (_, _, loadId), byKey, isHeld ->
                if (isHeld) return@combine null
                val visible = listState.layoutInfo.visibleItemsInfo
                ChatEvent.MessagesVisible(visible.flatMapTo(HashSet()) { byKey[it.key]?.messageIds.orEmpty() }, loadId)
            }.filterNotNull()
                .distinctUntilChanged()
                .collect { currentOnEvent(it) }
        } finally {
            currentOnEvent(ChatEvent.MessagesVisible(emptySet()))
        }
    }
}

/**
 * Each time the user starts dragging [listState]: reports it ([PinnedEvent.ListDragged]), so the pinned messages bar
 * follows the screen again after a tap chose its message, and hides the keyboard, as one scrolls up to read what came
 * before. The list's own scrolls (to the newest message, to a reply or a pinned message, as new messages arrive) are
 * no drags, so they leave both. The composer keeps its focus, its text and its draft; a tap on it brings the keyboard
 * back.
 */
@Composable
internal fun ReportListDrags(
    listState: LazyListState,
    onEvent: (ChatEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    val keyboard by rememberUpdatedState(LocalSoftwareKeyboardController.current)
    LaunchedEffect(listState) {
        listState.interactionSource.interactions
            .filterIsInstance<DragInteraction.Start>()
            .collect {
                keyboard?.hide()
                currentOnEvent(PinnedEvent.ListDragged)
            }
    }
}

/**
 * The messages an entry shows: a message, every item of an album; none for dates and the divider, nor for a sponsored
 * message, which [ReportSponsoredViews] reports only once it is wholly on screen.
 */
internal val ChatItem.messageIds: List<Long>
    get() =
        when (this) {
            is ChatItem.Bubble -> album?.messageIds ?: listOf(id)
            is ChatItem.Service -> listOf(id)
            is ChatItem.DateSeparator, is ChatItem.UnreadDivider, is ChatItem.Sponsored -> emptyList()
        }

/**
 * Reports each sponsored card once it lies wholly inside the list's viewport within its content padding, clear of the
 * top bar and the composer ([SponsoredEvent.Viewed]): TDLib counts a sponsored message as viewed only once its whole
 * text is on screen. A card taller than the viewport (a large font in landscape) counts once it fills it. Read from
 * the layout, outside the items (`docs/PERFORMANCE.md` §4); while no card is among the items, a frame only checks that.
 * The cards are gathered by key when the items change, so a frame of a scroll only looks up the entries it shows.
 * None counts while [held], as the message menu covers the list.
 */
@Composable
internal fun ReportSponsoredViews(
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
    held: () -> Boolean,
    onEvent: (ChatEvent) -> Unit,
) {
    val currentItems by rememberUpdatedState(items)
    val currentHeld by rememberUpdatedState(held)
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState) {
        // The ids of the cards by key, for the items they were gathered from; read in the flow's block only.
        var gatheredFrom: List<ChatItem>? = null
        var cards = emptyMap<Any, Long>()
        snapshotFlow {
            val items = currentItems
            if (items !== gatheredFrom) {
                gatheredFrom = items
                cards = items.sponsoredCardIds()
            }
            when {
                cards.isEmpty() -> emptySet()
                currentHeld() -> null
                else -> listState.layoutInfo.run { visibleItemsInfo.viewedCards(cards, viewport) }
            }
        }.filterNotNull()
            .distinctUntilChanged()
            .collect { ids -> ids.forEach { currentOnEvent(SponsoredEvent.Viewed(it)) } }
    }
}

/**
 * The ids of [cards] these entries show wholly within [viewport], or filling it; the one empty set while they show
 * none, so a frame of a scroll past no card makes nothing.
 */
internal fun List<LazyListItemInfo>.viewedCards(
    cards: Map<Any, Long>,
    viewport: Int,
): Set<Long> {
    var viewed: MutableSet<Long>? = null
    // By index: a frame of a scroll makes no iterator either.
    for (index in indices) {
        val info = get(index)
        val id = cards[info.key] ?: continue
        val end = info.offset + info.size
        val whole = info.offset >= 0 && end <= viewport
        val fills = info.size > viewport && info.offset <= 0 && end >= viewport
        if (whole || fills) (viewed ?: HashSet<Long>().also { viewed = it }).add(id)
    }
    return viewed ?: emptySet()
}

/** The ids of the sponsored cards among these entries, by their entries' keys. */
private fun List<ChatItem>.sponsoredCardIds(): Map<Any, Long> =
    buildMap { this@sponsoredCardIds.forEach { if (it is ChatItem.Sponsored) put(it.key, it.card.id) } }

/**
 * Brings a new newest entry into view when the list showed the newest one: a lazy list keeps its first visible
 * entry in place by key, which would leave a message added below it out of view. Elsewhere in the history the list
 * stays where the user scrolled to, and the jump button leads down. Only for what arrives at the chat's end
 * ([reachedEnd], before and after): a newer page coming in below stays below.
 *
 * Asked for after the composition that brings the entry and before the list measures it ([SideEffect]), so the entry
 * is laid out in view in the frame it arrives: it rises there with the entries above, which glide up to make room.
 * Asked for a frame later, the list would first lay the entry out of view and then jump to it, animating nothing.
 *
 * The first of [items] and the newest message ([newestMessageKey]) differ while a sponsored message is pinned below
 * every message, where a new message arrives above it. The list follows either: a new message, and a sponsored message
 * placed below the newest one. While [held], as the message menu covers the list, it follows nothing: the page stays
 * where it is under the menu, and after it.
 *
 * The entries that came below all others, where the list was at its end, are [rising]. Above a pinned sponsored
 * message, which they would cross, new entries fade in at their place, and so they do in a list that was not quite at
 * its end, whose entries the scroll there puts at their new places at once. An album at the end that changes its
 * height moves with those above it on the same conditions.
 */
@Composable
internal fun FollowNewestMessage(
    items: ImmutableList<ChatItem>,
    reachedEnd: Boolean,
    listState: LazyListState,
    held: () -> Boolean,
    rising: RisingRows,
) {
    val shown = remember { ShownNewest(items, reachedEnd) }
    SideEffect {
        val previous = shown.items
        val previousKey = previous.firstOrNull()?.key
        val previousMessageKey = previous.newestMessageKey()
        val previousReachedEnd = shown.reachedEnd
        shown.items = items
        shown.reachedEnd = reachedEnd
        val changed = items.firstOrNull()?.key != previousKey || items.newestMessageKey() != previousMessageKey
        if (!previousReachedEnd || !reachedEnd || held()) return@SideEffect
        // Entries may have come with it (a date separator), so the previous newest ones are looked up by key, in the
        // layout the list last measured, the one on screen.
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.none { it.key == previousKey || it.key == previousMessageKey }) return@SideEffect
        val atEnd = !listState.canScrollBackward && visible.first().key == previousKey
        if (atEnd) rising.expect(items, previous)
        if (changed) listState.requestScrollToItem(0)
    }
}

/**
 * Keeps the messages on screen in place when only reactions change (ROADMAP v2.8.0, reported on Reddit). A message's
 * reaction row appearing or going away changes its height, and the list, laid out from the newest message up, keeps
 * its bottom entry in place: the reacted message and every message above it would jump by the row's height. Away from
 * the newest message, the entry at the top of the screen keeps its place instead, so the row pushes the newer
 * messages below it down. At the newest message the list keeps showing it, and a scroll in progress is left alone.
 *
 * Asked for after the composition that brings the change and before the list measures it ([SideEffect]), as
 * [FollowNewestMessage] is, so no frame shows the messages moved.
 */
@Composable
internal fun KeepPlaceOnReactions(
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
) {
    val shown = remember { ShownItems(items) }
    SideEffect {
        val previous = shown.items
        shown.items = items
        val keepsPlace = listState.canScrollBackward && !listState.isScrollInProgress
        if (!keepsPlace || !previous.onlyReactionsChanged(items)) return@SideEffect
        // Reverse layout: the last visible entry is the top one. A negative offset keeps it that far from the start.
        val top = listState.layoutInfo.visibleItemsInfo.lastOrNull() ?: return@SideEffect
        listState.requestScrollToItem(top.index, -top.offset)
    }
}

/** The entries [KeepPlaceOnReactions] last saw. */
private class ShownItems(
    var items: ImmutableList<ChatItem>,
)

/** Whether [next] has the same entries in the same order and some messages' reactions are all that changed. */
private fun List<ChatItem>.onlyReactionsChanged(next: List<ChatItem>): Boolean =
    size == next.size &&
        indices.any { this[it] !== next[it] } &&
        indices.all { index ->
            val old = this[index]
            val new = next[index]
            old === new ||
                (
                    old is ChatItem.Bubble &&
                        new is ChatItem.Bubble &&
                        old.reactions != new.reactions &&
                        old.copy(reactions = new.reactions) == new
                )
        }

/** The entries [FollowNewestMessage] last saw, and whether the history then reached the chat's end. */
private class ShownNewest(
    var items: ImmutableList<ChatItem>,
    var reachedEnd: Boolean,
)

/** The key of the newest entry that is not a sponsored message; null if there is none. */
internal fun List<ChatItem>.newestMessageKey(): Any? = firstOrNull { it !is ChatItem.Sponsored }?.key

/** How close to the oldest or newest loaded message the list asks for more: about half a page of entries ahead. */
internal const val LOAD_MORE_THRESHOLD = 20
