package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview

@Preview(name = "Edit photo, drawn on", heightDp = 891)
@Composable
private fun DrawnPreview() = DrawingEditorPreview(PhotoEditorPreviewData.drawn)

@Preview(name = "Edit photo, drawn on, turned and flipped", heightDp = 891)
@Composable
private fun TurnedDrawnPreview() = DrawingEditorPreview(PhotoEditorPreviewData.turnedDrawn)

@Composable
private fun DrawingEditorPreview(state: PhotoEditorUiState) =
    PingogramPreview { PhotoEditorScreen(state = state, photo = previewEditorPhoto(), onEvent = {}) }
