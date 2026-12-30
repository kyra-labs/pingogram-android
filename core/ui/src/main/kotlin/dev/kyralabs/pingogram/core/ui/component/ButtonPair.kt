package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * A [secondary] and a [primary] button, as wide as there is room (`docs/DESIGN_SYSTEM.md` §6 "Two buttons"). They
 * stand side by side, placed by [sideBySide], while both fit there on one line with `spacing.small` between them. Where
 * they don't fit, in a long language or at a large font size, they stack instead of squeezing each other: the primary
 * above, the secondary below, each as wide as the pair. Screen readers and the Tab key go through them in the order
 * they are seen.
 *
 * A part is one button, or one `Row` of buttons that belong together, e.g. an icon button beside the primary one. Side
 * by side the row is as wide as its buttons need; give the one that takes the rest of the width when stacked a
 * `weight(1f)`.
 *
 * Their labels are [ButtonPairLabel]s, so one too long for one line even when stacked is centred in its button.
 */
@Composable
fun ButtonPair(
    secondary: @Composable () -> Unit,
    primary: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    sideBySide: ButtonPairPlacement = ButtonPairPlacement.Ends,
) {
    val gap = MaterialTheme.spacing.small
    Layout(contents = listOf(secondary, primary), modifier = modifier) { (secondaries, primaries), limits ->
        val first = secondaries.single()
        val last = primaries.single()
        val space = gap.roundToPx()
        val firstWidth = first.maxIntrinsicWidth(Constraints.Infinity)
        val lastWidth = last.maxIntrinsicWidth(Constraints.Infinity)
        val natural = firstWidth + space + lastWidth
        val width = if (limits.hasBoundedWidth) limits.maxWidth else natural
        if (natural <= width) {
            // Each no wider than it needs: a row with a weight in it would take all there is.
            sideBySide(
                first.measure(Constraints(maxWidth = firstWidth)),
                last.measure(Constraints(maxWidth = lastWidth)),
                width,
                space,
                sideBySide,
            )
        } else {
            stacked(first, last, width, space)
        }
    }
}

private fun MeasureScope.sideBySide(
    first: Placeable,
    last: Placeable,
    width: Int,
    space: Int,
    placement: ButtonPairPlacement,
): MeasureResult {
    val height = maxOf(first.height, last.height)
    return layout(width, height) {
        val lastStart = width - last.width
        val firstStart =
            when (placement) {
                ButtonPairPlacement.Ends -> 0
                ButtonPairPlacement.End -> lastStart - space - first.width
            }
        first.placeRelative(firstStart, Alignment.CenterVertically.align(first.height, height))
        last.placeRelative(lastStart, Alignment.CenterVertically.align(last.height, height))
    }
}

/** The one seen first is placed first: that is the order the Tab key follows. */
private fun MeasureScope.stacked(
    secondary: Measurable,
    primary: Measurable,
    width: Int,
    space: Int,
): MeasureResult {
    val each = Constraints(minWidth = width, maxWidth = width)
    val above = primary.measure(each)
    val below = secondary.measure(each)
    return layout(width, above.height + space + below.height) {
        above.placeRelative(0, 0)
        below.placeRelative(0, above.height + space)
    }
}

@PingogramPreviews
@Composable
private fun ButtonPairPreview() {
    PingogramPreview { Surface { ButtonPairSamples() } }
}

/** Both placements with short labels, and two labels that don't fit side by side, for the preview and the goldens. */
@Composable
internal fun ButtonPairSamples() {
    Column(
        modifier = Modifier.padding(MaterialTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
    ) {
        SamplePair("Cancel", "Save")
        SamplePair("Not now", "Restore", ButtonPairPlacement.End)
        SamplePair("Remove it from this phone", "Keep it on this phone for later")
    }
}

@Composable
private fun SamplePair(
    secondary: String,
    primary: String,
    sideBySide: ButtonPairPlacement = ButtonPairPlacement.Ends,
) {
    ButtonPair(
        secondary = {
            TextButton(onClick = {}, shapes = ButtonDefaults.shapes()) {
                ButtonPairLabel(secondary)
            }
        },
        primary = {
            Button(onClick = {}, shapes = ButtonDefaults.shapes()) {
                ButtonPairLabel(
                    text = primary,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        sideBySide = sideBySide,
    )
}
