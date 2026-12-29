package dev.kyralabs.pingogram.core.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.abs

/**
 * Checks that two buttons that don't fit side by side are stacked, as `ButtonPair` (`core:ui`) does: the one with the
 * label [primary] above the one with [secondary], both from one margin of the window to the other, and every line of
 * their labels centred. Give them labels so long that each needs two lines.
 */
fun SemanticsNodeInteractionsProvider.assertStacked(
    primary: String,
    secondary: String,
) {
    val window = onRoot().fetchSemanticsNode().size.width
    val above = onNodeWithText(primary).fetchSemanticsNode().boundsInRoot
    val below = onNodeWithText(secondary).fetchSemanticsNode().boundsInRoot
    check(above.bottom < below.top) { "\"$primary\" at $above is not above \"$secondary\" at $below" }
    check(above.left == below.left && above.right == below.right) { "not equally wide: $above and $below" }
    check(above.left == window - above.right) { "not from margin to margin of $window: $above" }
    listOf(primary, secondary).forEach { label ->
        val text = layoutOf(label)
        check(text.lineCount > 1) { "\"$label\" fits on one line: give it a longer one" }
        repeat(text.lineCount) { line ->
            val centre = (text.getLineLeft(line) + text.getLineRight(line)) / 2
            check(abs(centre - text.size.width / 2f) <= 1f) { "line $line of \"$label\" is not centred" }
        }
    }
}

private fun SemanticsNodeInteractionsProvider.layoutOf(label: String): TextLayoutResult {
    val layouts = mutableListOf<TextLayoutResult>()
    onNodeWithText(label, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    return layouts.single()
}
