package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeThinning
import dev.kyralabs.pingogram.core.ui.theme.DrawingInk
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * The editor's canvas as what [strokeInput] draws on: a lifted line, thinned on the screen's picture and mapped to
 * the photo through [StrokeSpace], goes to the view model as one step, as does a rub; the lines a rub touches hide
 * from [canvas]'s layer until it lifts. Read in the draw phase and on input, never in composition: [update] it after
 * each composition.
 */
internal class CanvasStrokes(
    private val canvas: CanvasState,
) : StrokeTarget {
    private var state = PhotoEditorUiState()
    private var aspect = 1f
    private var look: CanvasLook? = null
    private var drawingPen: StrokePen? = null
    private var onEvent: (PhotoEditorEvent) -> Unit = {}

    /** Draws on [state] shown [aspect] times wider than tall, with [pen], sending what it draws to [onEvent]. */
    fun update(
        state: PhotoEditorUiState,
        aspect: Float,
        look: CanvasLook,
        pen: StrokePen,
        onEvent: (PhotoEditorEvent) -> Unit,
    ) {
        this.state = state
        this.aspect = aspect
        this.look = look
        this.drawingPen = pen
        this.onEvent = onEvent
    }

    override val pen: StrokePen?
        get() = drawingPen.takeIf { state.mode == EditorMode.Draw && state.sourceAspect != null && look != null }

    override val strokes: List<PhotoStroke> get() = state.edit.strokes

    override fun cut(scope: DrawScope): Path {
        val look = look ?: return Path()
        return scope.photoCut(canvas.place(scope.size, aspect, look.margin), canvas, look)
    }

    override fun touched(
        size: Size,
        from: Offset,
        to: Offset,
        reach: Float,
    ): Set<Int> {
        val place = look?.let { canvas.place(size, aspect, it.margin) }
        return if (place == null || place.isEmpty) emptySet() else space().touched(place, strokes, from, to, reach)
    }

    override fun erasing(indices: Set<Int>) = canvas.lines.erase(strokes, indices)

    override fun drew(
        size: Size,
        points: FloatArray,
        pen: StrokePen,
    ): Boolean {
        val look = look
        val place = look?.let { canvas.place(size, aspect, it.margin) }?.takeUnless { it.isEmpty || points.isEmpty() }
        if (look == null || place == null) return false
        val space = space()
        val kept = StrokeThinning.thin(points, look.thinning)
        val fractions = FloatArray(kept.size)
        for (i in 0 until kept.size / 2) {
            val at = space.toPhoto(place, Offset(kept[2 * i], kept[2 * i + 1]))
            fractions[2 * i] = at.x
            fractions[2 * i + 1] = at.y
        }
        val width = space.widthOfPixels(place, pen.width)
        onEvent(PhotoEditorEvent.Drew(PhotoStroke(pen.tool.strokeTool, pen.color.toArgb(), width, fractions)))
        return true
    }

    override fun erased(indices: Set<Int>) = onEvent(PhotoEditorEvent.Erased(indices))

    private fun space() = StrokeSpace(state.edit, CropFrame.shownAspect(aspect, state.edit))
}

/**
 * How [drawing] draws on the editor's picture: its size from `DrawingInk.Sizes` (three times as wide for the marker),
 * its ink as a colour now; the eraser reaches half the size and `spacing.small` around a finger.
 */
@Composable
internal fun strokePen(drawing: DrawSettings): StrokePen {
    val density = LocalDensity.current
    val size = with(density) { DrawingInk.Sizes[drawing.size].toPx() }
    val margin = with(density) { MaterialTheme.spacing.small.toPx() }
    return StrokePen(
        tool = drawing.tool,
        color = drawing.ink.color(MaterialTheme.colorScheme),
        width = if (drawing.tool == DrawTool.Marker) size * MARKER_WIDTH else size,
        reach = size / 2f + margin,
    )
}

/** How many times as wide as the pen the marker draws. */
private const val MARKER_WIDTH = 3f
