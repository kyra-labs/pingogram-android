package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

/** Where a carried row's upper edge is in each place it may take ([tops], by index), from its present one. */
internal class RowPlaces(
    private val tops: Map<Int, Float>,
    private val lastIndex: Int,
) {
    fun topOf(index: Int): Float = tops.getValue(index)

    fun nearestTo(top: Float): Int = tops.minBy { abs(it.value - top) }.key

    /** The same places, from the one at [index]. */
    fun from(index: Int): RowPlaces = RowPlaces(tops.mapValues { it.value - topOf(index) }, lastIndex)

    /** How far [top] is past the first place (negative) or its last one; 0 between, or if that is not in sight. */
    fun past(top: Float): Float {
        val first = tops[0]
        val last = tops[lastIndex]
        return when {
            first != null && top < first -> top - first
            last != null && top > last -> top - last
            else -> 0f
        }
    }
}

/**
 * The places the row [at] may take among the rows [keys]: each where its upper edge would be once the rows between have
 * made way. Only those among rows on the screen, whose heights are known.
 */
internal fun LazyListState.placesAround(
    keys: List<Any>,
    at: Int,
): RowPlaces {
    val heights = rowHeights()
    val tops = mutableMapOf(at to 0f)
    var top = 0f
    for (index in at - 1 downTo 0) {
        top -= heights[keys[index]] ?: break
        tops[index] = top
    }
    top = 0f
    for (index in at + 1..keys.lastIndex) {
        top += heights[keys[index]] ?: break
        tops[index] = top
    }
    return RowPlaces(tops, keys.lastIndex)
}

/**
 * How far row [key] goes as its rows change from the order [keys] to [next]: by the heights of those now above it or
 * not above it anymore. 0 if one of them is not on the screen, or the row is not in both.
 */
internal fun LazyListState.wayOf(
    key: Any,
    keys: List<Any>,
    next: List<Any>,
): Float {
    if (key !in keys || key !in next) return 0f
    val heights = rowHeights()
    val above = keys.takeWhile { it != key }.toSet()
    val aboveNext = next.takeWhile { it != key }.toSet()
    val ways = (aboveNext - above).map(heights::get) + (above - aboveNext).map { heights[it]?.unaryMinus() }
    return if (null in ways) 0f else ways.filterNotNull().sum().toFloat()
}

/** The heights of the rows on the screen by their keys, each with the space after it. */
private fun LazyListState.rowHeights(): Map<Any, Int> {
    val layout = layoutInfo
    return layout.visibleItemsInfo.associate { it.key to it.size + layout.mainAxisItemSpacing }
}

/**
 * Keeps the list where it is as its rows [keys] change places. A lazy list follows its first row in sight, so carrying
 * that one down, or another one to its place, would scroll it.
 */
internal fun LazyListState.keepPlace(keys: List<Any>) {
    val first = layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItemIndex }
    if (first != null && first.key in keys) requestScrollToItem(firstVisibleItemIndex, firstVisibleItemScrollOffset)
}

/** How heavy a row gets past the ends of its group: at most [limit] past them, most of it within [distance]. */
internal class RowPull(
    private val limit: Float,
    private val distance: Float,
) {
    /** Where a row shows that the finger has at [held]. */
    fun shown(
        held: Float,
        places: RowPlaces,
    ): Float {
        val past = places.past(held)
        return held - past + of(past)
    }

    /** How far a row goes that the finger pulls [by] where it has no place. */
    fun of(by: Float): Float = sign(by) * limit * (1 - exp(-abs(by) / distance))

    /** Where the finger has a row that shows at [shown]. */
    fun held(
        shown: Float,
        places: RowPlaces,
    ): Float {
        val past = places.past(shown)
        // At the limit itself the finger would be endlessly far.
        val part = (abs(past) / limit).coerceAtMost(MOST_PULLED)
        return shown - past - sign(past) * distance * ln(1 - part)
    }
}

private const val MOST_PULLED = 0.95f
