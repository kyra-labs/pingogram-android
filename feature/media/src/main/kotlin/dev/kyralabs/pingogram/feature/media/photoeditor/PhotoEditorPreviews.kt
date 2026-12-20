package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview

@Preview(name = "Edit photo, cropping", heightDp = 891)
@Composable
private fun CroppingPreview() = EditorPreview(PhotoEditorPreviewData.cropping)

@Preview(name = "Edit photo, turned and flipped, 3 : 4", heightDp = 891)
@Composable
private fun TurnedPreview() = EditorPreview(PhotoEditorPreviewData.turned)

@Preview(name = "Edit photo, drawing", heightDp = 891)
@Composable
private fun DrawingPreview() = EditorPreview(PhotoEditorPreviewData.drawing)

@Preview(name = "Edit photo, landscape", widthDp = 891, heightDp = 411)
@Composable
private fun LandscapePreview() = EditorPreview(PhotoEditorPreviewData.cropping)

@Preview(name = "Edit photo, opening", heightDp = 891)
@Composable
private fun OpeningPreview() = EditorPreview(PhotoEditorPreviewData.opening)

@Preview(name = "Edit photo, photo gone", heightDp = 891)
@Composable
private fun MissingPreview() = EditorPreview(PhotoEditorPreviewData.missing)

@Preview(name = "Edit photo, photo unreadable", heightDp = 891)
@Composable
private fun UnreadablePreview() = EditorPreview(PhotoEditorPreviewData.unreadable)

@Preview(name = "Edit photo, discard", heightDp = 891)
@Composable
private fun DiscardPreview() = EditorPreview(PhotoEditorPreviewData.discarding)

@Composable
private fun EditorPreview(state: PhotoEditorUiState) =
    PingogramPreview { PhotoEditorScreen(state = state, photo = previewEditorPhoto(), onEvent = {}) }
