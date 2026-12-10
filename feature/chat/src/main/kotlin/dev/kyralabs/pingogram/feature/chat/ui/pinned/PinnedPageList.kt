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

/**
 * The page's one list, below the top bar: [months] (or [states], the loading, empty and error states, in their place)
 * under their headers, each month a segmented group of cards, newest first. Every item is at most `contentMaxWidth`
 * wide and centred, inside [margin].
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
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        states?.invoke(this)
        months.forEach { month ->
            item(key = "month:${month.label}", contentType = "month") {
                MonthHeader(month.label, item.animateItem(this, motion))
            }
            month.cards.forEachIndexed { index, card ->
                item(key = card.messageId, contentType = "card") {
                    PinnedCardItem(
                        card = card,
                        shape = ListItemDefaults.segmentedShapes(index, month.cards.size).shape,
                        canUnpin = state.canUnpin,
                        onEvent = onEvent,
                        modifier = item.animateItem(this, motion),
                    )
                }
            }
        }
    }
}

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
