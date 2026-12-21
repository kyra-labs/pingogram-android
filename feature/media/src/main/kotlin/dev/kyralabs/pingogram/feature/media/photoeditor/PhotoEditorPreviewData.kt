package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit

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
