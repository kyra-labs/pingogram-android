package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.collections.immutable.ImmutableList

/**
 * The date of the topmost entry in a pill, a small gap below the top bars ([top] pixels down), shown while the list
 * scrolls. The pill composes again only when that date changes, not with every new message or scrolled frame; its
 * alpha is read in the draw phase.
 */
@Composable
internal fun FloatingDatePill(
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
    top: IntState,
    modifier: Modifier = Modifier,
) {
    val currentItems by rememberUpdatedState(items)
    val date by remember(listState) {
        derivedStateOf {
            val entries = currentItems
            listState.layoutInfo.visibleItemsInfo
                .lastOrNull { it.index < entries.size }
                ?.let { entries[it.index].date }
        }
    }
    val alpha =
        animateFloatAsState(
            targetValue = if (listState.isScrollInProgress) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "datePill",
        )
    val gap = MaterialTheme.spacing.small
    val pillModifier =
        remember(modifier, alpha, top, gap) {
            modifier
                .offset { IntOffset(0, top.intValue) }
                .padding(top = gap)
                .graphicsLayer { this.alpha = alpha.value }
        }
    // Composed only while scrolling and fading out, not at alpha 0 between scrolls (docs/PERFORMANCE.md, "Overdraw").
    val shows by remember(listState) { derivedStateOf { listState.isScrollInProgress || alpha.value > 0f } }
    if (shows) date?.let { DatePill(it.resolve(), pillModifier, floating = true) }
}
