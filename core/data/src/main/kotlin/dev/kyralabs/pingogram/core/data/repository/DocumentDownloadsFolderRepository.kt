package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onSuccess
import dev.kyralabs.pingogram.core.data.backup.BackupDocuments
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.domain.model.SavedDownloadsFolder
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderRepository
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderSettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [DownloadsFolderRepository] on [documents], the Storage Access Framework seam backups use too: the folder's tree URI
 * and name kept in [settings], its grant kept for good once picked and given back when another folder, or
 * Download/Pingogram, takes its place. The gallery switch is the folder's own `.nomedia` file, read with the folder, so
 * a folder picked again shows it as it is. On the [io] dispatcher; nothing about the folder is logged.
 */
@Singleton
class DocumentDownloadsFolderRepository
    @Inject
    constructor(
        private val documents: BackupDocuments,
        private val settings: DownloadsFolderSettingsRepository,
        @param:Dispatcher(IO) private val io: CoroutineDispatcher,
    ) : DownloadsFolderRepository {
        /** Counts the changes made here, so [folder] reads the folder again. */
        private val changes = MutableStateFlow(0)

        override val folder: Flow<DownloadsFolder> =
            combine(settings.folder, changes) { saved, _ -> saved }
                .map { saved -> saved?.let(::read) ?: DownloadsFolder.Default }
                .distinctUntilChanged()
                .flowOn(io)

        override suspend fun choose(treeUri: String): Outcome<Unit> =
            withContext(io) {
                val previous = settings.folder.first()?.treeUri
                val name = guardedOrNull { documents.keepGrant(treeUri) }?.let { documents.folderNameOrNull(treeUri) }
                val saved = name?.let { settings.setFolder(SavedDownloadsFolder(treeUri, it)) }
                if (saved is Outcome.Success) {
                    changes.update { it + 1 }
                    previous?.takeIf { it != treeUri }?.let(::release)
                } else if (treeUri != previous) {
                    // A grant taken for a folder that is not kept.
                    release(treeUri)
                }
                saved ?: Outcome.Failure(DomainError.FileUnavailable)
            }

        override suspend fun useDefault(): Outcome<Unit> =
            withContext(io) {
                val previous = settings.folder.first() ?: return@withContext Outcome.Success(Unit)
                settings.setFolder(null).onSuccess {
                    release(previous.treeUri)
                    changes.update { it + 1 }
                }
            }

        override suspend fun setKeepsOutOfGallery(keep: Boolean): Outcome<Unit> =
            withContext(io) {
                val treeUri = settings.folder.first()?.treeUri
                val done = treeUri?.let { guardedOrNull { mark(it, keep) } } == true
                changes.update { it + 1 }
                if (done) Outcome.Success(Unit) else Outcome.Failure(DomainError.FileUnavailable)
            }

        /**
         * Copies [source] into the chosen folder as [name] of [mimeType], the provider numbering a name that is taken:
         * [FolderSave.Saved]; [FolderSave.NoFolder] while Download/Pingogram is used; [FolderSave.Unreachable] when the
         * folder cannot be written, a file half written deleted.
         */
        internal suspend fun save(
            source: File,
            name: String,
            mimeType: String,
        ): FolderSave =
            withContext(io) {
                val chosen = settings.folder.first() ?: return@withContext FolderSave.NoFolder
                val treeUri = chosen.treeUri
                val document = guardedOrNull { documents.create(treeUri, name, mimeType) }
                val written =
                    document?.let { created ->
                        guardedOrNull { documents.openOutput(created).use { output -> source.copyInto(output) } }
                    }
                if (document != null && written == null) guardedOrNull { documents.delete(document) }
                if (written != null) FolderSave.Saved else FolderSave.Unreachable(chosen.name)
            }

        /** Gives back the grant to folder [treeUri]. */
        private fun release(treeUri: String) {
            guardedOrNull { documents.releaseGrant(treeUri) }
        }

        /** Writes or deletes folder [treeUri]'s `.nomedia` file, so it [keep]s its media out of the gallery or not. */
        private fun mark(
            treeUri: String,
            keep: Boolean,
        ): Boolean {
            val marker = documents.files(treeUri).firstOrNull { it.name == NO_MEDIA }
            return when {
                keep && marker == null -> documents.create(treeUri, NO_MEDIA).isNotEmpty()
                !keep && marker != null -> documents.delete(marker.document)
                else -> true
            }
        }

        /** The [saved] folder as it is now: its name (the one kept, if it is gone), reachable, with `.nomedia`. */
        private fun read(saved: SavedDownloadsFolder): DownloadsFolder.Chosen {
            val name = documents.folderNameOrNull(saved.treeUri)
            val files = name?.let { guardedOrNull { documents.files(saved.treeUri) } }
            return DownloadsFolder.Chosen(
                name = name ?: saved.name,
                isReachable = files != null,
                keepsOutOfGallery = files.orEmpty().any { it.name == NO_MEDIA },
            )
        }

        private companion object {
            /** The file that keeps a folder's pictures and videos out of gallery apps. */
            const val NO_MEDIA = ".nomedia"
        }
    }

/** What came of saving a file into the chosen folder ([DocumentDownloadsFolderRepository.save]). */
internal sealed interface FolderSave {
    data object Saved : FolderSave

    data object NoFolder : FolderSave

    /** The folder, called [name], could not be written. */
    data class Unreachable(
        val name: String,
    ) : FolderSave
}

/** Copies this file into [output], answering how many bytes. */
private fun File.copyInto(output: OutputStream): Long = inputStream().use { it.copyTo(output) }

/** Folder [treeUri]'s name; null when it is gone or cannot be read. */
private fun BackupDocuments.folderNameOrNull(treeUri: String): String? = guardedOrNull { folderName(treeUri) }

/** What [action] answers; null when it fails as the Storage Access Framework fails. */
private inline fun <T> guardedOrNull(action: () -> T): T? =
    try {
        action()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
