package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * A load that replaces the messages on screen, on the real list and view model: its messages reach the history before
 * the load has returned, which is when the conversation learns where its list goes. The frames drawn between the two
 * show what was there before, and only what the list shows at its new place counts as read.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MessagesBeforePlaceTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private lateinit var listState: LazyListState
    private var loadId = 0L

    /** What the messages of the next load wait for, and what its return waits for once they have come. */
    private val messagesCome = CompletableDeferred<Unit>()
    private val loadReturns = CompletableDeferred<Unit>()

    /** Whether the next load is the one that waits; the others are done at once. */
    private var waits = false

    @Test
    fun `opening at the unread divider`() {
        openSlowly(unread = UNREAD)

        assertPlacedAtOnce(shows = FIRST_UNREAD)
        composeRule.onNodeWithText("unread messages", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `opening where the user left the chat`() {
        chatPlaces.place(PRIVATE_CHAT, null, SavedStateHandle()).rested(ListPlace(FAR_BACK))
        openSlowly()

        assertPlacedAtOnce(shows = FAR_BACK)
    }

    @Test
    fun `a jump to a message far back`() {
        val viewModel = open()

        waits = true
        composeRule.runOnIdle { viewModel.onEvent(ChatEvent.OpenReply(FAR_BACK)) }

        assertPlacedAtOnce(shows = FAR_BACK)
    }

    @Test
    fun `the button to the newest message`() {
        val viewModel = open(at = FAR_BACK)

        waits = true
        composeRule.runOnIdle { viewModel.onEvent(ChatEvent.ShowNewest) }

        assertPlacedAtOnce(shows = NEWEST)
    }

    /** The load's messages come and frames are drawn, then it returns: the list goes to [shows], in one step. */
    private fun assertPlacedAtOnce(shows: Long) {
        settle()
        val before = onScreen()
        val viewedBefore = viewed
        messagesCome.complete(Unit)
        settle()

        assertEquals("Before its place is known", before, onScreen())
        assertEquals("Read before its place is known", viewedBefore, viewed)
        loadReturns.complete(Unit)
        settle()

        assertTrue("On screen: ${onScreen()}", shows in onScreen())
        assertEquals("Read", onScreen(), viewed - viewedBefore)
    }

    /** Opens the chat while the server takes its time: the newest messages show by now. */
    private fun openSlowly(unread: Int = 0) {
        waits = true
        messages.onDevice = run(NEWEST - ON_DEVICE + 1..NEWEST)
        open(unread = unread)
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        settle()
        assertTrue("On screen: ${onScreen()}", NEWEST in onScreen())
        assertEquals(emptySet<Long>(), viewed)
    }

    /** Opens the chat at message [at], else at the first of [unread] messages or the newest one. */
    private fun open(
        at: Long? = null,
        unread: Int = 0,
    ): ChatViewModel {
        val read = chat(unreadCount = unread, lastReadInboxMessageId = NEWEST - unread)
        chats.setChats(read.copy(lastMessage = message(NEWEST)))
        messages.onLoadNewest = { replace(NEWEST - PAGE + 1..NEWEST) }
        messages.onLoadAround = { _, id -> replace(id - PAGE / 2..id + PAGE / 2) }
        messages.onLoadOlder = { extend { ids -> ids.first - PAGE..ids.last } }
        messages.onLoadNewer = { extend { ids -> ids.first..ids.last + PAGE } }
        val viewModel = with(testScope) { viewModel(messageId = at).also { send(it, ChatEvent.Started) } }
        composeRule.setContent {
            val state by viewModel.uiState.collectAsState()
            PingogramTheme(dynamicColor = false) {
                ChatScreen(
                    state = state,
                    onEvent = viewModel::onEvent,
                    onBack = {},
                    listState = rememberScrollingListState().also { listState = it },
                )
            }
        }
        settle()
        return viewModel
    }

    /** A load that puts messages [ids] in place of those loaded. */
    private suspend fun replace(ids: LongRange): Outcome<Unit> {
        val isHeld = waits
        waits = false
        if (isHeld) messagesCome.await()
        messages.replaceHistory(PRIVATE_CHAT, run(ids))
        if (isHeld) loadReturns.await()
        return Outcome.Success(Unit)
    }

    /** A page before or after the loaded messages. */
    private fun extend(ids: (LongRange) -> LongRange): Outcome<Unit> {
        val loaded =
            messages.histories.value
                .getValue(PRIVATE_CHAT)
                .messages
        messages.setHistory(PRIVATE_CHAT, run(ids(loaded.last().id..loaded.first().id)))
        return Outcome.Success(Unit)
    }

    /** Messages [ids], as far as the chat has them, as a new load leaves them. */
    private fun run(ids: LongRange): ChatHistory {
        val run = ids.first.coerceAtLeast(1)..ids.last.coerceAtMost(NEWEST)
        val bubbles = run.map { message(it) }.toTypedArray()
        return history(*bubbles, reachedStart = run.first == 1L, reachedEnd = run.last == NEWEST)
            .copy(loadId = ++loadId)
    }

    private fun settle() =
        repeat(SETTLES) {
            testScope.runCurrent()
            composeRule.waitForIdle()
        }

    /** The messages the list shows, wholly or in part. */
    private fun onScreen(): Set<Long> =
        composeRule.runOnIdle {
            listState.layoutInfo.visibleItemsInfo.mapNotNullTo(mutableSetOf()) { it.key as? Long }
        }

    private val viewed get() = chats.viewed.flatten().toSet()

    private companion object {
        const val NEWEST = 300L
        const val FAR_BACK = 100L
        const val UNREAD = 201
        const val FIRST_UNREAD = 100L
        const val PAGE = 50
        const val ON_DEVICE = 20
        const val SETTLES = 4
    }
}
