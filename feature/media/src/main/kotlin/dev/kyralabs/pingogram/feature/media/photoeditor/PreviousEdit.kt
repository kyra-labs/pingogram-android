package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle

/**
 * The edit the editor opened with, handed over as [started], and the one it hands back: each whole, or in a file beside
 * the photo at [photoPath] when it is too long for a saved state (`docs/adr/0054-photo-editor.md` §3).
 */
internal class PreviousEdit(
    started: Bundle?,
    private val photoPath: String,
    private val attachments: AttachmentRepository,
) {
    private var saved = PhotoEditBundle.readSaved(started)

    /** Whether [edit] is known only once [read] has read its file. */
    val inFile: Boolean = saved is SavedPhotoEdit.InFile

    /** The photo's previous edit; the one that changes nothing without one, or when its file is gone. */
    var edit: PhotoEdit = (saved as? SavedPhotoEdit.Whole)?.edit ?: PhotoEdit()
        private set

    suspend fun read() {
        val file = saved as? SavedPhotoEdit.InFile ?: return
        val read = attachments.readEdit(file).getOrNull()
        if (read == null) saved = null
        edit = read ?: PhotoEdit()
    }

    /** [done] as the photo's opener can keep it: as it came when it is still [edit], so no second file is written. */
    suspend fun handBack(done: PhotoEdit): SavedPhotoEdit =
        saved?.takeIf { done == edit } ?: attachments.savedEdit(photoPath, done, room = PhotoEditorSaving.BUDGET)
}
