package dev.kyralabs.pingogram.feature.chat.ui.search

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R

/**
 * The lines of the search's bar: the picked sender's [chip], if any, and the [counter] between the [start] and [end]
 * buttons, or on a line of their own above them where they don't fit there ([SearchBarNeeds]). The buttons stay where
 * they are at the bottom, and the bar grows upwards.
 */
@Composable
internal fun SearchBarLines(
    needs: SearchBarNeeds,
    start: @Composable () -> Unit,
    chip: @Composable () -> Unit,
    counter: @Composable () -> Unit,
    end: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = MaterialTheme.spacing.extraSmall
    val lineHeight = LocalMinimumInteractiveComponentSize.current
    Layout(
        contents = listOf(start, chip, counter, end),
        modifier = modifier,
        measurePolicy = remember(needs, gap, lineHeight) { SearchBarLinesPolicy(needs, gap, lineHeight) },
    )
}

/**
 * When the chip and the counter fit beside the buttons, in pixels: with [counterWidth], the room for the texts every
 * search shows, so the bar keeps its height as they change, or for more if the counter shows more; and with the chip
 * short of [nameCut] at most, which leaves it its avatar, its close symbol and the start of a shortened name.
 */
@Immutable
internal data class SearchBarNeeds(
    val counterWidth: Int,
    val nameCut: Int,
)

@Composable
internal fun rememberSearchBarNeeds(sender: SearchSender?): SearchBarNeeds {
    val measurer = rememberTextMeasurer()
    val style = searchCounterStyle()
    val beside = if (sender == null) 0 else with(LocalDensity.current) { 2 * MaterialTheme.spacing.small.roundToPx() }
    val searching = stringResource(R.string.search_searching)
    val noResults = stringResource(R.string.search_no_results)
    val name = sender?.name?.resolve()
    return remember(measurer, style, beside, searching, noResults, name) {
        fun widthOf(text: String) = measurer.measure(text, style, maxLines = 1).size.width
        SearchBarNeeds(
            counterWidth = maxOf(widthOf(searching), widthOf(noResults)) + beside,
            nameCut = if (name == null) 0 else (widthOf(name) - widthOf(ELLIPSIS)).coerceAtLeast(0),
        )
    }
}

/** Lays out the slots of [SearchBarLines], [gap] apart, a line above the buttons at least [lineHeight] tall. */
private class SearchBarLinesPolicy(
    private val needs: SearchBarNeeds,
    private val gap: Dp,
    private val lineHeight: Dp,
) : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<List<Measurable>>,
        constraints: Constraints,
    ): MeasureResult {
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = gap.roundToPx()
        val start = measurables[Slots.START].map { it.measure(loose) }
        val end = measurables[Slots.END].map { it.measure(loose) }
        val startWidth = start.sumOf { it.width + gap }
        val room = constraints.maxWidth - startWidth - end.sumOf { it.width + gap }
        val chip = measurables[Slots.CHIP].firstOrNull()
        val counter = measurables[Slots.COUNTER].single()
        val fits = widthNeeded(chip, counter) <= room
        val line = if (fits) room else constraints.maxWidth
        val texts = measureTexts(chip, counter, loose.copy(maxWidth = line))

        val textsHeight = texts.maxOf { it.height }
        val buttonsHeight = (start + end).maxOf { it.height }
        val above = if (fits) 0 else maxOf(textsHeight, lineHeight.roundToPx())
        val below = if (fits) maxOf(textsHeight, buttonsHeight) else buttonsHeight
        return layout(constraints.maxWidth, above + below) {
            place(start, x = 0, top = above, height = below, gap)
            place(end, x = startWidth + room + gap, top = above, height = below, gap)
            // The chip at the line's start, the counter at its end.
            val textsStart = if (fits) startWidth else 0
            val apart = line - texts.sumOf { it.width }
            place(texts, textsStart, top = 0, height = if (fits) below else above, apart)
        }
    }

    /** Places [parts] side by side from [x], [gap] apart, each in the middle of the line at [top]. */
    private fun Placeable.PlacementScope.place(
        parts: List<Placeable>,
        x: Int,
        top: Int,
        height: Int,
        gap: Int,
    ) {
        var left = x
        parts.forEach {
            it.placeRelative(left, top + (height - it.height) / 2)
            left += it.width + gap
        }
    }

    private fun widthNeeded(
        chip: Measurable?,
        counter: Measurable,
    ): Int {
        val chipWidth = chip?.let { it.maxIntrinsicWidth(Constraints.Infinity) - needs.nameCut } ?: 0
        return chipWidth + maxOf(needs.counterWidth, counter.maxIntrinsicWidth(Constraints.Infinity))
    }

    /** The [chip] at the line's start in what the [counter] at its end leaves; or the counter alone, all the line. */
    private fun measureTexts(
        chip: Measurable?,
        counter: Measurable,
        line: Constraints,
    ): List<Placeable> {
        if (chip == null) return listOf(counter.measure(line.copy(minWidth = line.maxWidth)))
        val counted = counter.measure(line)
        return listOf(chip.measure(line.copy(maxWidth = line.maxWidth - counted.width)), counted)
    }
}

/** The order of the contents of [SearchBarLines]. */
private object Slots {
    const val START = 0
    const val CHIP = 1
    const val COUNTER = 2
    const val END = 3
}

private const val ELLIPSIS = "…"
