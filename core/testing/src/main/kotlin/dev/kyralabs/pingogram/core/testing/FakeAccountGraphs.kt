package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.repository.AccountGraph
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.domain.repository.TransferRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.reflect.Proxy

/** [AccountGraphs] for tests: the accounts as set ([accountList]), the shown one's slot as set ([active]). */
class FakeAccountGraphs(
    accounts: ImmutableList<AccountGraph> = persistentListOf(),
    activeSlot: Int = 0,
) : AccountGraphs {
    val accountList = MutableStateFlow(accounts)
    val active = MutableStateFlow(activeSlot)

    override val accounts = accountList
    override val activeSlot = active

    override fun repositories(slot: Int): AccountRepositories? =
        accountList.value.firstOrNull { it.slot == slot }?.repositories
}

/** The account in [slot] with only its [transfers]: every other repository fails when asked for. */
fun transfersAccount(
    slot: Int,
    transfers: TransferRepository,
): AccountGraph =
    AccountGraph(
        slot,
        Proxy.newProxyInstance(
            AccountRepositories::class.java.classLoader,
            arrayOf(AccountRepositories::class.java),
        ) { _, method, _ ->
            if (method.name == "transferRepository") transfers else error("Not used: ${method.name}")
        } as AccountRepositories,
    )
