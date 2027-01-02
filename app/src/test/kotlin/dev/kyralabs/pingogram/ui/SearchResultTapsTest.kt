package dev.kyralabs.pingogram.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.ui.ChatsScript.page
import kotlinx.coroutines.CompletableDeferred
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * Fast taps through what the search in a conversation found (`REQUIREMENTS.md` §5.9), from the button to TDLib's
 * requests: the counter follows each tap, and only the messages tapped first and last are asked for.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SearchResultTapsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    /** Ada's messages, newest first: every [RESULTS_APART]th one is found, too far apart to share a page. */
    private val history =
        (NEWEST downTo NEWEST - RESULTS * RESULTS_APART).map { id ->
            TdApiFixtures.message(id = id, chatId = ChatsScript.ADA, content = TdApiFixtures.messageText(textOf(id)))
        }

    private val found = (0L until RESULTS).map { NEWEST - it * RESULTS_APART }

    /** Until it is completed, no page around a found message is answered. */
    private val held = CompletableDeferred<Unit>()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { tdlib ->
            ChatsScript.install(tdlib)
            tdlib.on(TdApi.GetChatHistory::class) { request ->
                if (request.fromMessageId in found) held.await()
                val page = history.page(request.fromMessageId, request.offset, request.limit)
                TdResult.Success(TdApi.Messages(page.size, page.toTypedArray()))
            }
            tdlib.on(TdApi.SearchChatMessages::class) { request ->
                val messages = if (request.query == QUERY) history.filter { it.id in found } else emptyList()
                TdResult.Success(TdApi.FoundChatMessages(messages.size, messages.toTypedArray(), 0))
            }
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `five fast taps on Older result ask for the first and the last, and show the last`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(uiState = MainActivityUiState.SignedIn, navController = rememberNavController())
            }
        }
        tap(hasContentDescription(ChatsScript.ADA_TITLE, substring = true) and hasClickAction())
        tap(hasContentDescription(string(ChatR.string.chat_more_options)))
        tap(hasText(string(ChatR.string.search_open)))
        await("the search field") { exists(hasSetTextAction()) }
        composeRule.onNode(hasSetTextAction()).performTextInput(QUERY)
        await("the newest result") { exists(hasText(position(1))) }

        val older = hasContentDescription(string(ChatR.string.search_older)) and isEnabled()
        tap(older)
        // Its load may start late on a busy machine, and one that has not started is dropped for the next tap's.
        await("the request for the first result") { asked().isNotEmpty() }
        repeat(TAPS - 1) { tap(older) }

        // While the first one loads.
        assertTrue(exists(hasText(position(TAPS + 1))))
        held.complete(Unit)
        await("the last result") { exists(hasContentDescription(textOf(found[TAPS]), substring = true)) }
        assertEquals(listOf(found[1], found[TAPS]), asked())
    }

    /** The found messages asked for so far, in order. */
    private fun asked(): List<Long> =
        tdlib
            .sentOf<TdApi.GetChatHistory>()
            .map { it.fromMessageId }
            .filter { it in found }
            .distinct()

    private fun tap(matcher: SemanticsMatcher) {
        await("a node to tap: ${matcher.description}") { exists(matcher) }
        composeRule.onNode(matcher).performClick()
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

    private fun textOf(id: Long) = "Note $id on the engine"

    private fun position(result: Int): String =
        RuntimeEnvironment.getApplication().getString(ChatR.string.search_position, result, found.size)

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val QUERY = "engine"
        const val NEWEST = 101_003L
        const val RESULTS = 8L
        const val RESULTS_APART = 100L
        const val TAPS = 5
        const val TIMEOUT_MILLIS = 10_000L
    }
}
