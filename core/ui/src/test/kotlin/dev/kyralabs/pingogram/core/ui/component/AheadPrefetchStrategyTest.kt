package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListPrefetchResultScope
import androidx.compose.foundation.lazy.LazyListPrefetchScope
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState.PrefetchHandle
import org.junit.Assert.assertEquals
import org.junit.Test

/** [AheadPrefetchStrategy]: what it schedules, marks urgent and cancels as a list of 100-pixel rows scrolls. */
@OptIn(ExperimentalFoundationApi::class)
class AheadPrefetchStrategyTest {
    private val scope = RecordingPrefetchScope()
    private val strategy = AheadPrefetchStrategy(prefetch = { index -> scope.prefetch(index) })

    @Test
    fun `scrolling forward prefetches half a viewport after the last visible row, nearest first`() {
        scroll(delta = -10f, layout(firstVisible = 0, visibleCount = 10))

        // A 1,000-pixel viewport of 100-pixel rows: half a viewport is five rows.
        assertEquals(listOf(10, 11, 12, 13, 14), scope.scheduled)
        assertEquals(emptyList<Int>(), scope.cancelled)
    }

    @Test
    fun `scrolling on schedules only the rows new to the window and lets go of those now in view`() {
        scroll(delta = -10f, layout(firstVisible = 0, visibleCount = 10))
        scroll(delta = -200f, layout(firstVisible = 2, visibleCount = 10))

        assertEquals(listOf(10, 11, 12, 13, 14, 15, 16), scope.scheduled)
        assertEquals(listOf(10, 11), scope.cancelled)
    }

    @Test
    fun `turning back cancels what was ahead and prefetches before the first visible row`() {
        scroll(delta = -10f, layout(firstVisible = 20, visibleCount = 10))
        scope.scheduled.clear()

        scroll(delta = 10f, layout(firstVisible = 20, visibleCount = 10))

        assertEquals(listOf(30, 31, 32, 33, 34), scope.cancelled)
        assertEquals(listOf(19, 18, 17, 16, 15), scope.scheduled)
    }

    @Test
    fun `small rows are capped at the most it prefetches at once`() {
        scroll(delta = -10f, layout(firstVisible = 0, visibleCount = 50, rowSize = 20))

        assertEquals((50..57).toList(), scope.scheduled)
    }

    @Test
    fun `the window stops at the ends of the list`() {
        scroll(delta = -10f, layout(firstVisible = 88, visibleCount = 10, total = 100))
        assertEquals(listOf(98, 99), scope.scheduled)

        scope.scheduled.clear()
        scroll(delta = 10f, layout(firstVisible = 2, visibleCount = 10))
        assertEquals(listOf(1, 0), scope.scheduled)
    }

    @Test
    fun `the nearest row is urgent once the next scroll would bring it into view`() {
        scroll(delta = -10f, layout(firstVisible = 0, visibleCount = 10, lastRowOverhang = 50))
        assertEquals(emptyList<Int>(), scope.urgent)

        scroll(delta = -60f, layout(firstVisible = 0, visibleCount = 10, lastRowOverhang = 50))
        assertEquals(listOf(10), scope.urgent)
    }

    @Test
    fun `a change to the items cancels what fell outside the window`() {
        scroll(delta = -10f, layout(firstVisible = 0, visibleCount = 10))

        with(strategy) { scope.onVisibleItemsUpdated(layout(firstVisible = 0, visibleCount = 10, total = 12)) }

        assertEquals(listOf(12, 13, 14), scope.cancelled)
    }

    private fun scroll(
        delta: Float,
        layoutInfo: LazyListLayoutInfo,
    ) = with(strategy) { scope.onScroll(delta, layoutInfo) }

    /**
     * [visibleCount] rows of [rowSize] pixels from [firstVisible], in a 1,000-pixel viewport; the last visible row
     * reaches [lastRowOverhang] pixels past the viewport's end.
     */
    private fun layout(
        firstVisible: Int,
        visibleCount: Int,
        rowSize: Int = 100,
        total: Int = 1_000,
        lastRowOverhang: Int = 0,
    ): LazyListLayoutInfo {
        val start = VIEWPORT + lastRowOverhang - visibleCount * rowSize
        val rows =
            (0 until visibleCount).map { position ->
                Row(index = firstVisible + position, offset = start + position * rowSize, size = rowSize)
            }
        return Layout(rows, total)
    }

    private data class Row(
        override val index: Int,
        override val offset: Int,
        override val size: Int,
    ) : LazyListItemInfo {
        override val key: Any = index
    }

    private class Layout(
        override val visibleItemsInfo: List<LazyListItemInfo>,
        override val totalItemsCount: Int,
    ) : LazyListLayoutInfo {
        override val viewportStartOffset = 0
        override val viewportEndOffset = VIEWPORT
    }

    private class RecordingPrefetchScope : LazyListPrefetchScope {
        val scheduled = mutableListOf<Int>()
        val cancelled = mutableListOf<Int>()
        val urgent = mutableListOf<Int>()

        override fun schedulePrefetch(
            index: Int,
            onPrefetchFinished: (LazyListPrefetchResultScope.() -> Unit)?,
        ): PrefetchHandle = error("The strategy schedules through its prefetch function")

        fun prefetch(index: Int): AheadPrefetchStrategy.Prefetch {
            scheduled += index
            return object : AheadPrefetchStrategy.Prefetch {
                override fun cancel() {
                    cancelled += index
                }

                override fun markAsUrgent() {
                    urgent += index
                }
            }
        }
    }

    private companion object {
        const val VIEWPORT = 1_000
    }
}
