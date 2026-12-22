package dev.kyralabs.pingogram.feature.media.photoeditor

import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.common.result.onSuccess
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Saves the photo editor through [saving] and, when the saved state cannot hold the lines shown, writes them to their
 * file ([drawings]) on [scope]: one write at a time, of the latest lines, after which the editor is saved again as it
 * is by then (`docs/adr/0054-photo-editor.md` §8). A write already under way cannot be stopped, so the next one waits
 * for it rather than writing the same file at once.
 */
internal class DrawingKeeper(
    private val saving: PhotoEditorSaving,
    private val drawings: PhotoDrawingRepository,
    private val scope: CoroutineScope,
) {
    /** The lines the file holds, and those being written to it. */
    private var filed: List<PhotoStroke>? = null
    private var filing: List<PhotoStroke>? = null
    private var writing: Job? = null
    private var latest: Pair<PhotoEditHistory, PhotoEditorUiState>? = null
    private val turn = Mutex()

    fun save(
        history: PhotoEditHistory,
        state: PhotoEditorUiState,
    ) {
        latest = history to state
        val strokes = saving.save(history, state, filed) ?: return
        if (strokes === filing) return
        filing = strokes
        writing?.cancel()
        writing =
            scope.launch {
                turn.withLock {
                    drawings
                        .keep(saving.drawingName, strokes)
                        .onSuccess {
                            filed = strokes
                            latest?.let { (history, state) -> save(history, state) }
                        }.onFailure { filing = null }
                }
            }
    }

    /**
     * [history], saved with its lines in their file ([PhotoEditorSaving.drawingInFile]), as a history of its step shown
     * with those lines; null when they cannot be read.
     */
    suspend fun restore(history: PhotoEditHistory): PhotoEditHistory? =
        drawings.read(saving.drawingName).getOrNull()?.toImmutableList()?.let { strokes ->
            filed = strokes
            PhotoEditHistory.startingAt(history.current.copy(strokes = strokes))
        }

    /** Deletes the lines' file: the editor is gone. */
    fun discard() = drawings.discard(saving.drawingName)
}
