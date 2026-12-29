package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import dev.kyralabs.pingogram.core.common.result.Outcome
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
import org.robolectric.annotation.Config

/**
 * The conversation and its view model, with a history that answers every page at once and keeps 300 messages, as the
 * repository does: pages follow one another as the list lays them out, so the messages on screen stay loaded and where
 * they are, and a page that brings nothing new leads to the next one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatPagesOnScreenTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private var loadId = 0L

    /** The chat's newest message. */
    private var newestId = NEWEST

    /** Pages still to come that hold only messages loaded before. */
    private var emptyPages = 0

    /** What each newer page waits for, in turn; the others are answered at once. */
    private val held = ArrayDeque<CompletableDeferred<Unit>>()

    private val loaded get() = messages.histories.value.getValue(PRIVATE_CHAT)

    private val loadedIds get() = loaded.messages.last().id..loaded.messages.first().id

    @Test
    fun `older pages answered at once keep the message jumped to where it is`() {
        jumpTo(FAR_BACK, from = open())

        assertCentred(FAR_BACK)
        assertLoadedBeyond(FAR_BACK)
    }

    @Test
    fun `newer pages answered at once keep the message opened at where it is`() {
        // The page around it reaches the start: only newer ones load.
        open(at = NEAR_START)

        assertCentred(NEAR_START)
        assertTrue("Loaded: $loadedIds", loadedIds.last > NEAR_START + PAGE)
    }

    @Test
    fun `newer pages load after a jump from the newest message, near which the list was already`() {
        jumpTo(NEAR_START, from = open())

        assertCentred(NEAR_START)
        assertTrue("Loaded: $loadedIds", loadedIds.last > NEAR_START + PAGE)
    }

    @Test
    fun `pages with nothing new lead to the next ones, at both ends`() {
        val viewModel = open()
        emptyPages = EMPTY_PAGES

        jumpTo(FAR_BACK, from = viewModel)

        assertCentred(FAR_BACK)
        assertLoadedBeyond(FAR_BACK)
    }

    @Test
    fun `messages that went from memory load again without moving, also from deep in a long history`() {
        open(at = FAR_BACK)
        // The user paged through a long history: the message on screen is far from both ends of it.
        composeRule.runOnIdle { put(FAR_BACK - 25..FAR_BACK + MOST_LOADED - 26, loaded.windowId) }
        settle()
        scrollBy(SCROLLED)
        val before = boundsOf(FAR_BACK)

        composeRule.runOnIdle { messages.setHistory(PRIVATE_CHAT, history(reachedStart = false)) }
        settle()

        assertEquals(before, boundsOf(FAR_BACK))
        assertTrue("Loaded: $loadedIds", FAR_BACK in loadedIds && loadedIds.last < FAR_BACK + MOST_LOADED - 26)
    }

    @Test
    fun `a newer page comes in below its indicator's place, the last thing on screen`() = assertComesInBelow()

    @Test
    fun `a newer page comes in below also when the next one is asked for at once`() =
        assertComesInBelow(next = CompletableDeferred())

    /** The list is at its end, with the indicator, as the page comes; the page after it waits for [next]. */
    private fun assertComesInBelow(next: CompletableDeferred<Unit>? = null) {
        val page = CompletableDeferred<Unit>()
        held += listOfNotNull(page, next)
        open(at = NEAR_START)
        val newest = loadedIds.last
        scrollBy(-PAGE_DOWN * PAGE)
        val before = boundsOf(newest)

        page.complete(Unit)
        settle()

        assertEquals(before, boundsOf(newest))
        assertTrue("Loaded: $loadedIds", loadedIds.last > newest)
        composeRule.onNodeWithText("Message ${newest + 1}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `messages missed after the newest one load below it, which stays where it is`() {
        open()
        val before = boundsOf(NEWEST)

        missMessages()

        assertEquals(before, boundsOf(NEWEST))
        assertTrue("Loaded: $loadedIds", loadedIds.last > NEWEST)
    }

    @Test
    fun `scrolled up a little, messages missed after the newest one do not move the list either`() {
        open()
        scrollBy(SCROLLED)
        val before = boundsOf(NEWEST - 1)

        missMessages()

        assertEquals(before, boundsOf(NEWEST - 1))
        assertTrue("Loaded: $loadedIds", loadedIds.last > NEWEST)
    }

    @Test
    fun `scrolling down leads through the missed messages to the newest one`() {
        open()
        missMessages()

        repeat(MISSED / 2) { scrollBy(-PAGE_DOWN) }

        assertEquals(newestId, loadedIds.last)
        assertEquals(loaded.messages.size, (loadedIds.last - loadedIds.first + 1).toInt())
        composeRule.onNodeWithText("Message $newestId", useUnmergedTree = true).assertIsDisplayed()
    }

    /** The chat got messages that TDLib does not catch up on: it only says that the loaded ones are not the newest. */
    private fun missMessages() {
        composeRule.runOnIdle {
            newestId = NEWEST + MISSED
            messages.setHistory(PRIVATE_CHAT, loaded.copy(reachedEnd = false))
        }
        settle()
    }

    /** Opens the chat at message [at], or at its newest one. */
    private fun open(at: Long? = null): ChatViewModel {
        chats.setChats(chat())
        messages.onLoadNewest = { put(newestId - PAGE + 1..newestId, windowId = loadId + 1) }
        messages.onLoadAround = { _, id -> put(id - PAGE / 2..id + PAGE / 2, windowId = loadId + 1) }
        messages.onLoadOlder = {
            val ids = loadedIds
            val first = if (emptyPages-- > 0) ids.first else ids.first - PAGE
            put(first..minOf(ids.last, first + MOST_LOADED - 1), loaded.windowId)
        }
        messages.onLoadNewer = {
            held.removeFirstOrNull()?.await()
            val ids = loadedIds
            val last = if (emptyPages-- > 0) ids.last else ids.last + PAGE
            put(maxOf(ids.first, last - MOST_LOADED + 1)..last, loaded.windowId)
        }
        val viewModel = with(testScope) { viewModel(messageId = at).also { send(it, ChatEvent.Started) } }
        composeRule.setContent {
            val state by viewModel.uiState.collectAsState()
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state = state, onEvent = viewModel::onEvent, onBack = {})
            }
        }
        settle()
        return viewModel
    }

    /** Ends a load with messages [ids], as far as the chat has them. */
    private fun put(
        ids: LongRange,
        windowId: Long,
    ): Outcome<Unit> {
        val run = ids.first.coerceAtLeast(1)..ids.last.coerceAtMost(newestId)
        val bubbles = run.map { message(it) }.toTypedArray()
        val history = history(*bubbles, reachedStart = run.first == 1L, reachedEnd = run.last == newestId)
        messages.setHistory(PRIVATE_CHAT, history.copy(windowId = windowId, loadId = ++loadId))
        return Outcome.Success(Unit)
    }

    private fun jumpTo(
        id: Long,
        from: ChatViewModel,
    ) {
        composeRule.runOnIdle { from.onEvent(ChatEvent.OpenReply(id)) }
        settle()
    }

    /** Lets the list and the view model, whose state is made on the test's dispatcher, answer each other to the end. */
    private fun settle() {
        do {
            val before = loadId
            testScope.runCurrent()
            composeRule.waitForIdle()
            testScope.runCurrent()
            composeRule.waitForIdle()
        } while (loadId != before)
    }

    /** Scrolls the list by [pixels] towards the older messages, so no entry starts at the edge of the screen. */
    private fun scrollBy(pixels: Float) {
        val list = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
        settle()
    }

    private fun boundsOf(id: Long) = composeRule.onNodeWithText("Message $id", useUnmergedTree = true).getBoundsInRoot()

    /** The list shows message [id] about where a jump puts it: the middle of the screen. */
    private fun assertCentred(id: Long) {
        val bounds = boundsOf(id)
        val middle = composeRule.onRoot().getBoundsInRoot().let { (it.top + it.bottom) / 2 }
        assertTrue("Message $id is at $bounds", bounds.top > middle / 2 && bounds.bottom < middle * 1.5f)
    }

    /** Pages have loaded on both sides of message [id], past the one it came with. */
    private fun assertLoadedBeyond(id: Long) =
        assertTrue("Loaded: $loadedIds", loadedIds.first < id - PAGE && loadedIds.last > id + PAGE)

    private companion object {
        const val NEWEST = 2_000L
        const val FAR_BACK = 1_000L
        const val NEAR_START = 10L
        const val PAGE = 50
        const val MOST_LOADED = 300
        const val EMPTY_PAGES = 6
        const val SCROLLED = 37f
        const val MISSED = 120
        const val PAGE_DOWN = 600f
    }
}
