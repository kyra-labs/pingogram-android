package dev.kyralabs.pingogram.feature.settings.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.testing.FakeDownloadsFolderRepository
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

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing until read, then the folder, which a picked one replaces and the default puts back`() =
        runTest(dispatcher) {
            val viewModel = DownloadsFolderViewModel(repository)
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
            val viewModel = DownloadsFolderViewModel(repository)
            repository.failure = DomainError.FileUnavailable

            viewModel.errors.test {
                viewModel.onEvent(DownloadsFolderEvent.Choose("content://tree/Holiday"))
                runCurrent()

                assertEquals(DomainError.FileUnavailable, awaitItem())
            }
            assertEquals(DownloadsFolder.Default, repository.folder.value)
        }
}
