package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes

/** [requestWhenReady]: a request sent only once TDLib has opened its database, and only for a signed-in account. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibRequestTest {
    private val client =
        FakeTdlibClient().apply { on(TdApi.LoadChats::class, TdResult.Success(TdApi.Ok())) }

    private fun loadChats() = TdApi.LoadChats(TdApi.ChatListMain(), PAGE)

    @Test
    fun `sends at once when TDLib is ready, without suspending`() =
        runTest {
            client.authState.value = AuthState.Ready

            val answer = async(start = CoroutineStart.UNDISPATCHED) { client.requestWhenReady(loadChats()) }

            // Undispatched and never suspended: done before the test dispatcher ran anything.
            assertTrue(answer.isCompleted)
            assertTrue(answer.await() is Outcome.Success)
            assertEquals(1, client.sentOf<TdApi.LoadChats>().size)
        }

    @Test
    fun `waits while TDLib opens its database, with no timeout of its own, then sends`() =
        runTest {
            client.authState.value = AuthState.WaitTdlibParameters

            val answer = async { client.requestWhenReady(loadChats()) }
            advanceTimeBy(10.minutes)
            runCurrent()
            assertFalse(answer.isCompleted)
            assertTrue(client.sent.isEmpty())

            client.authState.value = AuthState.Ready
            assertTrue(answer.await() is Outcome.Success)
            assertEquals(1, client.sentOf<TdApi.LoadChats>().size)
        }

    @Test
    fun `sends nothing when TDLib opens signed out`() =
        runTest {
            client.authState.value = AuthState.Initializing

            val answer = async { client.requestWhenReady(loadChats()) }
            runCurrent()
            client.authState.value = AuthState.WaitPhoneNumber

            assertEquals(Outcome.Failure(DomainError.Unauthorized), answer.await())
            assertTrue(client.sent.isEmpty())
        }

    @Test
    fun `sends nothing at any step but ready once TDLib has opened`() =
        runTest {
            for (state in listOf(
                AuthState.WaitPhoneNumber,
                AuthState.LoggingOut,
                AuthState.Closing,
                AuthState.Closed,
            )) {
                client.authState.value = state

                assertEquals(Outcome.Failure(DomainError.Unauthorized), client.requestWhenReady(loadChats()))
            }
            assertTrue(client.sent.isEmpty())
        }

    @Test
    fun `stops waiting when its caller is cancelled`() =
        runTest {
            client.authState.value = AuthState.Initializing

            val answer = async { client.requestWhenReady(loadChats()) }
            runCurrent()
            answer.cancel()
            client.authState.value = AuthState.Ready
            runCurrent()

            assertTrue(answer.isCancelled)
            assertTrue(client.sent.isEmpty())
        }

    private companion object {
        const val PAGE = 20
    }
}
