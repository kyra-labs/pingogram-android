package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.ui.theme.DrawingInk
import kotlinx.collections.immutable.persistentListOf

/** The photo editor's states for previews and goldens. */
internal object PhotoEditorPreviewData {
    private const val ASPECT = 4f / 3f

    val cropping =
        PhotoEditorUiState(
            edit = PhotoEdit(crop = CropRect(0.08f, 0.12f, 0.86f, 0.9f)),
            canUndo = true,
            changed = true,
            sourceAspect = ASPECT,
        )

    val turned =
        PhotoEditorUiState(
            edit = PhotoEdit(crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f), quarterTurns = 1, flipped = true),
            canUndo = true,
            canRedo = true,
            changed = true,
            ratio = CropRatio.FourThree,
            portrait = true,
            sourceAspect = ASPECT,
        )

    val drawing = cropping.copy(mode = EditorMode.Draw)

    /** A red pen's zigzag, a yellow marker under it and a white dot, on the upright photo. */
    private val lines =
        persistentListOf(
            PhotoStroke(StrokeTool.Marker, DrawingInk.Yellow.toArgb(), 0.06f, floatArrayOf(0.2f, 0.7f, 0.7f, 0.7f)),
            PhotoStroke(
                tool = StrokeTool.Pen,
                color = DrawingInk.Red.toArgb(),
                width = 0.02f,
                points = floatArrayOf(0.2f, 0.6f, 0.3f, 0.45f, 0.4f, 0.6f, 0.5f, 0.45f, 0.6f, 0.6f),
            ),
            PhotoStroke(StrokeTool.Pen, DrawingInk.White.toArgb(), 0.04f, floatArrayOf(0.7f, 0.3f)),
        )

    val drawn = drawing.copy(edit = drawing.edit.copy(strokes = lines))

    val turnedDrawn = turned.copy(edit = turned.edit.copy(strokes = lines))

    val marking = drawn.copy(drawing = DrawSettings(DrawTool.Marker, Ink.Red, size = 3))

    val erasing = drawn.copy(drawing = DrawSettings(tool = DrawTool.Eraser))

    val opening = PhotoEditorUiState()

    val missing = PhotoEditorUiState(problem = PhotoProblem.Missing)

    val unreadable = PhotoEditorUiState(problem = PhotoProblem.Unreadable)

    val discarding = cropping.copy(discarding = true)
}

/**
 * A photo for previews and goldens, 4 : 3: a gradient of the theme's colours with a block in its top left quarter, so
 * that turns and flips show.
 */
@Composable
internal fun previewEditorPhoto(): Painter {
    val colors = MaterialTheme.colorScheme
    return remember(colors) { PreviewPhoto(colors.tertiaryContainer, colors.primary, colors.secondary) }
}

private class PreviewPhoto(
    private val from: Color,
    private val to: Color,
    private val mark: Color,
) : Painter() {
    override val intrinsicSize = Size(PREVIEW_WIDTH, PREVIEW_HEIGHT)

    override fun DrawScope.onDraw() {
        drawRect(Brush.linearGradient(listOf(from, to)))
        drawRect(mark, size = size / 2f)
    }

    private companion object {
        const val PREVIEW_WIDTH = 1600f
        const val PREVIEW_HEIGHT = 1200f
    }
}
