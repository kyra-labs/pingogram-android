package dev.kyralabs.pingogram.widget

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.ui.ActivityRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * When the widget's chat picker ([WidgetChatPickerContent]) asks for more chats: alone, then with its view model, as
 * TDLib's pages reach it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetChatPickerContentTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(WidgetChatPickerState())
    private var asked = 0
    private val client = FakeTdlibClient(AuthState.Ready)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val picker = WidgetPickerOnTdlib(client, scope, Dispatchers.Main)

    @After
    fun tearDown() = scope.cancel()

    /** The picker of an account with locked chats, which are open. */
    private fun showPicker() {
        val viewModel = picker.viewModel(FakeChatLockRepository(locked = setOf(DIARY, LEDGER), unlocked = true))
        composeRule.setContent {
            val state by viewModel.state.collectAsState()
            PingogramTheme { WidgetChatPickerContent(state, viewModel::onQueryChange, {}, viewModel::onLoadMore) }
        }
    }

    private fun await(text: String) =
        composeRule.waitUntil("\"$text\"", TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }

    private fun askedWith(state: WidgetChatPickerState): Int {
        this.state = state
        composeRule.waitForIdle()
        return asked
    }

    @Test
    fun `asks for the first page, and for the next after each page that shows no chat, but not in a search`() {
        composeRule.setContent {
            PingogramTheme { WidgetChatPickerContent(state, {}, {}, onLoadMore = { asked++ }) }
        }

        assertEquals(1, askedWith(WidgetChatPickerState()))
        assertEquals(2, askedWith(WidgetChatPickerState(load = OfferedChats.Load(pages = 1))))
        assertEquals(3, askedWith(WidgetChatPickerState(load = OfferedChats.Load(pages = 2))))
        assertEquals(3, askedWith(WidgetChatPickerState(load = OfferedChats.Load(isSearch = true))))
    }

    @Test
    fun `goes past pages of locked and secret chats, which stay out while the locked chats are open`() {
        val pages =
            ArrayDeque<suspend () -> Unit>(
                listOf(
                    { picker.announce(DIARY, "Diary", TdApi.ChatTypePrivate(DIARY)) },
                    { picker.announce(-300, "Secrets", TdApi.ChatTypeSecret(1, 9)) },
                    { picker.announce(-200, "Trip") },
                    { picker.announce(LEDGER, "Ledger", TdApi.ChatTypePrivate(LEDGER)) },
                    { picker.announce(-100, "Book club") },
                ),
            )
        client.on(TdApi.LoadChats::class) {
            val page = pages.removeFirstOrNull()
            page?.invoke()
            if (page == null) TdResult.Failure(TdError(404, "Not Found")) else TdResult.Success(TdApi.Ok())
        }

        showPicker()

        await("Trip")
        await("Book club")
        listOf("Diary", "Secrets", "Ledger").forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun `a page that fails says why, and is not asked for over and over`() {
        client.on(TdApi.LoadChats::class, TdResult.Failure(TdError(500, "Network is unreachable")))

        showPicker()
        await("No connection. Check your internet connection and try again.")
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.waitForIdle()

        assertEquals(1, client.sentOf<TdApi.LoadChats>().size)
    }

    private companion object {
        const val DIARY = 7L
        const val LEDGER = 8L
        const val TIMEOUT_MILLIS = 10_000L
        const val FRAMES = 60
    }
}
