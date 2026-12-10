package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.component.animateItem
import dev.kyralabs.pingogram.core.ui.component.rememberItemMotion
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * The page's one list, laid out from the bottom up as the conversation's (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned
 * messages page"): it opens at the newest pin, at the bottom, and the oldest is at the top, under its month's header.
 * [months] (or [states], the loading, empty and error states, in their place) come newest first, each month a
 * segmented group of cards. Nearing the oldest pin loaded asks for older ones ([PinnedPageEvent.LoadOlder]) until
 * [PinnedPageUiState.reachedOldest]. Every item is at most `contentMaxWidth` wide and centred, inside [margin].
 */
@Suppress("LongParameterList") // The state, its months or states, the list and its padding, the margin, the events.
@Composable
internal fun PinnedPageList(
    state: PinnedPageUiState,
    months: ImmutableList<PinnedMonth>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    margin: Dp,
    onEvent: (PinnedPageEvent) -> Unit,
    states: (LazyListScope.() -> Unit)? = null,
) {
    val motion = rememberItemMotion()
    val maxWidth = MaterialTheme.sizes.contentMaxWidth
    val item = Modifier.fillMaxWidth().padding(horizontal = margin).widthIn(max = maxWidth)
    if (!state.reachedOldest && months.isNotEmpty()) LoadOlderNearTop(listState, onEvent)
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        // From the bottom up: the first item, the newest pin, sits at the bottom, where the list opens.
        reverseLayout = true,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap, Alignment.Bottom),
    ) {
        states?.invoke(this)
        months.forEach { month ->
            month.cards.forEachIndexed { index, card ->
                item(key = card.messageId, contentType = "card") {
                    PinnedCardItem(
                        card = card,
                        // Newest first, from the bottom up: the month's oldest card is its group's top.
                        shape = ListItemDefaults.segmentedShapes(month.cards.size - 1 - index, month.cards.size).shape,
                        canUnpin = state.canUnpin,
                        onEvent = onEvent,
                        modifier = item.animateItem(this, motion),
                    )
                }
            }
            // After its cards, so above them.
            item(key = "month:${month.label}", contentType = "month") {
                MonthHeader(month.label, item.animateItem(this, motion))
            }
        }
    }
}

/**
 * Asks for the next older page while the top of the list, its last items, is within [LOAD_OLDER_THRESHOLD] items of
 * the viewport, and again each time a page grows the list while it still is, as the conversation's history does.
 */
@Composable
private fun LoadOlderNearTop(
    listState: LazyListState,
    onEvent: (PinnedPageEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            val near = layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 1 - LOAD_OLDER_THRESHOLD
            near to layout.totalItemsCount
        }.distinctUntilChanged()
            .filter { (near, _) -> near }
            .collect { currentOnEvent(PinnedPageEvent.LoadOlder) }
    }
}

/** How many items from the top of the list the next older page is asked for. */
private const val LOAD_OLDER_THRESHOLD = 8

/** A month's header in `titleSmallEmphasized` `primary`, a heading. */
@Composable
private fun MonthHeader(
    label: String,
    modifier: Modifier,
) {
    Text(
        text = label,
        modifier =
            modifier
                .padding(top = MaterialTheme.spacing.large, bottom = MaterialTheme.spacing.small)
                .semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmallEmphasized,
    )
}
