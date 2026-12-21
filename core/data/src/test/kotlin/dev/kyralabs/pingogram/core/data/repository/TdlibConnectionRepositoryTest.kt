package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TdlibConnectionRepositoryTest {
    private val client = FakeTdlibClient(authState = AuthState.Ready)
    private val proxies = TdlibProxyRepository(client)
    private val repository = TdlibConnectionRepository(client, proxies)

    /** What TDLib keeps; GetProxies answers with it. */
    private var saved = arrayOf<TdApi.AddedProxy>()

    private fun answerProxies() = client.on(TdApi.GetProxies::class) { TdResult.Success(TdApi.AddedProxies(saved)) }

    private fun proxy(enabled: Boolean) =
        TdApi.AddedProxy(1, 0, enabled, "", TdApi.Proxy("socks.example", 1080, TdApi.ProxyTypeSocks5("", "")))

    /** [TdlibConnectionRepository.throughProxy] once everything asked is answered. */
    private suspend fun TestScope.throughProxy(): StateFlow<Boolean> =
        repository.throughProxy.stateIn(backgroundScope).also { runCurrent() }

    @Test
    fun `is through a proxy while one is in use, connected through it`() =
        runTest {
            saved = arrayOf(proxy(enabled = true))
            answerProxies()
            client.emitConnectionState(TdApi.ConnectionStateReady())

            assertTrue(throughProxy().value)
        }

    @Test
    fun `is not through a proxy while none is in use`() =
        runTest {
            saved = arrayOf(proxy(enabled = false))
            answerProxies()
            client.emitConnectionState(TdApi.ConnectionStateReady())

            assertFalse(throughProxy().value)
        }

    @Test
    fun `connecting to a proxy is through it even before the proxies are read`() =
        runTest {
            val through = throughProxy()
            assertFalse(through.value)

            client.emitConnectionState(TdApi.ConnectionStateConnectingToProxy())
            runCurrent()

            assertTrue(through.value)
        }

    @Test
    fun `reads the proxies once TDLib has opened, signed in or not`() =
        runTest {
            client.authState.value = AuthState.WaitTdlibParameters
            saved = arrayOf(proxy(enabled = true))
            answerProxies()
            val through = throughProxy()
            assertTrue(client.sentOf<TdApi.GetProxies>().isEmpty())
            assertFalse(through.value)

            client.authState.value = AuthState.WaitPhoneNumber
            runCurrent()

            assertTrue(through.value)
        }

    @Test
    fun `turning the proxy off connects directly at once`() =
        runTest {
            saved = arrayOf(proxy(enabled = true))
            answerProxies()
            client.on(TdApi.DisableProxy::class) {
                saved = arrayOf(proxy(enabled = false))
                TdResult.Success(TdApi.Ok())
            }
            client.emitConnectionState(TdApi.ConnectionStateReady())
            val through = throughProxy()
            assertTrue(through.value)

            assertEquals(Outcome.Success(Unit), proxies.disable())
            runCurrent()

            assertFalse(through.value)
        }
}
