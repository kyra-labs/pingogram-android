package dev.kyralabs.pingogram.core.notifications

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Transfers
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.TransferRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * The transfers of every account on the device together (`docs/adr/0009-background-transfers.md`): an account goes
 * on sending and downloading after the user switches, and there is one [TransfersWorker] and one notification. The
 * demo's count while the demo shows; [AccountGraphs] never has it. An account that leaves the device drops out.
 *
 * A type of its own, not a [TransferRepository]: only what starts the worker, the worker and its "Cancel" use it.
 */
@Singleton
class AccountTransfers
    @Inject
    constructor(
        private val graphs: AccountGraphs,
        private val demo: DemoRepository,
        // The shown graph's, asked while the demo shows: the demo's.
        private val shown: Provider<TransferRepository>,
    ) {
        /** Every account's [Transfers] added up, then every change; [Transfers.None] with nothing on its way. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val transfers: Flow<Transfers> =
            repositories()
                .flatMapLatest { all ->
                    if (all.isEmpty()) {
                        flowOf(Transfers.None)
                    } else {
                        combine(all.map { it.transfers }) { each -> each.reduce(Transfers::plus) }
                    }
                }.distinctUntilChanged()

        /**
         * Cancels what [transfers] counts, in every account ([TransferRepository.cancelAll]). Fails with the first
         * account's error, after trying them all.
         */
        suspend fun cancelAll(): Outcome<Unit> =
            repositories()
                .first()
                .map { it.cancelAll() }
                .firstOrNull { it is Outcome.Failure } ?: Outcome.Success(Unit)

        private fun repositories(): Flow<List<TransferRepository>> =
            combine(graphs.accounts, demo.isDemo) { accounts, isDemo ->
                accounts.map { it.repositories.transferRepository() } + if (isDemo) listOf(shown.get()) else emptyList()
            }
    }

private operator fun Transfers.plus(other: Transfers) =
    Transfers(
        uploads = uploads + other.uploads,
        downloads = downloads + other.downloads,
        transferredSize = transferredSize + other.transferredSize,
        totalSize = totalSize + other.totalSize,
    )
