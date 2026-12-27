package dev.kyralabs.pingogram.feature.chat.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/**
 * A chat with many unread messages whose place the server is slow to bring ([OpeningPreview]), on the real list, view
 * model and history: the newest messages on the device show meanwhile, the answer takes an untouched list to the
 * unread divider, and nothing counts as read before.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatOpeningPreviewTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private val client = FakeTdlibClient()

    /** What each request that reached the server waits for, in turn. */
    private val asked = mutableListOf<CompletableDeferred<TdError?>>()

    /** The server answers every further request at once. */
    private var isFast = false

    /** The messages on the device, the newest ones of the chat. */
    private var onDevice = NEWEST - 11..NEWEST

    private var onServer = 1..NEWEST

    /** The size of the phone's window, or of the whole screen. */
    private var window by mutableStateOf(DpSize.Unspecified)

    private lateinit var listState: LazyListState

    private fun page(
        ids: LongRange,
        request: TdApi.GetChatHistory,
    ): TdResult<TdApi.Messages> {
        val from = if (request.fromMessageId == 0L) NEWEST + 1 else request.fromMessageId
        val newest = minOf(ids.last, from - 1 - request.offset)
        // As TDLib does: nothing for a place before those it has.
        val found = if (from < ids.first) emptyList() else (newest downTo ids.first).take(request.limit)
        return TdResult.Success(TdApiFixtures.messages(*found.map(::tdMessage).toTypedArray()))
    }

    private fun tdMessage(id: Long) =
        TdApiFixtures
            .message(
                id = id,
                chatId = PRIVATE_CHAT,
                content = TdApiFixtures.messageText(if (id == TALL) TALL_TEXT else "Message $id"),
                containsUnreadMention = id == NEWEST - 1,
            ).apply { if (id == NEWEST - 2) unreadReactions = arrayOf(TdApi.UnreadReaction()) }

    private fun open(
        at: Long? = null,
        unread: Int = UNREAD,
    ): ChatViewModel {
        val read = chat(unreadCount = unread, lastReadInboxMessageId = NEWEST - unread)
        chats.setChats(read.copy(lastMessage = ChatFixtures.message(NEWEST)))
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = PRIVATE_CHAT, lastMessage = tdMessage(NEWEST)))
        }
        client.on(TdApi.GetChatHistory::class) { request ->
            if (request.onlyLocal) return@on page(onDevice, request)
            val error = if (isFast) null else CompletableDeferred<TdError?>().also { asked += it }.await()
            if (error == null) page(onServer, request) else TdResult.Failure(error)
        }
        val repository =
            TdlibMessageRepository(
                client = client,
                scope = testScope.backgroundScope,
                linkPreviews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
            )
        val viewModel =
            with(testScope) {
                viewModel(messageId = at, repository = repository).also { send(it, ChatEvent.Started) }
            }
        composeRule.setContent {
            val state by viewModel.uiState.collectAsState()
            PingogramTheme(dynamicColor = false) {
                Box(Modifier.size(window)) {
                    ChatScreen(
                        state = state,
                        composerText = viewModel.composerText,
                        onEvent = viewModel::onEvent,
                        onBack = {},
                        listState = rememberScrollingListState().also { listState = it },
                    )
                }
            }
        }
        settle()
        return viewModel
    }

    private fun settle() =
        repeat(SETTLES) {
            testScope.testScheduler.runCurrent()
            composeRule.waitForIdle()
        }

    /** On both clocks: the view model's is Android's main thread, the history's and the state's the test's. */
    private fun wait(time: Duration) {
        testScope.testScheduler.advanceTimeBy(time)
        shadowOf(Looper.getMainLooper()).idleFor(time.toJavaDuration())
        settle()
    }

    /** The server answers what it was asked first, with [error] or the messages, and all that follows at once. */
    private fun answer(error: TdError? = null) {
        isFast = error == null
        asked.removeAt(0).complete(error)
        settle()
        wait(1.seconds)
    }

    private fun text(id: Long) = composeRule.onNodeWithText("Message $id", useUnmergedTree = true)

    private val list get() = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG)

    private val divider
        get() = composeRule.onNodeWithText("unread messages", substring = true, useUnmergedTree = true)

    private val viewed get() = chats.viewed.flatten()

    private val ChatViewModel.ids get() = items.flatMap { it.messageIds }

    private val ChatViewModel.dividers get() = items.count { it is ChatItem.UnreadDivider }

    /** The list is where the chat opens, and what it shows there is read, but nothing below it. */
    private fun assertAtDivider() {
        divider.assertIsDisplayed()
        text(FIRST_UNREAD).assertIsDisplayed()
        text(NEWEST).assertDoesNotExist()
        assertTrue("Viewed: $viewed", FIRST_UNREAD in viewed && viewed.max() < onDevice.first)
    }

    /** The list shows the newest messages, without an unread divider that would be at the wrong place. */
    private fun assertAtNewest() {
        text(NEWEST).assertIsDisplayed()
        divider.assertDoesNotExist()
    }

    /**
     * With the newest messages shown, [touch] keeps the list there as the older pages come, which would lead to the
     * divider, and what it shows is read, after [uncover] where the touch covers it.
     */
    private fun assertStaysAfter(
        uncover: () -> Unit = {},
        touch: (ChatViewModel) -> Unit,
    ) {
        val viewModel = open()
        wait(3.seconds)

        touch(viewModel)
        settle()
        val before = text(NEWEST).getBoundsInRoot()
        assertEquals(emptyList<Long>(), viewed)
        answer()

        assertEquals(before, text(NEWEST).getBoundsInRoot())
        uncover()
        assertTrue("Viewed: $viewed", NEWEST in viewed)
        assertTrue("The older pages have loaded", viewModel.ids.min() < onDevice.first)
    }

    @Test
    fun `an untouched list goes to the unread divider as the answer comes, and nothing is read before`() {
        open()
        wait(3.seconds)
        assertAtNewest()
        assertEquals(emptyList<Long>(), viewed)

        answer()

        assertAtDivider()
    }

    @Test
    @Config(qualifiers = ROOM_TO_TURN)
    fun `turned on its side meanwhile, the list still goes to the unread divider`() =
        assertAtDividerAfter(listOf(UPRIGHT, ON_ITS_SIDE))

    @Test
    @Config(qualifiers = ROOM_TO_TURN)
    fun `turned on its side and back too`() = assertAtDividerAfter(listOf(UPRIGHT, ON_ITS_SIDE, UPRIGHT))

    @Test
    @Config(qualifiers = ROOM_TO_TURN)
    fun `opened on its side and turned upright too`() = assertAtDividerAfter(listOf(ON_ITS_SIDE, UPRIGHT))

    /** Opens the chat in the first of [windows] and, with the newest messages shown, turns the phone to the others. */
    private fun assertAtDividerAfter(windows: List<DpSize>) {
        window = windows.first()
        open()
        wait(3.seconds)

        windows.forEach {
            window = it
            settle()
            wait(1.seconds)

            assertAtNewest()
            assertEquals("In $it", emptyList<Long>(), viewed)
        }
        answer()

        assertAtDivider()
    }

    @Test
    @Config(qualifiers = ROOM_TO_TURN)
    fun `a tall post left halfway is at the same lines, the phone turned while its place loads`() {
        val left = ListPlace(TALL, EntryScroll(below = 1_000, height = 2_000))
        chatPlaces.place(PRIVATE_CHAT, null, SavedStateHandle()).rested(left)
        window = UPRIGHT
        open(unread = 0)
        wait(3.seconds)

        window = ON_ITS_SIDE
        settle()
        wait(1.seconds)
        assertAtNewest()
        assertEquals(emptyList<Long>(), viewed)
        assertEquals(left, chatPlaces.place(PRIVATE_CHAT, null, SavedStateHandle()).left)
        answer()

        assertEquals("On its side", 0.5f, partOfTallBelow(), PART_ROUNDING)
        assertTrue("Viewed: $viewed", viewed.max() == TALL)

        window = UPRIGHT
        settle()
        assertEquals("Upright again", 0.5f, partOfTallBelow(), PART_ROUNDING)
    }

    /** The part of the tall post that is below the bottom of the list, whose newest message on screen it is. */
    private fun partOfTallBelow(): Float {
        val newest = listState.layoutInfo.visibleItemsInfo.first()
        assertTrue("$newest", listState.firstVisibleItemIndex == newest.index && newest.size > LOWEST_TALL)
        return listState.firstVisibleItemScrollOffset / newest.size.toFloat()
    }

    @Test
    @Config(qualifiers = ROOM_TO_TURN)
    fun `turned in the frame that brings the answer too`() {
        window = UPRIGHT
        open()
        wait(3.seconds)

        composeRule.mainClock.autoAdvance = false
        window = ON_ITS_SIDE
        isFast = true
        asked.removeAt(0).complete(null)
        testScope.testScheduler.runCurrent()
        assertEquals(emptyList<Long>(), viewed)
        composeRule.mainClock.autoAdvance = true
        settle()
        wait(1.seconds)

        assertAtDivider()
    }

    @Test
    fun `a new message, which the list follows by itself, does not keep it there`() {
        open()
        wait(3.seconds)

        testScope.launch { client.emit(TdApi.UpdateNewMessage(tdMessage(NEWEST + 1))) }
        settle()
        text(NEWEST + 1).assertIsDisplayed()
        assertEquals(emptyList<Long>(), viewed)
        answer()

        assertAtDivider()
    }

    @Test
    fun `a tap on the list keeps it`() = assertStaysAfter { list.performTouchInput { click(center) } }

    @Test
    fun `a long press keeps the list, which reads nothing under the menu it opens`() =
        assertStaysAfter(uncover = ::closeMenu) { text(NEWEST - 2).performTouchInput { longClick() } }

    private fun closeMenu() {
        assertEquals(emptyList<Long>(), viewed)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    @Test
    fun `scrolling keeps the list`() =
        assertStaysAfter { list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, SCROLLED) } }

    @Test
    fun `writing keeps the list`() =
        assertStaysAfter { composeRule.onNode(hasSetTextAction()).performTextInput("On my way") }

    @Test
    fun `the message field getting the focus keeps the list`() =
        assertStaysAfter { it.onEvent(ChatEvent.ComposerFocusChanged(isFocused = true)) }

    @Test
    fun `TalkBack's focus on a message keeps the list`() =
        assertStaysAfter {
            focus(composeRule.onNode(hasContentDescription("Message ${NEWEST - 1}", substring = true)))
        }

    @Test
    fun `TalkBack's focus outside the list does not keep it`() {
        open()
        wait(3.seconds)

        focus(composeRule.onNode(hasSetTextAction()))
        answer()

        assertAtDivider()
    }

    @Test
    fun `a jump to a message shown meanwhile keeps the list there, and nothing is read before the answer`() {
        val viewModel = open()
        wait(3.seconds)

        composeRule.runOnIdle { viewModel.onEvent(ChatEvent.OpenReply(NEWEST - 5)) }
        settle()
        assertTrue(viewModel.content.isLoadingOlder)
        assertEquals(emptyList<Long>(), viewed)
        val before = text(NEWEST - 5).getBoundsInRoot()
        answer()

        assertEquals(before, text(NEWEST - 5).getBoundsInRoot())
        divider.assertDoesNotExist()
        assertTrue("Viewed: $viewed", NEWEST - 5 in viewed)
    }

    /** What TalkBack does as the user swipes to an element. */
    private fun focus(node: SemanticsNodeInteraction) {
        val manager = composeRule.activity.getSystemService(AccessibilityManager::class.java)
        // Compose reports the focus only with a service running.
        shadowOf(manager).setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        val semantics = node.fetchSemanticsNode()
        val provider = (semantics.root as ViewRootForTest).view.accessibilityNodeProvider
        val action = AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS
        assertTrue(composeRule.runOnUiThread { provider.performAction(semantics.id, action, null) })
    }

    @Test
    fun `scrolling up from the messages that stayed leads to the divider, without a gap`() {
        val viewModel = open()
        wait(3.seconds)
        list.performTouchInput { click(center) }
        answer()

        var scrolls = 0
        while (viewModel.dividers == 0 && scrolls++ < MOST_SCROLLS) {
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, PAGE_UP) }
            wait(100.milliseconds)
        }

        assertEquals(1, viewModel.dividers)
        assertEquals((viewModel.ids.min()..viewModel.ids.max()).toList(), viewModel.ids.sorted())
        assertTrue("Down to ${viewModel.ids.min()}", viewModel.ids.min() < FIRST_UNREAD)
    }

    @Test
    fun `a failed request leaves the newest messages, and Try again leads to the divider`() {
        val viewModel = open()
        wait(3.seconds)
        answer(TdError(500, "No connection"))
        assertAtNewest()
        assertTrue(viewModel.content.olderError != null)

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.chat_retry)).performClick()
        settle()
        assertTrue(viewModel.content.isLoadingOlder)
        assertEquals(1, asked.size)
        assertEquals(emptyList<Long>(), viewed)
        answer()

        assertAtDivider()
    }

    @Test
    fun `a chat cleared meanwhile says that it is empty`() {
        val viewModel = open()
        wait(3.seconds)

        val all = onDevice.toList().toLongArray()
        onDevice = LongRange.EMPTY
        onServer = LongRange.EMPTY
        testScope.launch { client.emit(TdApi.UpdateDeleteMessages(PRIVATE_CHAT, all, true, false)) }
        settle()
        answer()

        assertEquals(ChatContent.Empty, viewModel.state.content)
    }

    @Test
    fun `Try again on a list the user touched loads on from there`() {
        val viewModel = open()
        wait(3.seconds)
        list.performTouchInput { click(center) }
        answer(TdError(500, "No connection"))
        assertEquals(emptyList<Long>(), viewed)
        val before = text(NEWEST).getBoundsInRoot()

        composeRule.runOnIdle { viewModel.onEvent(ChatEvent.Retry) }
        settle()
        answer()

        assertEquals(before, text(NEWEST).getBoundsInRoot())
        assertTrue(NEWEST in viewed)
        assertEquals((viewModel.ids.min()..viewModel.ids.max()).toList(), viewModel.ids.sorted())
        assertTrue(viewModel.ids.min() < onDevice.first)
    }

    @Test
    fun `where the user left the chat stays as it was while the newest messages stand in`() {
        val left = ListPlace(LEFT_AT)
        chatPlaces.place(PRIVATE_CHAT, null, SavedStateHandle()).rested(left)
        open(unread = 0)
        wait(3.seconds)
        assertAtNewest()

        assertEquals(left, chatPlaces.place(PRIVATE_CHAT, null, SavedStateHandle()).left)
        answer()

        text(LEFT_AT).assertIsDisplayed()
        text(NEWEST).assertDoesNotExist()
    }

    @Test
    fun `a message the user looks for shows no other messages meanwhile`() {
        val viewModel = open(at = LEFT_AT)

        wait(3.seconds)

        assertEquals(ChatContent.Loading, viewModel.state.content)
    }

    @Test
    fun `with nothing on the device the chat goes on loading`() {
        onDevice = LongRange.EMPTY
        val viewModel = open()

        wait(3.seconds)

        assertEquals(ChatContent.Loading, viewModel.state.content)
        answer()
        assertFalse(viewModel.content.isPreview)
    }

    private companion object {
        /** Room for the phone's window upright and on its side. */
        const val ROOM_TO_TURN = "w914dp-h914dp-xxhdpi"
        val UPRIGHT = DpSize(411.dp, 914.dp)
        val ON_ITS_SIDE = DpSize(914.dp, 411.dp)

        const val NEWEST = 500L
        const val UNREAD = 200
        const val FIRST_UNREAD = NEWEST - UNREAD + 1
        const val LEFT_AT = 150L

        /** A post higher than the window either way. */
        const val TALL = 160L
        val TALL_TEXT = (1..900).joinToString(" ") { "word$it" }
        const val LOWEST_TALL = 1_500
        const val PART_ROUNDING = 0.01f
        const val SCROLLED = 60f
        const val PAGE_UP = 900f
        const val MOST_SCROLLS = 100
        const val SETTLES = 4
    }
}
