package dev.kyralabs.pingogram.feature.media.navigation

import android.os.Bundle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import dev.kyralabs.pingogram.feature.media.photoeditor.PhotoEditor

/**
 * Adds editing a photo before it is sent, [PhotoEditorRoute] (`docs/adr/0054-photo-editor.md`), to the graph, with the
 * `NavHost`'s transitions for full-screen destinations. It opens on the edit [navigateToPhotoEditor] left in its
 * destination's saved state, if any. "Done" gives [onDone] the edit as a bundle and the key it goes under in the
 * opening screen's saved state; [onClose] leaves without one.
 */
fun NavGraphBuilder.photoEditorScreen(
    onDone: (resultKey: String, edit: Bundle) -> Unit,
    onClose: () -> Unit,
) {
    composable<PhotoEditorRoute> { entry ->
        val key = PhotoEditBundle.resultKey(entry.toRoute<PhotoEditorRoute>().requestKey)
        PhotoEditor(
            started = entry.savedStateHandle.get<Bundle>(PhotoEditBundle.START_KEY),
            onDone = { onDone(key, PhotoEditBundle.writeSaved(it)) },
            onClose = onClose,
        )
    }
}

/**
 * Opens the photo editor on [path], its result going under [requestKey], starting from [previous], the photo's last
 * edit as a [PhotoEditBundle], if it has one. That goes in the new destination's saved state, which survives process
 * death, as a route argument could not hold it. Nothing while an editor shows already (a second tap).
 */
fun NavController.navigateToPhotoEditor(
    path: String,
    requestKey: String,
    previous: Bundle?,
) {
    if (currentDestination?.hasRoute<PhotoEditorRoute>() == true) return
    navigate(PhotoEditorRoute(path, requestKey))
    if (previous != null) currentBackStackEntry?.savedStateHandle?.set(PhotoEditBundle.START_KEY, previous)
}
