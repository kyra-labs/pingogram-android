package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How the next line is drawn: with [tool] in [color], [width] pixels wide; the eraser reaches [reach] around it. */
@Immutable
internal data class StrokePen(
    val tool: DrawTool,
    val color: Color,
    val width: Float,
    val reach: Float,
)

/** What [strokeInput] draws on: the canvas turns a finger's path, in its own pixels, into the edit's lines. */
internal interface StrokeTarget {
    /** How a finger draws now; null while it does nothing here (the editor crops). */
    val pen: StrokePen?

    /** The finished lines: a new list once a lifted line or a rub has reached the edit. */
    val strokes: List<PhotoStroke>

    /** Where the photo shows on [scope]'s canvas, as cut: a line is drawn inside it only. */
    fun cut(scope: DrawScope): Path

    /** The indices of the lines within [reach] of the finger's way from [from] to [to] on a canvas of [size]. */
    fun touched(
        size: Size,
        from: Offset,
        to: Offset,
        reach: Float,
    ): Set<Int>

    /** The lines a rub has touched so far, hidden until it lifts. */
    fun erasing(indices: Set<Int>)

    /** A line drawn through [points], x, y pairs on a canvas of [size], with [pen]; whether it was sent. */
    fun drew(
        size: Size,
        points: FloatArray,
        pen: StrokePen,
    ): Boolean

    /** A rub that touched [indices] lifted. */
    fun erased(indices: Set<Int>)
}

/**
 * Drawing on the photo (`docs/adr/0054-photo-editor.md` §6): one finger draws a line, which this draws over what the
 * modifiers after it draw until the edit holds it; the eraser hides each line its finger's way touches. Points live
 * in a path the node holds, not snapshot state, so a line recomposes nothing until it lifts. A second finger, or the
 * gesture cancelled, drops the line; one that sends nothing, and any outside drawing, stops showing at once.
 */
internal fun Modifier.strokeInput(target: StrokeTarget): Modifier = this then StrokeInputElement(target)

private data class StrokeInputElement(
    val target: StrokeTarget,
) : ModifierNodeElement<StrokeInputNode>() {
    override fun create() = StrokeInputNode(target)

    override fun update(node: StrokeInputNode) {
        node.target = target
    }
}

private class StrokeInputNode(
    var target: StrokeTarget,
) : DelegatingNode(),
    DrawModifierNode {
    private val line = Path()
    private var points = FloatArray(INITIAL_POINTS * 2)
    private var count = 0
    private var pen: StrokePen? = null
    private var rubbed = emptySet<Int>()
    private var rubbedFrom: Offset? = null

    /** The lines when this line lifted: it shows until they change, or until the edit has had time to. */
    private var sentWith: List<PhotoStroke>? = null
    private var waiting: Job? = null

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    try {
                        gesture()
                    } catch (cancelled: CancellationException) {
                        drop()
                        throw cancelled
                    }
                }
            },
        )
    }

    private suspend fun AwaitPointerEventScope.gesture() {
        val down = awaitFirstDown()
        val pen = target.pen ?: return
        clear()
        this@StrokeInputNode.pen = pen
        down.consume()
        add(down.position)
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            // A change already consumed is the gesture cancelled (`onCancelPointerInput` lifts every finger so).
            if (change == null || change.isConsumed || event.changes.count { it.pressed } > 1) return drop()
            change.historical.forEach { add(it.position) }
            add(change.position)
            change.consume()
            invalidateDraw()
            if (!change.pressed) break
        }
        if (pen.tool == DrawTool.Eraser) {
            if (rubbed.isNotEmpty()) target.erased(rubbed)
        } else if (target.drew(size.toSize(), points.copyOf(count), pen)) {
            val sent = target.strokes
            sentWith = sent
            waiting =
                coroutineScope.launch {
                    // A line taken is in the edit's lines by the frame after next; one not taken goes then.
                    repeat(FRAMES_TO_TAKE) { withFrameNanos {} }
                    if (sentWith === sent && target.strokes === sent) drop()
                }
        } else {
            drop()
        }
    }

    private fun AwaitPointerEventScope.add(point: Offset) {
        val pen = pen ?: return
        if (pen.tool == DrawTool.Eraser) {
            val touched = target.touched(size.toSize(), rubbedFrom ?: point, point, pen.reach)
            rubbedFrom = point
            if (!rubbed.containsAll(touched)) {
                rubbed = rubbed + touched
                target.erasing(rubbed)
            }
            return
        }
        if (count == points.size) points = points.copyOf(points.size * 2)
        points[count++] = point.x
        points[count++] = point.y
        if (count == 2) line.moveTo(point.x, point.y)
        line.lineTo(point.x, point.y)
    }

    /** A second finger came down, the finger went or the gesture was cancelled: no line, nothing erased. */
    private fun drop() {
        if (rubbed.isNotEmpty()) target.erasing(emptySet())
        clear()
        invalidateDraw()
    }

    private fun clear() {
        waiting?.cancel()
        waiting = null
        line.reset()
        count = 0
        pen = null
        rubbed = emptySet()
        rubbedFrom = null
        sentWith = null
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val pen = pen ?: return
        when {
            target.pen == null || (sentWith != null && target.strokes !== sentWith) -> clear()
            pen.tool != DrawTool.Eraser && count > 0 -> drawLive(pen)
        }
    }

    private fun ContentDrawScope.drawLive(pen: StrokePen) {
        clipPath(target.cut(this)) { drawLine(line, pen.color, pen.tool.strokeTool, pen.width) }
    }

    private companion object {
        /** Room for this many points before the buffer grows. */
        const val INITIAL_POINTS = 256

        /** Frames a lifted line waits for the edit to hold it. */
        const val FRAMES_TO_TAKE = 2
    }
}

/** How a line drawn with this tool is kept; the eraser keeps none, and is never asked. */
internal val DrawTool.strokeTool: StrokeTool get() = if (this == DrawTool.Marker) StrokeTool.Marker else StrokeTool.Pen
