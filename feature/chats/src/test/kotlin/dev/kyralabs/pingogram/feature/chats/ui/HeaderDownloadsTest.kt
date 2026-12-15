package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.Transfers
import dev.kyralabs.pingogram.core.testing.FakeTransferRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

/**
 * The Chats tab's Downloads button (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): shown while a download the user started
 * runs, then its check for three seconds, then gone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HeaderDownloadsTest {
    private val dispatcher = StandardTestDispatcher()
    private val transfers = MutableStateFlow(Transfers.None)

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.collected(): List<HeaderDownloads> {
        val states = mutableListOf<HeaderDownloads>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            transfers.headerDownloads().collect { states += it }
        }
        return states
    }

    @Test
    fun `running downloads show with their count and progress, then the check, then nothing`() =
        runTest(dispatcher) {
            val states = collected()
            transfers.value = Transfers(downloads = 2, transferredSize = 250, totalSize = 1_000)
            transfers.value = Transfers(downloads = 1, transferredSize = 900, totalSize = 1_000)
            transfers.value = Transfers.None
            advanceTimeBy(DONE_HOLD - 1.milliseconds)
            assertEquals(HeaderDownloads.Done, states.last())

            advanceTimeBy(2.milliseconds)
            assertEquals(
                listOf(
                    HeaderDownloads.Hidden,
                    HeaderDownloads.Running(2, 0.25f),
                    HeaderDownloads.Running(1, 0.9f),
                    HeaderDownloads.Done,
                    HeaderDownloads.Hidden,
                ),
                states,
            )
        }

    @Test
    fun `files being sent alone show nothing, nor change the hold`() =
        runTest(dispatcher) {
            val states = collected()
            transfers.value = Transfers(uploads = 1, totalSize = 10)
            assertEquals(listOf(HeaderDownloads.Hidden), states)

            transfers.value = Transfers(uploads = 1, downloads = 1, totalSize = 10)
            transfers.value = Transfers(uploads = 1, transferredSize = 5, totalSize = 10)
            advanceTimeBy(DONE_HOLD / 2)
            transfers.value = Transfers(uploads = 1, transferredSize = 8, totalSize = 10)
            advanceTimeBy(DONE_HOLD / 2 - 1.milliseconds)
            assertEquals(HeaderDownloads.Done, states.last())

            advanceTimeBy(2.milliseconds)
            assertEquals(HeaderDownloads.Hidden, states.last())
        }

    @Test
    fun `a download starting during the check shows at once`() =
        runTest(dispatcher) {
            val states = collected()
            transfers.value = Transfers(downloads = 1)
            transfers.value = Transfers.None
            advanceTimeBy(DONE_HOLD / 2)
            transfers.value = Transfers(downloads = 1)
            advanceTimeBy(DONE_HOLD)

            assertEquals(
                listOf(
                    HeaderDownloads.Hidden,
                    HeaderDownloads.Running(1, null),
                    HeaderDownloads.Done,
                    HeaderDownloads.Running(1, null),
                ),
                states,
            )
        }

    @Test
    fun `the view model follows the transfers, starting from nothing`() =
        runTest(dispatcher) {
            val repository = FakeTransferRepository()
            val viewModel = HeaderDownloadsViewModel(repository)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.downloads.collect {} }
            runCurrent()
            assertEquals(HeaderDownloads.Hidden, viewModel.downloads.value)

            repository.transfers.value = Transfers(downloads = 3, transferredSize = 45, totalSize = 100)
            runCurrent()
            assertEquals(HeaderDownloads.Running(3, 0.45f), viewModel.downloads.value)

            repository.cancelAll()
            runCurrent()
            assertEquals(HeaderDownloads.Done, viewModel.downloads.value)
        }
}
