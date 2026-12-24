package dev.kyralabs.pingogram.ui

import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.coroutines.CompletableDeferred
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * A chat tapped in the list on a phone whose messages are not ready in time (`docs/PERFORMANCE.md` §3): the
 * conversation slides in over the list without them, and they show once it is in, composing in none of its frames.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class LateMessagesTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    /** Until it is completed, TDLib answers no history. */
    private val held = CompletableDeferred<Unit>()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { tdlib ->
            ChatsScript.install(tdlib)
            tdlib.on(TdApi.GetChatHistory::class) { request ->
                held.await()
                val messages = if (request.fromMessageId == 0L) listOf(MESSAGE) else emptyList()
                TdResult.Success(TdApi.Messages(messages.size, messages.toTypedArray()))
            }
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `messages that come while the conversation slides in over the list show once it is in`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(uiState = MainActivityUiState.SignedIn, navController = rememberNavController())
            }
        }
        val row = hasContentDescription(ChatsScript.ADA_TITLE, substring = true) and hasClickAction()
        val composer = hasSetTextAction()
        val message = hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.ADA), substring = true)
        await("the chat list") { exists(row) }
        assertFalse(exists(composer))

        composeRule.mainClock.autoAdvance = false
        composeRule.onNode(row).performClick()
        var frames = 0
        while (!exists(composer) && frames++ < MAX_FRAMES) frame()
        assertTrue("the conversation did not open", exists(composer))
        held.complete(Unit)
        repeat(FRAMES_OF_THE_SLIDE) { frame() }
        val duringSlide = exists(message)
        composeRule.mainClock.autoAdvance = true
        await("the messages") { exists(message) }

        assertFalse("the messages composed in the middle of the slide", duringSlide)
    }

    /** The next frame, after time for what the background dispatchers do to reach the main thread. */
    private fun frame() {
        Thread.sleep(BACKGROUND_MILLIS)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MILLIS))
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun exists(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** The screens' state comes from a background dispatcher. */
    private fun await(
        what: String,
        condition: () -> Boolean,
    ) = composeRule.waitUntil(what, TIMEOUT_MILLIS) {
        composeRule.waitForIdle()
        condition()
    }

    private companion object {
        val MESSAGE: TdApi.Message = ChatsScript.olderMessageOf(ChatsScript.ADA)
        const val TIMEOUT_MILLIS = 10_000L
        const val FRAME_MILLIS = 16L
        const val BACKGROUND_MILLIS = 20L

        /** Well within the way in, whose spring takes more than twice as many. */
        const val FRAMES_OF_THE_SLIDE = 10

        /** Longer than a tap waits for the messages (`CHAT_PREFETCH_TIMEOUT`). */
        const val MAX_FRAMES = 100
    }
}
