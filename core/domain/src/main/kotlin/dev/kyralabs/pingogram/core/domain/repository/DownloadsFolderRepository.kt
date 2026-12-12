package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import kotlinx.coroutines.flow.Flow

/**
 * The folder "Save to Downloads" saves into ([DownloadsFolder]), picked through the Storage Access Framework with no
 * storage permission: its access is kept for as long as the app is installed, and given back when another folder, or
 * Download/Pingogram, takes its place.
 */
interface DownloadsFolderRepository {
    /** The folder, looked at again when this is collected and after each change made here; then every change. */
    val folder: Flow<DownloadsFolder>

    /**
     * Makes folder [treeUri], just picked (a tree URI), the one saved into; fails with `DomainError.FileUnavailable` if
     * it cannot be kept or read, the folder before staying.
     */
    suspend fun choose(treeUri: String): Outcome<Unit>

    /** Puts Download/Pingogram back; the chosen folder stays as it is, its `.nomedia` file included. */
    suspend fun useDefault(): Outcome<Unit>

    /**
     * Writes a `.nomedia` file into the chosen folder when it should [keep] its pictures and videos out of the gallery,
     * else deletes it; fails with `DomainError.FileUnavailable` without a folder or when the folder refuses.
     */
    suspend fun setKeepsOutOfGallery(keep: Boolean): Outcome<Unit>
}
