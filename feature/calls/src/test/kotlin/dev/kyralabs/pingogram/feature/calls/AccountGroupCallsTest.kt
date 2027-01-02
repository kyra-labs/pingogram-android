package dev.kyralabs.pingogram.feature.calls

import androidx.test.core.app.ApplicationProvider
import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.repository.AccountGraph
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.domain.repository.AuthRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Proxy

/** Which account [AccountGroupCalls] names for a new voice chat, and when it says that account is gone. */
@RunWith(RobolectricTestRunner::class)
class AccountGroupCallsTest {
    /** One account's parts, which answer only what a voice chat asks for. */
    private class Account {
        val groupCalls = FakeGroupCallRepository()
        val conferences = FakeConferenceCallRepository()
        val step = MutableStateFlow<AuthStep>(AuthStep.Ready)
        val repositories: AccountRepositories =
            proxy { method ->
                when (method) {
                    "groupCallRepository" -> {
                        groupCalls
                    }

                    "conferenceCallRepository" -> {
                        conferences
                    }

                    "chatRepository" -> {
                        proxy<ChatRepository> { error("Not used: $it") }
                    }

                    "authRepository" -> {
                        proxy<AuthRepository> {
                            if (it ==
                                "getAuthStep"
                            ) {
                                step
                            } else {
                                error("Not used: $it")
                            }
                        }
                    }

                    else -> {
                        error("Not used: $method")
                    }
                }
            }
    }

    private val first = Account()
    private val second = Account()
    private val demoAccount = Account()
    private val graphs =
        FakeAccountGraphs(persistentListOf(AccountGraph(0, first.repositories), AccountGraph(1, second.repositories)))
    private val demo = FakeDemoRepository()
    private val accounts =
        AccountGroupCalls(
            ApplicationProvider.getApplicationContext(),
            graphs,
            demo,
            { demoAccount.groupCalls },
            { demoAccount.conferences },
            { demoAccount.repositories.chatRepository() },
        )

    @Test
    fun `without a slot it is the account shown now, with one that account, and none for an empty slot`() {
        assertSame(first.groupCalls, accounts.of(null)?.groupCalls)
        graphs.active.value = 1

        val shown = checkNotNull(accounts.of(null))
        assertEquals(1, shown.slot)
        assertSame(second.groupCalls, shown.groupCalls)
        assertSame(second.conferences, shown.conferences)
        assertSame(first.groupCalls, accounts.of(0)?.groupCalls)
        assertNull(accounts.of(2))
    }

    @Test
    fun `an account is gone once it is signed out, or removed from the device`() =
        runTest {
            val signedOut = checkNotNull(accounts.of(0))
            val removed = checkNotNull(accounts.of(1))
            assertEquals(true to true, signedOut.present.first() to removed.present.first())

            first.step.value = AuthStep.LoggingOut
            graphs.accountList.value = persistentListOf(AccountGraph(0, first.repositories))

            assertEquals(false to false, signedOut.present.first() to removed.present.first())
        }

    @Test
    fun `while the demo shows it is the demo, which names no account and is gone when the demo is left`() =
        runTest {
            demo.enter()

            val shown = checkNotNull(accounts.of(null))
            assertNull(shown.slot)
            assertSame(demoAccount.groupCalls, shown.groupCalls)
            assertEquals(true, shown.present.first())

            demo.leave()
            assertEquals(false, shown.present.first())
        }
}

/** An instance of [T] whose methods are answered by [answer], by name; identity for equals. */
private inline fun <reified T : Any> proxy(crossinline answer: (String) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
        when (method.name) {
            "equals" -> self === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(self)
            "toString" -> T::class.java.simpleName
            else -> answer(method.name)
        }
    } as T
