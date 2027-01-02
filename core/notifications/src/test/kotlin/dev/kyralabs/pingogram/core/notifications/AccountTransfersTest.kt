package dev.kyralabs.pingogram.core.notifications

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Transfers
import dev.kyralabs.pingogram.core.domain.repository.TransferRepository
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.core.testing.FakeTransferRepository
import dev.kyralabs.pingogram.core.testing.transfersAccount
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [AccountTransfers]: every account's transfers together, whichever account shows. */
class AccountTransfersTest {
    private val first = FakeTransferRepository()
    private val second = FakeTransferRepository()
    private val demoTransfers = FakeTransferRepository()
    private val graphs = FakeAccountGraphs(persistentListOf(transfersAccount(0, first), transfersAccount(1, second)))
    private val demo = FakeDemoRepository()
    private val transfers = AccountTransfers(graphs, demo) { demoTransfers }

    @Test
    fun `it adds up every account's transfers, whichever account shows`() =
        runTest {
            transfers.transfers.test {
                assertEquals(Transfers.None, awaitItem())

                first.transfers.value = Transfers(uploads = 1, transferredSize = 10, totalSize = 100)
                assertEquals(Transfers(uploads = 1, transferredSize = 10, totalSize = 100), awaitItem())

                graphs.active.value = 1
                second.transfers.value = Transfers(uploads = 1, downloads = 2, transferredSize = 5, totalSize = 50)
                assertEquals(Transfers(uploads = 2, downloads = 2, transferredSize = 15, totalSize = 150), awaitItem())
            }
        }

    @Test
    fun `an account that leaves the device drops out of the sum`() =
        runTest {
            first.transfers.value = Transfers(uploads = 1)
            second.transfers.value = Transfers(downloads = 3)

            transfers.transfers.test {
                assertEquals(Transfers(uploads = 1, downloads = 3), awaitItem())

                graphs.accountList.value = persistentListOf(transfersAccount(0, first))
                assertEquals(Transfers(uploads = 1), awaitItem())
            }
        }

    @Test
    fun `the demo's transfers count while the demo shows, beside the accounts'`() =
        runTest {
            first.transfers.value = Transfers(uploads = 1)
            demoTransfers.transfers.value = Transfers(uploads = 4)

            transfers.transfers.test {
                assertEquals(Transfers(uploads = 1), awaitItem())

                demo.enter()
                assertEquals(Transfers(uploads = 5), awaitItem())

                demo.leave()
                assertEquals(Transfers(uploads = 1), awaitItem())
            }
        }

    @Test
    fun `Cancel stops what it counts, in every account and in the demo while it shows`() =
        runTest {
            first.transfers.value = Transfers(uploads = 1)
            second.transfers.value = Transfers(downloads = 1)
            graphs.active.value = 1

            assertTrue(transfers.cancelAll() is Outcome.Success)

            assertEquals(listOf(1, 1, 0), listOf(first.cancelled, second.cancelled, demoTransfers.cancelled))
            assertEquals(Transfers.None, transfers.transfers.first())

            demo.enter()
            transfers.cancelAll()
            assertEquals(listOf(2, 2, 1), listOf(first.cancelled, second.cancelled, demoTransfers.cancelled))
        }

    @Test
    fun `Cancel tries every account and fails with the first one's error`() =
        runTest {
            val failing =
                object : TransferRepository {
                    override val transfers = MutableStateFlow(Transfers(uploads = 1))

                    override suspend fun cancelAll(): Outcome<Unit> = Outcome.Failure(DomainError.Network)
                }
            graphs.accountList.value = persistentListOf(transfersAccount(0, failing), transfersAccount(1, second))

            assertEquals(Outcome.Failure(DomainError.Network), transfers.cancelAll())
            assertEquals(1, second.cancelled)
        }
}
