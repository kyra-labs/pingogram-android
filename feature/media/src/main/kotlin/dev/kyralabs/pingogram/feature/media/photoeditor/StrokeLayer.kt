package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.ui.theme.DrawingInk
import kotlin.math.ceil

/**
 * The edit's finished lines (`docs/adr/0054-photo-editor.md` §6), recorded into [layer] where the photo showed then
 * and drawn scaled to wherever it shows now: recorded again only when the edit or the rub changes, so a frame draws
 * one layer however many lines there are. The lines the eraser has touched ([erase]) hide until it lifts; they are
 * indices into the lines they were touched on, so the edit that removes them shows no other line hidden.
 */
@Stable
internal class StrokeLayer(
    private val layer: GraphicsLayer,
) {
    private var rub by mutableStateOf(Rub(emptyList(), emptySet()))
    private var recordedEdit: PhotoEdit? = null
    private var recordedAspect = 0f
    private var recordedErasing: Set<Int>? = null
    private var recordedWidth = 0f

    /** Draws [edit]'s lines on a photo [sourceAspect] times wider than tall, upright, turned to fill [place]. */
    fun draw(
        scope: DrawScope,
        edit: PhotoEdit,
        sourceAspect: Float,
        place: Rect,
    ) {
        val rub = rub
        val hidden = if (rub.strokes === edit.strokes) rub.indices else emptySet()
        if (edit.strokes.isEmpty() || place.isEmpty) return
        if (edit !== recordedEdit || sourceAspect != recordedAspect || hidden !== recordedErasing) {
            scope.record(edit, sourceAspect, place.size, hidden)
        }
        val scale = place.width / recordedWidth
        scope.withTransform({
            translate(place.left, place.top)
            scale(scale, scale, Offset.Zero)
        }) { drawLayer(layer) }
    }

    /** Hides [indices] of [strokes] while they are the edit's lines. */
    fun erase(
        strokes: List<PhotoStroke>,
        indices: Set<Int>,
    ) {
        rub = Rub(strokes, indices)
    }

    private fun DrawScope.record(
        edit: PhotoEdit,
        sourceAspect: Float,
        size: Size,
        hidden: Set<Int>,
    ) {
        val space = StrokeSpace(edit, sourceAspect)
        val at = Rect(Offset.Zero, size)
        layer.record(IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())) {
            edit.strokes.forEachIndexed { index, stroke ->
                if (index !in hidden) {
                    drawLine(
                        space.path(at, stroke),
                        DrawingInk.stored(stroke.color),
                        stroke.tool,
                        space.widthOnCanvas(at, stroke.width),
                    )
                }
            }
        }
        recordedEdit = edit
        recordedAspect = sourceAspect
        recordedErasing = hidden
        recordedWidth = size.width
    }
}

/** The lines at [indices] of [strokes], which a rub touched. */
private class Rub(
    val strokes: List<PhotoStroke>,
    val indices: Set<Int>,
)

/** [path] as `core:data` draws a line: round caps and joins, the marker at half [color]'s alpha. */
internal fun DrawScope.drawLine(
    path: Path,
    color: Color,
    tool: StrokeTool,
    width: Float,
) = drawPath(
    path = path,
    color = if (tool == StrokeTool.Marker) color.copy(alpha = color.alpha * MARKER_ALPHA) else color,
    style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
)

/** How much of its colour's alpha the marker keeps, as `core:data`'s writer draws it. */
private const val MARKER_ALPHA = 0.5f
