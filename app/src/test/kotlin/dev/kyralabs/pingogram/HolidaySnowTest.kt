package dev.kyralabs.pingogram

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.PasscodeType
import dev.kyralabs.pingogram.core.domain.repository.PasscodeRepository
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.processLifecycleOf
import dev.kyralabs.pingogram.core.ui.time.AndroidTimePatterns
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.di.TimeModule
import dev.kyralabs.pingogram.feature.chats.ui.snow.HolidaySnowOpenings
import dev.kyralabs.pingogram.ui.ChatsScript
import dev.kyralabs.pingogram.ui.NotificationsAllowed
import dev.kyralabs.pingogram.ui.StoppedWallClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import dev.kyralabs.pingogram.feature.settings.R as SettingsR

/**
 * The holidays' snow in the whole app, on 25 December (`REQUIREMENTS.md` FR-X31): it falls once each time
 * [MainActivity] is opened, by the process's real lifecycle, once the chats show. How it falls and what ends it is
 * tested in `feature:chats`.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, TimeModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class HolidaySnowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val notificationsAllowed = NotificationsAllowed()

    @get:Rule(order = 2)
    val composeRule = createEmptyComposeRule()

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also { ChatsScript.install(it) }

    @BindValue
    @JvmField
    val wallClock: WallClock = StoppedWallClock(Instant.parse("2026-12-25T09:00:00Z"))

    @BindValue
    @JvmField
    val timePatterns: TimePatterns = AndroidTimePatterns(RuntimeEnvironment.getApplication())

    /** The app's own, but on a process lifecycle this test's activities report to. */
    @BindValue
    @JvmField
    val openings = HolidaySnowOpenings(processLifecycleOf(RuntimeEnvironment.getApplication()))

    @Inject
    lateinit var passcodes: PasscodeRepository

    private val main = CoroutineScope(Dispatchers.Main.immediate)

    /** Whether the app's opening had its snow, each time that changed: true as it starts to fall. */
    private val spent = mutableListOf<Boolean>()
    private val falls get() = spent.count { it }

    @Before
    fun setUp() {
        hiltRule.inject()
        main.launch { openings.isSpent.collect(spent::add) }
    }

    @After
    fun tearDown() = main.cancel()

    @Test
    fun `it falls once in each opening, not for a rotation, another tab or a chat and back`() =
        open { app ->
            awaitFall(1)

            app.recreate()
            await(chat)
            composeRule.onNode(tab(R.string.nav_settings)).performClick()
            idle(SETTLE_MILLIS)
            composeRule.onNode(tab(R.string.nav_chats)).performClick()
            await(chat)
            composeRule.onNode(chat).performClick()
            await(message)
            back(app)
            idle(SETTLE_MILLIS)
            assertEquals("in one opening", listOf(false, true), spent)

            for ((index, away) in listOf(1_000L, 60_000L).withIndex()) {
                app.moveToState(Lifecycle.State.CREATED)
                idle(away)
                app.moveToState(Lifecycle.State.RESUMED)
                awaitFall(index + 2)
            }
        }

    @Test
    fun `behind the passcode lock it waits until the app is unlocked`() {
        runBlocking { passcodes.setPasscode("2580", PasscodeType.Pin) }
        open {
            await(hasText(string(SettingsR.string.lock_title)))
            idle(SETTLE_MILLIS)
            assertEquals("locked", 0, falls)

            "2580".forEach { composeRule.onNode(hasText(it.toString())).performClick() }
            composeRule.onNodeWithContentDescription(string(SettingsR.string.lock_unlock)).performClick()
            awaitFall(1)
        }
    }

    @Test
    fun `opened from a notification, it waits until its chat is closed`() {
        val application = RuntimeEnvironment.getApplication()
        open(checkNotNull(NotificationIntents.openChat(application, chatId = ChatsScript.ADA))) { app ->
            await(message)
            idle(SETTLE_MILLIS)
            assertEquals("in the chat", 0, falls)

            back(app)
            awaitFall(1)
        }
    }

    @Test
    fun `the benchmarks' extra holds nothing back in this build`() =
        open(launcherIntent().putExtra(BenchmarkOverrides.NO_HOLIDAY_SNOW, true)) { awaitFall(1) }

    private fun launcherIntent() = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java)

    private fun open(
        intent: Intent = launcherIntent(),
        test: (ActivityScenario<MainActivity>) -> Unit,
    ) = ActivityScenario.launch<MainActivity>(intent).use(test)

    private fun back(app: ActivityScenario<MainActivity>) {
        app.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        await(chat)
    }

    /** The snow starts to fall for the [count]th time. */
    private fun awaitFall(count: Int) {
        composeRule.waitUntil("snow, time $count", TIMEOUT_MILLIS) {
            // Robolectric's main thread does what it was sent only when asked.
            composeRule.waitForIdle()
            falls >= count
        }
        assertEquals(count, falls)
    }

    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun idle(millis: Long) {
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeRule.waitForIdle()
    }

    private fun tab(label: Int) = (hasText(string(label)) or hasContentDescription(string(label))) and isSelectable()

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val SETTLE_MILLIS = 2_000L

        /** Ada's row in the list, and a message only her conversation shows. */
        val chat = hasContentDescription(ChatsScript.ADA_TITLE, substring = true) and hasClickAction()
        val message = hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.ADA), substring = true)
    }
}
