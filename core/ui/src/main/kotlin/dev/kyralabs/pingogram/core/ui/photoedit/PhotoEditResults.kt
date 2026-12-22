package dev.kyralabs.pingogram.core.ui.photoedit

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import kotlinx.coroutines.flow.filterNotNull

/**
 * Where the photo editor leaves what it hands back to the screen that opened it (`docs/adr/0054-photo-editor.md` §3):
 * the saved state of the back-stack entry that screen is drawn in, which the editor opens above, provided where the
 * screen enters the graph. Not its view model's own: Navigation keeps an entry's handle apart from those of its view
 * models. Null where there is none (previews, tests).
 */
val LocalPhotoEditResults = staticCompositionLocalOf<SavedStateHandle?> { null }

/** Whether a screen can offer "Edit" on its photos: the app opens the editor, and its result can come back. */
@Composable
fun canEditPhotos(): Boolean = LocalPhotoEditorLauncher.current != null && LocalPhotoEditResults.current != null

/**
 * Hands each edit the photo editor opened with [requestKey] gives back to [onEdited], once: cleared from
 * [LocalPhotoEditResults] as it comes, also after a process death. Cleared to null rather than removed: removing the
 * key also drops its flow, which would hear no later edit. Nothing while no editor is open ([requestKey] null).
 */
@Composable
fun PhotoEditResult(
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
