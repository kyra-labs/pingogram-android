package dev.kyralabs.pingogram.core.data.usecase

import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeMiniAppSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.FakeWebViewSupportRepository
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [DefaultCheckMainMiniApp]: the setting, then WebView, then the bot, asking nothing after the first that says no. */
class DefaultCheckMainMiniAppTest {
    private val client = FakeTdlibClient()
    private val settings = FakeMiniAppSettingsRepository()
    private val webView = FakeWebViewSupportRepository()

    private fun TestScope.check(): DefaultCheckMainMiniApp {
        val users = TdlibUserRepository(client, backgroundScope)
        return DefaultCheckMainMiniApp(settings, webView) { users }
    }

    private fun answerBot(restriction: String? = null) {
        val bot =
            TdApiFixtures
                .user(id = BOT, firstName = "Finder", lastName = "Bot", type = TdApi.UserTypeBot())
                .apply { restrictionInfo = restriction?.let { TdApi.RestrictionInfo(it, false) } }
        client.on(TdApi.GetUser::class, TdResult.Success(bot))
    }

    @Test
    fun `with Mini Apps off, as by default, it says so without asking WebView or TDLib`() =
        runTest {
            answerBot()

            assertEquals(MiniAppCheck.MiniAppsOff, check().check(BOT))
            assertEquals(0, webView.checks)
            assertTrue(client.sentOf<TdApi.GetUser>().isEmpty())
        }

    @Test
    fun `with an outdated WebView it asks for an update without reading the bot`() =
        runTest {
            settings.setEnabled(true)
            webView.runsMiniApps = false
            answerBot()

            assertEquals(MiniAppCheck.NeedsWebView, check().check(BOT))
            assertTrue(client.sentOf<TdApi.GetUser>().isEmpty())
        }

    @Test
    fun `a bot restricted for the user gives Telegram's reason`() =
        runTest {
            settings.setEnabled(true)
            answerBot(restriction = "Not available in your country")

            assertEquals(MiniAppCheck.Restricted("Not available in your country"), check().check(BOT))
        }

    @Test
    fun `a bot that cannot be read gives the error`() =
        runTest {
            settings.setEnabled(true)

            assertTrue(check().check(BOT) is MiniAppCheck.Failed)
        }

    @Test
    fun `otherwise it opens, titled with the bot's name`() =
        runTest {
            settings.setEnabled(true)
            answerBot()

            assertEquals(MiniAppCheck.Open("Finder Bot"), check().check(BOT))
            assertEquals(1, webView.checks)
        }

    private companion object {
        const val BOT = 300L
    }
}
