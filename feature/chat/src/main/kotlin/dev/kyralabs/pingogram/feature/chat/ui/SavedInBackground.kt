package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle

/**
 * Tells a conversation whose view model is cleared whether it may come back: Android takes its saved state before it
 * destroys a screen in the background ([isSaved]), and restores a new view model from it; the user leaving takes none.
 */
internal class SavedInBackground(
    savedState: SavedStateHandle,
) {
    /** Whether the saved state was taken since the screen last started: what it names may be needed again. */
    var isSaved = false
        private set

    init {
        savedState.setSavedStateProvider(KEY_SAVED) {
            isSaved = true
            Bundle.EMPTY
        }
    }

    /** The screen shows again: what was saved is no longer how it would come back. */
    fun onStarted() {
        isSaved = false
    }

    private companion object {
        /** Holds nothing: it is there to be asked for. */
        const val KEY_SAVED = "chat.savedInBackground"
    }
}
