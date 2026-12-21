package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import java.util.UUID

/**
 * A photo editor's drawing too long for its saved state (`docs/adr/0054-photo-editor.md` §8), kept on the phone in a
 * file of its own, never backed up, under a name the editor saves instead, so a process death keeps it. One editor is
 * open at a time: keeping a drawing deletes any other, which an editor whose process never came back left behind.
 */
interface PhotoDrawingRepository {
    /**
     * Keeps [strokes] under [name], in place of what it held, off the main thread. Fails with
     * `DomainError.FileUnavailable` when they cannot be written, or [name] is not one [newName] gives.
     */
    suspend fun keep(
        name: String,
        strokes: List<PhotoStroke>,
    ): Outcome<Unit>

    /**
     * The strokes kept under [name], off the main thread. Fails with `DomainError.FileUnavailable` when there are none
     * or they cannot be read.
     */
    suspend fun read(name: String): Outcome<List<PhotoStroke>>

    /** Deletes what is kept under [name], off the main thread, also once the caller is gone. */
    fun discard(name: String)

    companion object {
        /** A name for a new editor's drawing: letters, digits and hyphens only. */
        fun newName(): String = UUID.randomUUID().toString()
    }
}
