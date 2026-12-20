package dev.kyralabs.pingogram.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.feature.media.navigation.photoEditorScreen

/**
 * The photo editor (`docs/adr/0054-photo-editor.md` §3): "Done" leaves the edit in the saved state of the screen that
 * opened it, Navigation's own way of returning a result, which survives process death on both sides; both "Done" and
 * Close then take the editor off the back stack.
 */
internal fun NavGraphBuilder.photoEditor(navController: NavHostController) {
    photoEditorScreen(
        onDone = { key, edit ->
            navController.previousBackStackEntry?.savedStateHandle?.set(key, edit)
            navController.popBackStack<PhotoEditorRoute>(inclusive = true)
        },
        onClose = { navController.popBackStack<PhotoEditorRoute>(inclusive = true) },
    )
}
