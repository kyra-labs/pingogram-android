package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.backup.DocumentBackupFolderRepositoryTest.MemoryDocuments
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.domain.model.SavedDownloadsFolder
import dev.kyralabs.pingogram.core.testing.FakeDownloadsFolderSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [DocumentDownloadsFolderRepository] on folders in memory. */
class DocumentDownloadsFolderRepositoryTest {
    private val documents = MemoryDocuments().apply { folders += mapOf(TREE to "Holiday", OTHER_TREE to "Old") }
    private val settings = FakeDownloadsFolderSettingsRepository()
    private val repository = DocumentDownloadsFolderRepository(documents, settings, Dispatchers.Unconfined)

    private suspend fun folder() = repository.folder.first()

    @Test
    fun `Download-Pingogram is used until a folder is chosen`() =
        runTest {
            assertEquals(DownloadsFolder.Default, folder())
        }

    @Test
    fun `choosing a folder keeps its grant and name and gives back the one before`() =
        runTest {
            repository.choose(OTHER_TREE)

            assertEquals(Outcome.Success(Unit), repository.choose(TREE))

            assertEquals(SavedDownloadsFolder(TREE, "Holiday"), settings.folder.value)
            assertEquals(setOf(TREE), documents.grants)
            assertEquals(DownloadsFolder.Chosen("Holiday", isReachable = true, keepsOutOfGallery = false), folder())
        }

    @Test
    fun `a folder that cannot be kept leaves the one before`() =
        runTest {
            repository.choose(OTHER_TREE)
            settings.failure = DomainError.Unknown(0, "full")

            assertEquals(Outcome.Failure(DomainError.Unknown(0, "full")), repository.choose(TREE))
            settings.failure = null
            assertEquals(Outcome.Failure(DomainError.FileUnavailable), repository.choose("content://gone"))

            assertEquals(SavedDownloadsFolder(OTHER_TREE, "Old"), settings.folder.value)
            assertEquals(setOf(OTHER_TREE), documents.grants)
        }

    @Test
    fun `the gallery switch writes and deletes the folder's nomedia file`() =
        runTest {
            repository.choose(TREE)

            assertEquals(Outcome.Success(Unit), repository.setKeepsOutOfGallery(true))
            assertEquals(listOf(".nomedia"), documents.files(TREE).map { it.name })
            assertEquals(true, (folder() as DownloadsFolder.Chosen).keepsOutOfGallery)
            repository.setKeepsOutOfGallery(true)
            assertEquals(1, documents.files(TREE).size)

            assertEquals(Outcome.Success(Unit), repository.setKeepsOutOfGallery(false))
            assertEquals(emptyList<Any>(), documents.files(TREE))
            assertEquals(false, (folder() as DownloadsFolder.Chosen).keepsOutOfGallery)
        }

    @Test
    fun `without a folder the gallery switch cannot be turned on`() =
        runTest {
            assertEquals(Outcome.Failure(DomainError.FileUnavailable), repository.setKeepsOutOfGallery(true))
        }

    @Test
    fun `a folder picked again shows its own nomedia file`() =
        runTest {
            documents.add(TREE, ".nomedia", modified = 0)

            repository.choose(TREE)

            assertEquals(DownloadsFolder.Chosen("Holiday", isReachable = true, keepsOutOfGallery = true), folder())
        }

    @Test
    fun `a folder that is gone keeps its name and cannot be reached`() =
        runTest {
            repository.choose(TREE)
            documents.folders.clear()

            assertEquals(DownloadsFolder.Chosen("Holiday", isReachable = false, keepsOutOfGallery = false), folder())
        }

    @Test
    fun `putting Download-Pingogram back gives back the folder's grant and leaves the folder as it is`() =
        runTest {
            repository.choose(TREE)
            repository.setKeepsOutOfGallery(true)

            assertEquals(Outcome.Success(Unit), repository.useDefault())

            assertEquals(DownloadsFolder.Default, folder())
            assertEquals(emptySet<String>(), documents.grants)
            assertEquals(listOf(".nomedia"), documents.files(TREE).map { it.name })
        }

    private companion object {
        const val TREE = "content://tree/holiday"
        const val OTHER_TREE = "content://tree/old"
    }
}
