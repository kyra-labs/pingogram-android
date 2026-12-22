package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.res.Resources
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.feature.media.R
import java.io.File
import java.io.FileNotFoundException

/**
 * The photo editor, full screen (`docs/adr/0054-photo-editor.md`), opening on [started], the photo's previous edit as a
 * `PhotoEditBundle` if it has one: hoists its [PhotoEditorViewModel], draws the photo through Coil at the window's
 * size, hands the edit to [onDone] or leaves through [onClose], asks before back loses changes (back without changes
 * leaves at once, with the system's predictive preview), and announces turns and flips.
 */
@Composable
internal fun PhotoEditor(
    started: Bundle?,
    onDone: (SavedPhotoEdit) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PhotoEditorViewModel =
        hiltViewModel<PhotoEditorViewModel, PhotoEditorViewModel.Factory> { it.create(started) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val photo = rememberEditorPhoto(viewModel.path, viewModel::onEvent)
    var announcement by remember { mutableStateOf("") }
    val resources = LocalResources.current
    val currentOnDone by rememberUpdatedState(onDone)
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                PhotoEditorEffect.Close -> {
                    currentOnClose()
                }

                is PhotoEditorEffect.Finish -> {
                    currentOnDone(effect.edit)
                }

                is PhotoEditorEffect.Announce -> {
                    announcement = resources.announcement(effect.change, viewModel.uiState.value.edit)
                }
            }
        }
    }
    BackHandler(enabled = state.changed && !state.discarding) { viewModel.onEvent(PhotoEditorEvent.Close) }
    PhotoEditorScreen(state, photo, viewModel::onEvent, modifier, announcement)
    PhotoEditorTraceEffect(shown = state.sourceAspect != null)
}

/**
 * The photo at [path], decoded at most the window's longer side (hardware bitmaps allowed: the editor never reads its
 * pixels), reporting its shape once drawn and why it cannot be: its file is gone, or Android cannot decode it.
 */
@Composable
private fun rememberEditorPhoto(
    path: String,
    onEvent: (PhotoEditorEvent) -> Unit,
): Painter {
    val context = LocalPlatformContext.current
    val window = LocalWindowInfo.current.containerSize
    val side = maxOf(window.width, window.height).coerceAtLeast(1)
    val request =
        remember(context, path, side) {
            ImageRequest
                .Builder(context)
                .data(File(path))
                .size(side)
                .build()
        }
    val painter = rememberAsyncImagePainter(request)
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(painter) {
        painter.state.collect { shown ->
            when (shown) {
                is AsyncImagePainter.State.Success -> {
                    val size = shown.painter.intrinsicSize
                    if (size.width > 0f && size.height > 0f) {
                        currentOnEvent(PhotoEditorEvent.PhotoShown(size.width / size.height))
                    }
                }

                is AsyncImagePainter.State.Error -> {
                    val missing = shown.result.throwable is FileNotFoundException
                    val problem = if (missing) PhotoProblem.Missing else PhotoProblem.Unreadable
                    currentOnEvent(PhotoEditorEvent.PhotoFailed(problem))
                }

                else -> {}
            }
        }
    }
    return painter
}

/** What a screen reader hears after [change], [edit] the photo as it is now: "Turned 90°", "Flipped"… */
private fun Resources.announcement(
    change: EditChange,
    edit: PhotoEdit,
): String =
    when (change) {
        EditChange.Turned -> {
            if (edit.quarterTurns == 0) {
                getString(R.string.photo_editor_upright)
            } else {
                getString(R.string.photo_editor_turned, edit.quarterTurns * QUARTER_TURN)
            }
        }

        EditChange.Flipped -> {
            getString(if (edit.flipped) R.string.photo_editor_flipped else R.string.photo_editor_unflipped)
        }

        EditChange.Reset -> {
            getString(R.string.photo_editor_was_reset)
        }
    }

private const val QUARTER_TURN = 90
