package dev.kyralabs.pingogram.core.ui.photoedit

import androidx.compose.runtime.staticCompositionLocalOf
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit

/**
 * Opens the photo editor (`feature:media`, `docs/adr/0054-photo-editor.md` §3) from a feature that cannot depend on
 * it: on the photo at `path`, from `previous`, the photo's last edit, if it has one. "Done" leaves the edit under
 * [PhotoEditBundle.resultKey] of `requestKey` in the saved state of the back-stack entry the editor was opened from
 * (`NavBackStackEntry.savedStateHandle`), which the opener reads. `:app` provides it; null in previews and tests, where
 * nothing offers editing.
 */
val LocalPhotoEditorLauncher =
    staticCompositionLocalOf<((path: String, requestKey: String, previous: SavedPhotoEdit?) -> Unit)?> { null }
