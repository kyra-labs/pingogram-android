package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

/**
 * Reports where the list of [content] rests ([ChatEvent.Rested]): each time it comes to rest, and as it leaves the
 * screen, also in the middle of a scroll. Nothing before it has moved to its anchor ([jumpState]), as until then it
 * does not show what the conversation opens at. Read from the layout, outside the items (`docs/PERFORMANCE.md` §4),
 * and not while it scrolls. [leadingEntries] come before the items.
 */
@Composable
internal fun ReportListPlace(
    content: ChatContent.Content,
    listState: LazyListState,
    jumpState: MessageJumpState,
    leadingEntries: Int,
    onEvent: (ChatEvent) -> Unit,
) {
    val currentContent by rememberUpdatedState(content)
    val currentLeading by rememberUpdatedState(leadingEntries)
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState, jumpState) {
        fun place() =
            if (jumpState.movedToAnchor == currentContent.anchor.id) {
                listState.placeIn(currentContent, currentLeading)
            } else {
                null
            }
        try {
            snapshotFlow { if (listState.isScrollInProgress) null else place() }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { currentOnEvent(ChatEvent.Rested(it)) }
        } finally {
            place()?.let { currentOnEvent(ChatEvent.Rested(it)) }
        }
    }
}

/**
 * Where this list rests: its newest message above the bottom padding. Null without one on screen, or while the layout
 * is a frame behind [content]'s items.
 */
private fun LazyListState.placeIn(
    content: ChatContent.Content,
    leadingEntries: Int,
): ListPlace? =
    layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { entry ->
        content.items
            .getOrNull(entry.index - leadingEntries)
            ?.takeIf { it.key == entry.key && entry.offset + entry.size > 0 }
            ?.messageIds
            ?.maxOrNull()
            ?.let { newest ->
                ListPlace(
                    messageId = newest,
                    // Offsets run from the start of the reverse layout, the bottom.
                    scroll = EntryScroll(below = -entry.offset, height = entry.size),
                    atEnd = content.reachedEnd && !canScrollBackward,
                )
            }
    }
