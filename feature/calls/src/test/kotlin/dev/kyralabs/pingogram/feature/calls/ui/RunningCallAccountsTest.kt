package dev.kyralabs.pingogram.feature.calls.ui

import dev.kyralabs.pingogram.core.domain.repository.AccountGraph
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.ContactRepository
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.feature.calls.ActiveCall
import dev.kyralabs.pingogram.feature.calls.ActiveGroupCall
import dev.kyralabs.pingogram.feature.calls.CallIds
import dev.kyralabs.pingogram.feature.calls.CallPhase
import dev.kyralabs.pingogram.feature.calls.FakeConferenceCallRepository
import dev.kyralabs.pingogram.feature.calls.FakeGroupCallRepository
import dev.kyralabs.pingogram.feature.calls.GroupCallPhase
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

/** Which account a call's screens read ([RunningCallAccounts]): the call's, whichever account the screens show. */
class RunningCallAccountsTest {
    /** One account's parts, which answer only what a call's screens ask for. */
    private class Account {
        val groupCalls = FakeGroupCallRepository()
        val conferences = FakeConferenceCallRepository()
        val users = FakeUserRepository()
        val contacts = notUsed<ContactRepository>()
        val repositories: AccountRepositories =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AccountRepositories::class.java)) { _, method, _ ->
                when (method.name) {
                    "groupCallRepository" -> groupCalls
                    "conferenceCallRepository" -> conferences
                    "chatRepository" -> notUsed<ChatRepository>()
                    "userRepository" -> users
                    "contactRepository" -> contacts
                    else -> error("Not used: ${method.name}")
                }
            } as AccountRepositories
    }

    private val first = Account()
    private val second = Account()

    /** What the screens show: the second account after a switch, or the demo. */
    private val shown = Account()
    private val graphs =
        FakeAccountGraphs(persistentListOf(AccountGraph(0, first.repositories), AccountGraph(1, second.repositories)))
    private var callSlot: Int? = null
    private val accounts =
        RunningCallAccounts(graphs, { callSlot }) {
            ShownCallScreenAccount(shown.groupCalls, shown.conferences, notUsed(), shown.users, shown.contacts)
        }

    @Test
    fun `a call's screens read the call's account after the user switched to another`() {
        callSlot = 0
        graphs.active.value = 1

        val account = accounts.current()

        assertSame(first.groupCalls, account.groupCalls)
        assertSame(first.conferences, account.conferences)
        assertSame(first.users, account.users)
        assertSame(first.contacts, account.contacts)
    }

    @Test
    fun `a voice chat to join is looked up in what the screens show, whatever call goes on`() {
        callSlot = 0
        graphs.active.value = 1

        assertSame(shown.groupCalls, accounts.shown().groupCalls)
    }

    @Test
    fun `without a call, and for the demo's, they read what the screens show`() {
        val account = accounts.current()

        assertSame(shown.groupCalls, account.groupCalls)
        assertSame(shown.users, account.users)
        assertSame(shown.contacts, account.contacts)
    }

    @Test
    fun `a call whose account left the device reads what the screens show`() {
        callSlot = 1
        graphs.accountList.value = persistentListOf(AccountGraph(0, first.repositories))

        assertSame(shown.groupCalls, accounts.current().groupCalls)
    }

    @Test
    fun `the call going on is the voice chat, else the one-to-one call`() {
        val voiceChat = ActiveGroupCall(100, 5, GroupCallPhase.Connected, slot = 1)
        val call = ActiveCall(42, CallIds.of(0, 7), isOutgoing = true, CallPhase.Connected)

        assertEquals(1, currentCallSlot(voiceChat, call))
        assertEquals(0, currentCallSlot(null, call))
        assertNull(currentCallSlot(null, null))
        assertNull(currentCallSlot(null, call.copy(callId = CallIds.of(CallIds.DEMO_SLOT, 7))))
    }
}
