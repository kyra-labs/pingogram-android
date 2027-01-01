package dev.kyralabs.pingogram.feature.calls

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Call
import dev.kyralabs.pingogram.core.domain.model.CallSignalingData
import dev.kyralabs.pingogram.core.domain.model.CallState
import dev.kyralabs.pingogram.core.domain.repository.AccountGraph
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.feature.calls.ui.FakeUserRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import kotlin.time.Duration

/** Every account's calls as one repository (`docs/adr/0031-multiple-accounts.md`), each id carrying its account. */
@OptIn(ExperimentalCoroutinesApi::class)
class AllAccountsCallRepositoryTest {
    private val first = FakeCallRepository()
    private val second = FakeCallRepository()
    private val graphs =
        FakeAccountGraphs(
            accounts = persistentListOf(AccountGraph(0, repositories(first)), AccountGraph(1, repositories(second))),
            activeSlot = 1,
        )
    private val demo = FakeDemoRepository()
    private val demoCalls = FakeCallRepository()
    private val calls = AllAccountsCallRepository(graphs, demo) { demoCalls }
    private val secondUsers = FakeUserRepository()

    /** An account's repositories that answer only its calls. */
    private fun repositories(calls: FakeCallRepository): AccountRepositories =
        Proxy.newProxyInstance(
            AccountRepositories::class.java.classLoader,
            arrayOf(AccountRepositories::class.java),
        ) { self, method, args ->
            when (method.name) {
                "callRepository" -> calls
                "userRepository" -> secondUsers.takeIf { calls === second } ?: error("Not used: userRepository")
                "equals" -> self === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(self)
                "toString" -> "AccountRepositories"
                else -> error("Not used: ${method.name}")
            }
        } as AccountRepositories

    @Test
    fun `a new call goes out from the account the screens show, and from none while the demo shows`() =
        runTest {
            val starting = ShownStartingAccount(graphs, demo)
            assertEquals(1, starting.slot())
            graphs.active.value = 0
            assertEquals(0, starting.slot())

            demo.enter()
            assertEquals(null, starting.slot())
        }

    @Test
    fun `a call's people are its account's, and without an account what the screens show now`() {
        var shown = FakeUserRepository()
        val users = AccountCallUsers(graphs) { shown }

        assertSame(secondUsers, users.of(1))
        assertSame(shown, users.of(null))
        shown = FakeUserRepository()
        assertSame(shown, users.of(null))
        // An account that left the device.
        assertSame(shown, users.of(5))
    }

    private fun ringing(id: Int) =
        Call(id, userId = 42, isOutgoing = false, isVideo = false, state = CallState.Pending(true, true))

    @Test
    fun `every account's calls come together, another account's ids carrying its slot`() =
        runTest {
            first.update(ringing(1))
            second.update(ringing(1))

            val all = calls.calls.first()

            assertEquals(setOf(1, CallIds.of(1, 1)), all.keys)
            assertEquals(1, CallIds.slotOf(all.keys.max()))
            assertEquals(CallIds.of(1, 1), all.getValue(CallIds.of(1, 1)).id)
        }

    @Test
    fun `actions go to the call's own account, with TDLib's id`() =
        runTest {
            calls.acceptCall(CallIds.of(1, 5), ENGINE_PROTOCOL)
            calls.discardCall(3, isDisconnected = false, Duration.ZERO, isVideo = false, connectionId = 0)
            calls.sendSignalingData(CallIds.of(1, 5), byteArrayOf(1))

            assertEquals(listOf(5 to ENGINE_PROTOCOL), second.accepted)
            assertEquals(listOf(3), first.discarded.map { it.callId })
            assertEquals(listOf(5), second.sent.map { it.first })
            assertTrue(first.accepted.isEmpty())
        }

    @Test
    fun `a new call goes out from the shown account`() =
        runTest {
            val started = calls.startCall(42, isVideo = false, protocol = ENGINE_PROTOCOL)

            assertEquals(Outcome.Success(CallIds.of(1, FakeCallRepository.STARTED_CALL_ID)), started)
            assertEquals(listOf(42L to ENGINE_PROTOCOL), second.started)
            assertTrue(first.started.isEmpty())
        }

    @Test
    fun `the other side's data names the call with its account`() =
        runTest {
            val received = mutableListOf<Int>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                calls.signalingData.collect { received += it.callId }
            }
            runCurrent()

            second.signaling.emit(CallSignalingData(5, byteArrayOf(1)))
            first.signaling.emit(CallSignalingData(5, byteArrayOf(1)))
            runCurrent()

            assertEquals(listOf(CallIds.of(1, 5), 5), received)
        }

    @Test
    fun `a call of an account that left the device fails`() =
        runTest {
            graphs.accountList.value = persistentListOf(AccountGraph(0, repositories(first)))

            assertTrue(calls.acceptCall(CallIds.of(1, 5), ENGINE_PROTOCOL) is Outcome.Failure)
        }

    @Test
    fun `the first account's ids are TDLib's`() {
        assertEquals(7, CallIds.of(0, 7))
        assertEquals(0, CallIds.slotOf(7))
        assertEquals(7, CallIds.tdlibId(CallIds.of(3, 7)))
    }

    @Test
    fun `while the demo shows, only its calls come, and its actions and new calls go to it`() =
        runTest {
            demo.isDemo.value = true
            first.update(ringing(1))
            demoCalls.update(ringing(2))

            val all = calls.calls.first()
            val started = calls.startCall(42, isVideo = false, protocol = ENGINE_PROTOCOL)
            calls.acceptCall(CallIds.of(CallIds.DEMO_SLOT, 2), ENGINE_PROTOCOL)

            assertEquals(setOf(CallIds.of(CallIds.DEMO_SLOT, 2)), all.keys)
            assertEquals(Outcome.Success(CallIds.of(CallIds.DEMO_SLOT, FakeCallRepository.STARTED_CALL_ID)), started)
            assertEquals(listOf(2 to ENGINE_PROTOCOL), demoCalls.accepted)
            assertTrue(second.started.isEmpty())
        }
}
