package dev.kyralabs.pingogram.di

import dev.kyralabs.pingogram.core.data.di.Accounts
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.tdlib.AccountSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The account whose files the screens show, for the app-wide loaders of pictures and stickers: the demo's while it is
 * on (`docs/adr/0034-demo-mode-for-store-review.md`), otherwise the active account's. [AccountGraphs] never has the
 * demo, as the background parts that follow it must not see it, so the demo's files come from [demoFiles].
 */
@Singleton
class ShownAccount internal constructor(
    private val graphs: AccountGraphs,
    private val isDemo: StateFlow<Boolean>,
    private val demoFiles: () -> FileRepository?,
) {
    @Inject
    constructor(graphs: AccountGraphs, accounts: Accounts) : this(
        graphs = graphs,
        isDemo = accounts.isDemo,
        demoFiles = { accounts.active.takeIf { accounts.activeSlot.isDemo }?.fileRepository() },
    )

    /** The slot the screens show: [DEMO_SLOT] while the demo is on. */
    val slot: Int get() = if (isDemo.value) DEMO_SLOT else graphs.activeSlot.value

    /** The files of the account in [slot]: null when it is not on the device, and the demo's once the demo is off. */
    fun files(slot: Int = this.slot): FileRepository? =
        when {
            slot != DEMO_SLOT -> graphs.repositories(slot)?.fileRepository()
            isDemo.value -> demoFiles()
            else -> null
        }

    /**
     * Each time what an app-wide cache of the shown account's files holds stops being valid: the accounts' reasons
     * ([staleAccountFiles]), and the demo turning on or off, whose file ids are its own.
     */
    fun staleFiles(): Flow<Unit> = merge(graphs.staleAccountFiles(), isDemo.drop(1).map {})

    internal companion object {
        /** The demo's slot, which is none of [AccountGraphs]' accounts. */
        val DEMO_SLOT = AccountSlot.Demo.index
    }
}
