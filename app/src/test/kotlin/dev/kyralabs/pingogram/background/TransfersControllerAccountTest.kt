package dev.kyralabs.pingogram.background

import dev.kyralabs.pingogram.core.domain.model.Transfers
import dev.kyralabs.pingogram.core.notifications.AccountTransfers
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.core.testing.FakeTransferRepository
import dev.kyralabs.pingogram.core.testing.transfersAccount
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Whose transfers start the worker with two accounts on the device (`docs/adr/0031-multiple-accounts.md`). */
@OptIn(ExperimentalCoroutinesApi::class)
class TransfersControllerAccountTest {
    private val first = FakeTransferRepository()
    private val second = FakeTransferRepository()
    private val graphs = FakeAccountGraphs(persistentListOf(transfersAccount(0, first), transfersAccount(1, second)))
    private val transfers = AccountTransfers(graphs, FakeDemoRepository()) { error("No demo") }
    private var starts = 0

    @Test
    fun `a file sent from the second account after a switch starts the worker`() =
        runTest {
            // As the process makes it once, while the first account shows.
            TransfersController(transfers.transfers, MutableStateFlow(true), { starts++ }, backgroundScope).start()
            runCurrent()

            graphs.active.value = 1
            second.transfers.value = Transfers(uploads = 1, totalSize = 100)
            runCurrent()

            assertEquals(1, starts)
        }
}
