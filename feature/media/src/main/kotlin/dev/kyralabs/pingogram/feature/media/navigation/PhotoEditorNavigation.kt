package dev.kyralabs.pingogram.feature.media.navigation

import android.os.Bundle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import dev.kyralabs.pingogram.feature.media.photoeditor.PhotoEditor

/**
 * Adds editing a photo before it is sent, [PhotoEditorRoute] (`docs/adr/0054-photo-editor.md`), to the graph, with the
 * `NavHost`'s transitions for full-screen destinations. "Done" gives [onDone] the edit as a bundle and the key it goes
 * under in the opening screen's saved state; [onClose] leaves without one.
 */
fun NavGraphBuilder.photoEditorScreen(
    onDone: (resultKey: String, edit: Bundle) -> Unit,
    onClose: () -> Unit,
) {
    composable<PhotoEditorRoute> { entry ->
        val key = PhotoEditBundle.resultKey(entry.toRoute<PhotoEditorRoute>().requestKey)
        PhotoEditor(onDone = { onDone(key, PhotoEditBundle.write(it)) }, onClose = onClose)
    }
}
