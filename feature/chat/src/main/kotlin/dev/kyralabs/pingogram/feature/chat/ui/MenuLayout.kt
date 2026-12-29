package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Constraints
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.TallMessage.Span
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Places the reactions (first), the message (second, in [window]) and the menu (third) on the message's side
 * ([alignRight]), the reactions above it and the menu below. A message that fits between them is at its [anchor] (in
 * the window), all three moved by as much as they need to fit, times the window's progress, read as they are placed. A
 * taller one stays in its place but for the pressed line ([TallMessage]), and they wait at its room's edges.
 */
@Composable
internal fun MenuLayout(
    anchor: LiftAnchor,
    alignRight: Boolean,
    window: LiftedWindow,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val gap = MaterialTheme.spacing.small
    val lineHeight = MaterialTheme.chatStyle.messageText.lineHeight
    Layout(content, modifier) { measurables, constraints ->
        val (barMeasurable, messageMeasurable, menuMeasurable) = measurables
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gapPx = gap.roundToPx()
        val line = lineHeight.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bar = barMeasurable.measure(loose)
        val barSpace = if (bar.height > 0) bar.height + gapPx else 0
        val anchorWidth = anchor.bounds.width.roundToInt()
        val kept = keptOf(anchor.bounds.height.roundToInt(), height, line)
        val menuMax = (height - barSpace - gapPx - kept).coerceAtLeast(0)
        val menu = menuMeasurable.measure(loose.copy(maxHeight = menuMax))
        val messageMax = (height - barSpace - gapPx - menu.height).coerceAtLeast(0)
        val message = messageMeasurable.measure(Constraints(anchorWidth, anchorWidth, 0, messageMax))
        layout(width, height) {
            val isTall = window.messageHeight > messageMax
            window.noteFit(!isTall)
            val origin = coordinates?.run { if (isTall) unscaledOrigin() else positionInWindow() } ?: Offset.Zero
            val left = (anchor.bounds.left - origin.x).roundToInt()
            val top = (anchor.bounds.top - origin.y).roundToInt()
            val room = Span(barSpace, barSpace + messageMax)
            val tall = if (isTall) anchor.tallMessage(window, room, origin, line, kept) else null
            window.tall = tall
            val fit = if (tall == null) fitOf(top - barSpace, top + message.height + gapPx + menu.height, height) else 0
            val moved = window.rowMoved
            window.moved = tall != null || fit != moved
            // From where the list has its row by now to where it fits.
            val y = top + moved + ((fit - moved) * window.progress()).roundToInt()
            // What the reactions and the menu are beside: of a tall message, the part that ends up in its room.
            val beside = tall?.inRoom(window.scrolled) ?: Span(y, y + message.height)

            fun x(childWidth: Int): Int {
                val aligned = if (alignRight) left + anchorWidth - childWidth else left
                return aligned.coerceIn(0, (width - childWidth).coerceAtLeast(0))
            }
            // Over a tall message, whose edges come in from under them.
            bar.place(x(bar.width), beside.top - barSpace, zIndex = if (tall != null) 1f else 0f)
            message.place(left, tall?.room?.top ?: y)
            menu.place(x(menu.width), beside.bottom + gapPx, zIndex = if (tall != null) 1f else 0f)
        }
    }
}

/**
 * How much of a message of [messageHeight] the menu leaves room for in [height]; a taller menu scrolls. All of a
 * message no taller than a share of it; of a taller one, which scrolls, a few lines: the menu comes first.
 */
private fun keptOf(
    messageHeight: Int,
    height: Int,
    line: Int,
): Int {
    val share = height / MESSAGE_SHARE
    return if (messageHeight <= share) messageHeight else min(LINES_KEPT * line, share)
}

/** By how much a block from [top] to [bottom] moves to fit in [height]. */
private fun fitOf(
    top: Int,
    bottom: Int,
    height: Int,
): Int =
    when {
        top < 0 -> -top
        bottom > height -> height - bottom
        else -> 0
    }

/** The message in [window], taller than its [room], with this anchor's places relative to [origin]. */
private fun LiftAnchor.tallMessage(
    window: LiftedWindow,
    room: Span,
    origin: Offset,
    line: Int,
    kept: Int,
): TallMessage {
    val top = (bounds.top - origin.y).roundToInt()
    val whole = Span(top, top + window.messageHeight)
    // Where the list shows it now: it scrolls along, and its bars may change under the menu.
    val viewport = row?.viewport()
    val shownTop = viewport?.let { (it.top - origin.y).roundToInt() } ?: room.top
    val shownBottom = viewport?.let { (it.bottom - origin.y).roundToInt() } ?: room.bottom
    val moved = window.rowMoved
    val shown = Span(maxOf(whole.top + moved, shownTop), minOf(whole.bottom + moved, shownBottom))
    val pressed = (pressedAt ?: row?.middle)?.let { (it - origin.y).roundToInt() }
    return TallMessage(whole, shown, room).keeping(pressed, line, kept, window.fitted == true)
}

/** Where the menu is in the window, whatever the back gesture scales it to, which it does around its centre. */
private fun LayoutCoordinates.unscaledOrigin(): Offset {
    val centre = Offset(size.width / 2f, size.height / 2f)
    return localToWindow(centre) - centre
}

/** The menu leaves a message as tall as this fraction of the height, 1 / [MESSAGE_SHARE], room for all of it. */
private const val MESSAGE_SHARE = 4

/** How many lines of a taller message the menu leaves. */
private const val LINES_KEPT = 3
