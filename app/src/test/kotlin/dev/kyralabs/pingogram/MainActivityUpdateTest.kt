package dev.kyralabs.pingogram

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.notifications.AppUpdateIntents
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateDownloads
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateInstaller
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.di.AppUpdateModule
import dev.kyralabs.pingogram.update.NoAppUpdates
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.settings.R as SettingsR

/**
 * The tap on an update's notification, end to end in [MainActivity] (`REQUIREMENTS.md` FR-X34): the Update page opens,
 * also over an app that is open already, and only where Pingogram updates itself, as any app may send the same intent.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, AppUpdateModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityUpdateTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).apply {
            // TDLib's answer once a chat list is loaded completely: the chat list is empty.
            on(TdApi.LoadChats::class, TdResult.Failure(TdError(404, "Not Found")))
        }

    private val fakeUpdates = FakeAppUpdateRepository()

    @BindValue
    @JvmField
    val updates: AppUpdateRepository = fakeUpdates

    @BindValue
    @JvmField
    val downloads: AppUpdateDownloads = FakeAppUpdateDownloads()

    @BindValue
    @JvmField
    val downloader: AppUpdateDownloader = NoAppUpdates

    @BindValue
    @JvmField
    val installer: AppUpdateInstaller = FakeAppUpdateInstaller()

    @Before
    fun setUp() = hiltRule.inject()

    @Test
    fun `it opens the Update page`() {
        ActivityScenario.launch<MainActivity>(updateIntent()).use {
            awaitText(SettingsR.string.settings_update_up_to_date)
        }
    }

    @Test
    fun `it opens the Update page over the open app`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitText(R.string.nav_chats)
            assertEquals(0, fakeUpdates.checks)

            scenario.onActivity {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, updateIntent())
            }

            awaitText(SettingsR.string.settings_update_up_to_date)
        }
    }

    @Test
    fun `it opens nothing where another app looks after updates`() {
        fakeUpdates.isActive.value = false
        ActivityScenario.launch<MainActivity>(updateIntent()).use {
            awaitText(R.string.nav_chats)
            composeRule.waitForIdle()

            assertEquals(0, fakeUpdates.checks)
        }
    }

    /** What the notification's tap sends. */
    private fun updateIntent(): Intent {
        val context = RuntimeEnvironment.getApplication()
        val tap = checkNotNull(AppUpdateIntents.openUpdatePendingIntent(context))
        return Intent(shadowOf(tap).savedIntent).setClass(context, MainActivity::class.java)
    }

    private fun awaitText(
        @StringRes id: Int,
    ) {
        val text = RuntimeEnvironment.getApplication().getString(id)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
