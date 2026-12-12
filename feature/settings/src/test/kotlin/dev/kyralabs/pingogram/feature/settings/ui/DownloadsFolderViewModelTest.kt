package dev.kyralabs.pingogram.feature.settings.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.testing.FakeDownloadsFolderRepository
import dev.kyralabs.pingogram.core.testing.FakeDownloadsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsFolderViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeDownloadsFolderRepository()
    private val downloads = FakeDownloadsRepository()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing until read, then the folder, which a picked one replaces and the default puts back`() =
        runTest(dispatcher) {
            val viewModel = DownloadsFolderViewModel(repository, downloads)
            assertEquals(null, viewModel.folder.value)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.folder.collect {} }
            runCurrent()
            assertEquals(DownloadsFolder.Default, viewModel.folder.value)

            viewModel.onEvent(DownloadsFolderEvent.Choose("content://tree/Holiday"))
            runCurrent()
            val holiday = DownloadsFolder.Chosen("Holiday", isReachable = true, keepsOutOfGallery = false)
            assertEquals(holiday, viewModel.folder.value)

            viewModel.onEvent(DownloadsFolderEvent.SetKeepsOutOfGallery(true))
            runCurrent()
            assertEquals(true, (viewModel.folder.value as DownloadsFolder.Chosen).keepsOutOfGallery)

            viewModel.onEvent(DownloadsFolderEvent.UseDefault)
            runCurrent()
            assertEquals(DownloadsFolder.Default, viewModel.folder.value)
        }

    @Test
    fun `a change that cannot be made is an error`() =
        runTest(dispatcher) {
            val viewModel = DownloadsFolderViewModel(repository, downloads)
            repository.failure = DomainError.FileUnavailable

            viewModel.errors.test {
                viewModel.onEvent(DownloadsFolderEvent.Choose("content://tree/Holiday"))
                runCurrent()

                assertEquals(DomainError.FileUnavailable, awaitItem())
            }
            assertEquals(DownloadsFolder.Default, repository.folder.value)
        }

    @Test
    fun `the page's counts are none until read, then the list's, then each change's`() =
        runTest(dispatcher) {
            downloads.files = listOf(entry(1, completedAt = 0), entry(2, completedAt = 0, isPaused = true), entry(3))
            val viewModel = DownloadsFolderViewModel(repository, downloads)
            assertEquals(null, viewModel.counts.value)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.counts.collect {} }
            runCurrent()
            assertEquals(DownloadCounts(active = 1, paused = 1, completed = 1), viewModel.counts.value)

            downloads.emit(DownloadsChange.Removed(3, DownloadCounts(active = 1, paused = 1)))
            runCurrent()
            assertEquals(DownloadCounts(active = 1, paused = 1), viewModel.counts.value)
        }

    @Test
    fun `a list that cannot be read counts nothing until it changes`() =
        runTest(dispatcher) {
            downloads.pageFailure = DomainError.Network
            val viewModel = DownloadsFolderViewModel(repository, downloads)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.counts.collect {} }
            runCurrent()
            assertEquals(null, viewModel.counts.value)

            downloads.emit(DownloadsChange.Removed(3, DownloadCounts(completed = 2)))
            runCurrent()
            assertEquals(DownloadCounts(completed = 2), viewModel.counts.value)
        }

    private fun entry(
        fileId: Int,
        completedAt: Long = 1,
        isPaused: Boolean = false,
    ) = DownloadEntry(
        fileId = fileId,
        chatId = 1,
        messageId = 1,
        kind = DownloadKind.Document,
        name = "File $fileId.pdf",
        mimeType = "application/pdf",
        size = 1_024,
        thumbnail = null,
        minithumbnail = null,
        addedAt = fileId.toLong(),
        completedAt = completedAt,
        isPaused = isPaused,
    )
}
