package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderRepository
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * [DownloadsFolderRepository] in memory: a chosen folder is named by its tree URI's last segment and can be reached;
 * [failure] makes every change fail.
 */
class FakeDownloadsFolderRepository : DownloadsFolderRepository {
    override val folder = MutableStateFlow<DownloadsFolder>(DownloadsFolder.Default)

    /** What the changes fail with; null makes them. */
    var failure: DomainError? = null

    override suspend fun choose(treeUri: String): Outcome<Unit> =
        change {
            DownloadsFolder.Chosen(treeUri.substringAfterLast('/'), isReachable = true, keepsOutOfGallery = false)
        }

    override suspend fun useDefault(): Outcome<Unit> = change { DownloadsFolder.Default }

    override suspend fun setKeepsOutOfGallery(keep: Boolean): Outcome<Unit> {
        val chosen = folder.value as? DownloadsFolder.Chosen ?: return Outcome.Failure(DomainError.FileUnavailable)
        return change { chosen.copy(keepsOutOfGallery = keep) }
    }

    private fun change(next: () -> DownloadsFolder): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        folder.value = next()
        return Outcome.Success(Unit)
    }
}
