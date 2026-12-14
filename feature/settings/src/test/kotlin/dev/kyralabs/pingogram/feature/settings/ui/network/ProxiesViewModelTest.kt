package dev.kyralabs.pingogram.feature.settings.ui.network

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.TdlibLinkRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibProxyRepository
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeProxyAutoSwitchRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class ProxiesViewModelTest {
    private val client = FakeTdlibClient()
    private val proxies = FakeProxies(client)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Through the real TDLib repository on FakeTdlibClient, as the app wires it.
    private val autoSwitch = FakeProxyAutoSwitchRepository()

    private fun TestScope.viewModel() =
        ProxiesViewModel(TdlibProxyRepository(client), autoSwitch, TdlibLinkRepository(client)).also { runCurrent() }

    private val ProxiesViewModel.content get() = uiState.value as ProxiesUiState.Content

    @Test
    fun `lists the proxies with how each answered`() =
        runTest {
            proxies.add("fast.example", enabled = true)
            proxies.add("gone.example")
            proxies.unreachable += "gone.example"

            val items = viewModel().content.proxies

            assertEquals(listOf("fast.example", "gone.example"), items.map { it.proxy.proxy.server })
            assertEquals(listOf(ProxyCheck.Available(120.milliseconds), ProxyCheck.Unavailable), items.map { it.check })
            assertTrue(viewModel().content.isProxyOn)
        }

    @Test
    fun `pings each proxy once, and again when asked`() =
        runTest {
            proxies.add("a.example")
            val viewModel = viewModel()
            assertEquals(1, client.sentOf<TdApi.PingProxy>().size)

            viewModel.onEvent(ProxiesEvent.CheckAgain)
            runCurrent()

            assertEquals(2, client.sentOf<TdApi.PingProxy>().size)
        }

    @Test
    fun `test all lists the proxies by speed once all have answered, those that failed last`() =
        runTest {
            proxies.add("slow.example")
            proxies.add("gone.example")
            proxies.add("fast.example")
            proxies.unreachable += "gone.example"
            proxies.serverPings["slow.example"] = 0.9
            proxies.serverPings["fast.example"] = 0.05
            val viewModel = viewModel()
            val servers = { viewModel.content.proxies.map { it.proxy.proxy.server } }
            assertEquals(listOf("slow.example", "gone.example", "fast.example"), servers())

            viewModel.onEvent(ProxiesEvent.CheckAgain)
            runCurrent()

            assertEquals(listOf("fast.example", "slow.example", "gone.example"), servers())
        }

    @Test
    fun `switching to a working proxy is off at first, and turning it on saves and shows`() =
        runTest {
            proxies.add("a.example")
            val viewModel = viewModel()
            assertFalse(viewModel.content.autoSwitch)

            viewModel.onEvent(ProxiesEvent.SetAutoSwitch(true))
            runCurrent()

            assertTrue(autoSwitch.enabled.value)
            assertTrue(viewModel.content.autoSwitch)
        }

    @Test
    fun `a tapped proxy is used, and the list shows it`() =
        runTest {
            proxies.add("a.example", enabled = true)
            val second = proxies.add("b.example")
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.Use(second))
            runCurrent()

            assertEquals(listOf(false, true), viewModel.content.proxies.map { it.proxy.isEnabled })
            assertFalse(viewModel.content.busy)
        }

    @Test
    fun `turning proxies on uses the one used last, and off connects directly`() =
        runTest {
            proxies.add("old.example", lastUsedDate = 100)
            proxies.add("last.example", lastUsedDate = 200)
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.SetProxyOn(true))
            runCurrent()
            assertEquals(
                "last.example",
                viewModel.content.proxies
                    .single { it.proxy.isEnabled }
                    .proxy.proxy.server,
            )

            viewModel.onEvent(ProxiesEvent.SetProxyOn(false))
            runCurrent()
            assertFalse(viewModel.content.isProxyOn)
        }

    @Test
    fun `turning proxies on without one opens the page to add one`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.SetProxyOn(true))

            assertEquals(ProxiesEffect.AddProxy, viewModel.effects.first())
        }

    @Test
    fun `deleting asks first, then removes the proxy`() =
        runTest {
            val id = proxies.add("a.example", name = "Home")
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.Delete(id))
            assertEquals("Home", viewModel.content.deleting?.name)
            assertTrue(client.sentOf<TdApi.RemoveProxy>().isEmpty())

            viewModel.onEvent(ProxiesEvent.ConfirmDelete)
            runCurrent()

            assertNull(viewModel.content.deleting)
            assertTrue(viewModel.content.proxies.isEmpty())
        }

    @Test
    fun `a dismissed deletion removes nothing`() =
        runTest {
            val id = proxies.add("a.example")
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.Delete(id))
            viewModel.onEvent(ProxiesEvent.DismissDelete)
            runCurrent()

            assertNull(viewModel.content.deleting)
            assertEquals(1, viewModel.content.proxies.size)
        }

    @Test
    fun `a change Telegram refuses shows its error`() =
        runTest {
            val id = proxies.add("a.example")
            client.on(TdApi.EnableProxy::class, TdResult.Failure(TdError(500, "Internal")))
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.Use(id))

            assertEquals(ProxiesEffect.ShowError(DomainError.Unknown(500, "Internal")), viewModel.effects.first())
            assertFalse(viewModel.content.busy)
        }

    @Test
    fun `proxies that cannot be read show the error, and try again`() =
        runTest {
            client.on(TdApi.GetProxies::class, TdResult.Failure(TdError(500, "Internal")))
            val viewModel = viewModel()
            assertTrue(viewModel.uiState.value is ProxiesUiState.Error)

            client.on(TdApi.GetProxies::class) { TdResult.Success(TdApi.AddedProxies(emptyArray())) }
            viewModel.onEvent(ProxiesEvent.Retry)
            runCurrent()

            assertTrue(viewModel.content.proxies.isEmpty())
        }

    @Test
    fun `pasting adds every proxy link not in the list, connecting through none`() =
        runTest {
            proxies.add("a.example", enabled = true)
            readsProxyLinks()
            val viewModel = viewModel()

            viewModel.onEvent(
                ProxiesEvent.PasteProxies(
                    "Try tg://proxy?server=a.example&port=1080, https://t.me/socks?server=b.example&port=1080\n" +
                        "and t.me/proxy?server=c.example&port=443&secret=dd00.",
                ),
            )
            runCurrent()

            assertEquals(ProxiesEffect.Pasted(added = 2, known = 1), viewModel.effects.first())
            assertEquals(listOf("a.example", "b.example", "c.example"), viewModel.content.proxies.map { it.server })
            assertEquals(listOf(true, false, false), viewModel.content.proxies.map { it.proxy.isEnabled })
            assertFalse(viewModel.content.busy)
        }

    @Test
    fun `pasting text without proxy links says so and asks TDLib nothing`() =
        runTest {
            proxies.add("a.example")
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.PasteProxies("see https://t.me/pingogram and tg://resolve?domain=x"))

            assertEquals(ProxiesEffect.NoProxyLinks, viewModel.effects.first())
            assertTrue(client.sentOf<TdApi.GetInternalLinkType>().isEmpty())
            assertTrue(client.sentOf<TdApi.AddProxy>().isEmpty())
        }

    @Test
    fun `pasted proxies all in the list add nothing and say so`() =
        runTest {
            proxies.add("a.example")
            readsProxyLinks()
            val viewModel = viewModel()

            viewModel.onEvent(ProxiesEvent.PasteProxies("tg://socks?server=a.example&port=1080"))
            runCurrent()

            assertEquals(ProxiesEffect.Pasted(added = 0, known = 1), viewModel.effects.first())
            assertTrue(client.sentOf<TdApi.AddProxy>().isEmpty())
        }

    @Test
    fun `a pasted proxy Telegram refuses shows its error, and the others are added`() =
        runTest {
            readsProxyLinks()
            client.on(TdApi.AddProxy::class) { request ->
                if (request.proxy.server == "bad.example") {
                    TdResult.Failure(TdError(400, "PROXY_SECRET_INVALID"))
                } else {
                    proxies.saved += TdApi.AddedProxy(9, 0, false, "", request.proxy)
                    TdResult.Success(proxies.saved.last())
                }
            }
            val viewModel = viewModel()

            val links = "tg://proxy?server=bad.example&port=443 tg://proxy?server=ok.example&port=443"
            viewModel.onEvent(ProxiesEvent.PasteProxies(links))
            runCurrent()

            assertEquals(ProxiesEffect.Pasted(added = 1, known = 0), viewModel.effects.first())
            assertTrue(viewModel.effects.first() is ProxiesEffect.ShowError)
            assertEquals(listOf("ok.example"), viewModel.content.proxies.map { it.server })
        }

    private val ProxyItem.server get() = proxy.proxy.server

    /** TDLib reads a proxy link as the proxy its server and port name: SOCKS5, or MTProto with a secret. */
    private fun readsProxyLinks() =
        client.on(TdApi.GetInternalLinkType::class) { request ->
            val query =
                request.link
                    .substringAfter('?')
                    .split('&')
                    .associate { it.substringBefore('=') to it.substringAfter('=') }
            val secret = query["secret"]
            val type = if (secret != null) TdApi.ProxyTypeMtproto(secret) else TdApi.ProxyTypeSocks5("", "")
            val proxy = TdApi.Proxy(query.getValue("server"), query.getValue("port").toInt(), type)
            TdResult.Success(TdApi.InternalLinkTypeProxy(proxy))
        }
}
