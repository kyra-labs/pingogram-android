package dev.kyralabs.pingogram.core.testing

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import java.util.BitSet
import kotlin.math.abs

/**
 * Checks what a press leaves of a `ButtonGroup`'s other buttons (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs"): in every
 * frame from the touch to the end of the release, each button that is not [pressed] shows its whole content, as large
 * as at rest and with the same pixels, wherever the press moved it; the pressed ones grow, their content as large as
 * before; and the row starts and ends where it did. For rows whose buttons are all on screen and light, with dark
 * content (the light theme), and without a ripple (`LocalRippleConfiguration`), which Android fades in its own time.
 *
 * @param buttons matches every button of the row, in its order.
 * @param pressed the buttons held down together, by their index.
 */
fun ComposeTestRule.assertPressKeepsContents(
    buttons: SemanticsMatcher,
    vararg pressed: Int,
) {
    val rest = looks(buttons)
    val grown = mutableSetOf<Int>()
    onEachFrameOfPress(buttons, *pressed) { frame ->
        val now = looks(buttons)
        grown += pressed.filter { now[it].bounds.width > rest[it].bounds.width }
        val what = "Buttons ${pressed.toList()} pressed, frame $frame"
        val row = rest.minOf { it.bounds.left } to rest.maxOf { it.bounds.right }
        val rowNow = now.minOf { it.bounds.left } to now.maxOf { it.bounds.right }
        check(row == rowNow) { "$what: the row is at $rowNow, not $row" }
        now.forEachIndexed { index, look ->
            val problem = look.content.differenceFrom(rest[index].content, exact = index !in pressed)
            check(problem == null) { "$what: button $index's content $problem" }
        }
    }
    check(grown == pressed.toSet()) { "Buttons ${pressed.toSet() - grown} did not grow when pressed" }
}

/**
 * Holds the buttons [pressed] down together, for less than a long press, lets them go, and calls [onFrame] in each
 * frame until their springs are at rest.
 */
fun ComposeTestRule.onEachFrameOfPress(
    buttons: SemanticsMatcher,
    vararg pressed: Int,
    onFrame: (Int) -> Unit,
) {
    val centers = onAllNodes(buttons).fetchSemanticsNodes().let { all -> pressed.map { all[it].boundsInRoot.center } }
    mainClock.autoAdvance = false
    onRoot().performTouchInput { centers.forEachIndexed(::down) }
    repeat(PRESS_FRAMES) {
        mainClock.advanceTimeByFrame()
        onFrame(it)
    }
    onRoot().performTouchInput { centers.indices.forEach(::up) }
    repeat(RELEASE_FRAMES) {
        mainClock.advanceTimeByFrame()
        onFrame(PRESS_FRAMES + it)
    }
    mainClock.advanceTimeBy(SETTLED_MILLIS)
    mainClock.autoAdvance = true
}

private class ButtonLook(
    val bounds: Rect,
    val content: Content,
)

private fun ComposeTestRule.looks(buttons: SemanticsMatcher): List<ButtonLook> {
    val pixels = onRoot().captureToImage().toPixelMap()
    return onAllNodes(buttons).fetchSemanticsNodes().map { ButtonLook(it.placed(), pixels.darkIn(it.boundsInRoot)) }
}

/** Where the button is, whether or not a scroll cuts it. */
private fun SemanticsNode.placed(): Rect = Rect(positionInRoot, size.toSize())

/** The dark pixels of a button from the first to the last in each direction: its text, icon and badge. */
private class Content(
    val width: Int,
    val height: Int,
    val dark: BitSet,
) {
    /** How it is not [rest], or null; not [exact], only its size counts, give or take a pixel. */
    fun differenceFrom(
        rest: Content,
        exact: Boolean,
    ): String? {
        val tolerance = if (exact) 0 else 1
        val resized = abs(width - rest.width) > tolerance || abs(height - rest.height) > tolerance
        val all = rest.dark.cardinality()
        val different = (dark.clone() as BitSet).apply { xor(rest.dark) }.cardinality()
        return when {
            resized -> "is $width × $height px, not ${rest.width} × ${rest.height}"
            exact && different > all / EDGE_PIXELS -> "differs in $different of $all px"
            else -> null
        }
    }
}

private fun PixelMap.darkIn(bounds: Rect): Content {
    val xs = bounds.left.toInt() until bounds.right.toInt()
    val ys = bounds.top.toInt() until bounds.bottom.toInt()
    val dark = ys.flatMap { y -> xs.filter { x -> isDark(x, y) }.map { x -> x to y } }
    check(dark.isNotEmpty()) { "Nothing dark in $bounds" }
    val left = dark.minOf { it.first }
    val top = dark.first().second
    val width = dark.maxOf { it.first } - left + 1
    val bits = BitSet()
    dark.forEach { (x, y) -> bits.set((y - top) * width + x - left) }
    return Content(width, dark.last().second - top + 1, bits)
}

private fun PixelMap.isDark(
    x: Int,
    y: Int,
): Boolean {
    val argb = this[x, y].toArgb()
    return (argb shr 16 and 0xFF) + (argb shr 8 and 0xFF) + (argb and 0xFF) < 3 * 0x90
}

/** Large letters' edges can change a pixel or two as they move: one in this many may differ. */
private const val EDGE_PIXELS = 100

/** The delay before a press shows in a scrolling row and its spring's swing, short of a long press. */
private const val PRESS_FRAMES = 22
private const val RELEASE_FRAMES = 20
private const val SETTLED_MILLIS = 1_000L
