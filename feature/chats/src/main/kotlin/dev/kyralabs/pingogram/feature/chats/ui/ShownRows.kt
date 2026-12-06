package dev.kyralabs.pingogram.feature.chats.ui

import android.os.Build
import android.os.Trace
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * While the list is the one shown ([active]), tells [onEvent] which chats' rows it shows ([ChatListEvent.RowsShown]),
 * each time the rows on screen change: the first or last visible row, or how many rows there are. A scroll within a row
 * reads only the layout, without a new set. Each change also sets the list's trace counters ([ShownRowsTrace]).
 */
@Composable
internal fun ReportShownRows(
    listState: LazyListState,
    active: Boolean,
    onEvent: (ChatListEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState, active) {
        if (!active) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val visible = layout.visibleItemsInfo
            ShownRange(visible.firstOrNull()?.index ?: -1, visible.lastOrNull()?.index ?: -1, layout.totalItemsCount)
        }.distinctUntilChanged()
            .collect { range ->
                ShownRowsTrace.set(range.first, range.last, range.total)
                val chatIds =
                    listState.layoutInfo.visibleItemsInfo.mapNotNullTo(
                        HashSet(),
                    ) { item -> item.key as? Long }
                currentOnEvent(ChatListEvent.RowsShown(chatIds))
            }
    }
}

/** The rows a list shows: the first and last visible, of [total]. */
private data class ShownRange(
    val first: Int,
    val last: Int,
    val total: Int,
)

/**
 * The trace counters of the rows the chat list shows (`docs/PERFORMANCE.md` §9): [FIRST_VISIBLE], [LAST_VISIBLE] and
 * [ITEMS], set at each change [ReportShownRows] reads, so a trace shows whether the rows shown jumped or the number of
 * rows changed before a long frame. They are set once the change is read, after the frame that laid it out.
 * They cost a check of a flag while no trace records the app, and need Android 10 or later.
 */
internal object ShownRowsTrace {
    const val FIRST_VISIBLE = "chatList.firstVisible"
    const val LAST_VISIBLE = "chatList.lastVisible"
    const val ITEMS = "chatList.items"

    /** Sets the counters to [first], [last] and [total] through [counter], by default the platform's while it traces. */
    fun set(
        first: Int,
        last: Int,
        total: Int,
        counter: (name: String, value: Long) -> Unit = ::setPlatformCounter,
    ) {
        counter(FIRST_VISIBLE, first.toLong())
        counter(LAST_VISIBLE, last.toLong())
        counter(ITEMS, total.toLong())
    }

    private fun setPlatformCounter(
        name: String,
        value: Long,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()) Trace.setCounter(name, value)
    }
}
