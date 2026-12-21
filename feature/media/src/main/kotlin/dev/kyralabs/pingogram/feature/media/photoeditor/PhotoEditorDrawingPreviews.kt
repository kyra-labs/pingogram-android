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

@Preview(name = "Edit photo, drawing with the red marker", heightDp = 891)
@Composable
private fun MarkingPreview() = DrawingEditorPreview(PhotoEditorPreviewData.marking)

@Preview(name = "Edit photo, erasing", heightDp = 891)
@Composable
private fun ErasingPreview() = DrawingEditorPreview(PhotoEditorPreviewData.erasing)

@Preview(name = "Edit photo, drawn on, landscape", widthDp = 891, heightDp = 411)
@Composable
private fun DrawnLandscapePreview() = DrawingEditorPreview(PhotoEditorPreviewData.drawn)

@Composable
private fun DrawingEditorPreview(state: PhotoEditorUiState) =
    PingogramPreview { PhotoEditorScreen(state = state, photo = previewEditorPhoto(), onEvent = {}) }
