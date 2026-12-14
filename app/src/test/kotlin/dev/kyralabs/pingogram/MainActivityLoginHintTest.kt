package dev.kyralabs.pingogram

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.startup.LoginHint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.MILLISECONDS
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlin.coroutines.EmptyCoroutineContext
import dev.kyralabs.pingogram.feature.auth.R as AuthR

/**
 * A start from a "signed in" sign-in hint, end to end in [MainActivity] on a [FakeTdlibClient] that has not opened its
 * database yet (`docs/adr/0050-start-from-the-last-known-sign-in-state.md`): the tabs show at once, and TDLib's answer
 * keeps them or replaces them with the login flow.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityLoginHintTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.WaitTdlibParameters, connectionState = ConnectionState.Ready).apply {
            // TDLib's answer once a chat list is loaded completely: the chat list is empty.
            on(TdApi.LoadChats::class, TdResult.Failure(TdError(404, "Not Found")))
            on(TdApi.GetInternalLinkType::class, TdResult.Success(TdApi.InternalLinkTypeSettings(null)))
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Inject
    lateinit var loginHint: LoginHint

    @Before
    fun setUp() {
        hiltRule.inject()
        // The first account's hint as the last start left it; the test application reads none itself.
        RuntimeEnvironment
            .getApplication()
            .noBackupFilesDir
            .resolve("sign_in")
            .writeText("1\nsigned_in\n")
        runBlocking { loginHint.read() }
    }

    @Test
    fun `shows the tabs before TDLib opens, and loads the chats once it is ready`() {
        launch().use {
            awaitTabs(shown = true)
            assertTrue(tdlib.sentOf<TdApi.LoadChats>().isEmpty())

            runBlocking { tdlib.emitAuthorizationState(TdApiFixtures.ready()) }

            composeRule.waitUntil(TIMEOUT_MILLIS) { tdlib.sentOf<TdApi.LoadChats>().isNotEmpty() }
            composeRule.waitForIdle()
            assertEquals(1, tdlib.sentOf<TdApi.LoadChats>().size)
            awaitTabs(shown = true)
        }
    }

    @Test
    fun `TDLib signed out replaces the tabs with the welcome screen`() {
        launch().use {
            awaitTabs(shown = true)

            runBlocking { tdlib.emitAuthorizationState(TdApiFixtures.waitPhoneNumber()) }

            awaitText(AuthR.string.auth_start_messaging)
            awaitTabs(shown = false)
            assertTrue(tdlib.sentOf<TdApi.LoadChats>().isEmpty())
        }
    }

    @Test
    fun `a link waits for TDLib's answer`() {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse(SETTINGS_LINK), application(), MainActivity::class.java)
        launch(link).use {
            awaitTabs(shown = true)
            composeRule.waitForIdle()
            assertTrue(tdlib.sentOf<TdApi.GetInternalLinkType>().isEmpty())

            // TDLib's answer, from a thread of its own, reaches the main thread through the Default dispatcher's
            // threads: held, it comes only after the main thread went idle, as it can under load.
            val answer =
                holdingDefaultThreads {
                    val answer = thread { runBlocking { tdlib.emitAuthorizationState(TdApiFixtures.ready()) } }
                    composeRule.waitForIdle()
                    answer
                }

            awaitSent<TdApi.GetInternalLinkType>()
            answer.join(TIMEOUT_MILLIS)
            assertEquals(SETTINGS_LINK, tdlib.sentOf<TdApi.GetInternalLinkType>().single().link)
        }
    }

    private fun launch(intent: Intent = Intent(application(), MainActivity::class.java)) =
        ActivityScenario.launch<MainActivity>(intent)

    private fun awaitTabs(shown: Boolean) {
        val chats = string(R.string.nav_chats)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule
                .onAllNodes(hasText(chats) or hasContentDescription(chats))
                .fetchSemanticsNodes()
                .isNotEmpty() == shown
        }
    }

    private fun awaitText(
        @StringRes id: Int,
    ) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(string(id))).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * Waits until TDLib was sent a [T], running the main thread at each look: what sends it may resume there from
     * another thread at any time, and [waitUntil][androidx.compose.ui.test.junit4.ComposeTestRule.waitUntil] alone
     * runs only the composition, not the main thread's queue.
     */
    private inline fun <reified T : TdApi.Function<*>> awaitSent() {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            tdlib.sentOf<T>().isNotEmpty()
        }
    }

    /** Runs [block] with every thread of [Dispatchers.Default] busy, so that what is sent there runs after it. */
    private fun <T> holdingDefaultThreads(block: () -> T): T {
        val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val started = CountDownLatch(threads)
        val release = CountDownLatch(1)
        repeat(threads) {
            Dispatchers.Default.dispatch(EmptyCoroutineContext) {
                started.countDown()
                release.await()
            }
        }
        try {
            assertTrue("The Default dispatcher's threads were not held", started.await(TIMEOUT_MILLIS, MILLISECONDS))
            return block()
        } finally {
            release.countDown()
        }
    }

    private fun application() = RuntimeEnvironment.getApplication()

    private fun string(
        @StringRes id: Int,
    ): String = application().getString(id)

    private companion object {
        const val SETTINGS_LINK = "tg://settings"
        const val TIMEOUT_MILLIS = 10_000L
    }
}
