package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.ui.photoedit.LocalPhotoEditorLauncher
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import kotlinx.coroutines.flow.filterNotNull

/**
 * Where the photo editor leaves what it hands back to the conversation (`docs/adr/0054-photo-editor.md` §3): the saved
 * state of the back-stack entry the conversation is drawn in, which the editor opens above, provided where the
 * conversation enters the graph. Not the view model's own: Navigation keeps an entry's handle apart from those of its
 * view models. Null where there is none (previews, tests).
 */
internal val LocalPhotoEditResults = staticCompositionLocalOf<SavedStateHandle?> { null }

/** Whether the attach preview offers "Edit" on its photos: the app opens the editor, and its result can come back. */
@Composable
internal fun canEditPhotos(): Boolean =
    LocalPhotoEditorLauncher.current != null && LocalPhotoEditResults.current != null

/**
 * Hands each edit the photo editor opened with [requestKey] gives back to [onEdited], once: cleared from
 * [LocalPhotoEditResults] as it comes, also after a process death. Cleared to null rather than removed: removing the
 * key also drops its flow, which would hear no later edit. Nothing while no editor is open ([requestKey] null).
 */
@Composable
internal fun PhotoEditResult(
    requestKey: String?,
    onEdited: (requestKey: String, edit: SavedPhotoEdit) -> Unit,
) {
    val results = LocalPhotoEditResults.current
    val currentOnEdited by rememberUpdatedState(onEdited)
    if (results == null || requestKey == null) return
    LaunchedEffect(results, requestKey) {
        val key = PhotoEditBundle.resultKey(requestKey)
        results.getStateFlow<Bundle?>(key, null).filterNotNull().collect { bundle ->
            results[key] = null
            PhotoEditBundle.readSaved(bundle)?.let { currentOnEdited(requestKey, it) }
        }
    }
}
