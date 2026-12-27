package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.drinkless.tdlib.TdApi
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
 * A jump that waits for its messages, then one to a loaded message, on the real list, view model and history: the
 * answer to the first one, which nobody waits for any more, leaves the list where it is and counts nothing as read.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatCancelledJumpTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private val client = FakeTdlibClient()
    private lateinit var listState: LazyListState

    /** What TDLib's answers wait for; null while they come at once. */
    private var slow: CompletableDeferred<Unit>? = null

    @Test
    fun `a jump to a message far back`() = assertStaysAfter(ChatEvent.OpenReply(FAR_BACK), opensAt = null)

    @Test
    fun `the button to the newest message`() = assertStaysAfter(ChatEvent.ShowNewest, opensAt = FAR_BACK)

    /** Opens the chat at message [opensAt] (null: its newest); [jump] is cancelled by one to a message above. */
    private fun assertStaysAfter(
        jump: ChatEvent,
        opensAt: Long?,
    ) {
        val viewModel = open(opensAt)
        val requests = client.sentOf<TdApi.GetChatHistory>().size
        val server = CompletableDeferred<Unit>().also { slow = it }
        val near = onScreen().min() - 1
        listOf(jump, ChatEvent.OpenReply(near)).forEach { event ->
            composeRule.runOnIdle { viewModel.onEvent(event) }
            settle()
        }
        val before = onScreen()
        val viewedBefore = viewed
        assertTrue("On screen: $before", near in before)
        assertTrue("The first jump asked", client.sentOf<TdApi.GetChatHistory>().size > requests)

        server.complete(Unit)
        settle()

        assertEquals(before, onScreen())
        assertEquals("Read meanwhile", emptySet<Long>(), viewed - viewedBefore)
    }

    private fun open(at: Long?): ChatViewModel {
        val newest = TdApiFixtures.message(id = NEWEST, chatId = PRIVATE_CHAT)
        chats.setChats(chat().copy(lastMessage = ChatFixtures.message(NEWEST)))
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = PRIVATE_CHAT, lastMessage = newest))
        }
        client.on(TdApi.GetChatHistory::class) { request ->
            slow?.await()
            val from = if (request.fromMessageId == 0L) NEWEST else request.fromMessageId - 1 - request.offset
            val ids = (minOf(from, NEWEST) downTo 1).take(request.limit)
            val page = ids.map { TdApiFixtures.message(id = it, chatId = PRIVATE_CHAT) }
            TdResult.Success(TdApiFixtures.messages(*page.toTypedArray()))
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

    /** Until the list, the view model and the history have answered each other, and what was seen is reported. */
    private fun settle() =
        repeat(SETTLES) {
            testScope.runCurrent()
            composeRule.waitForIdle()
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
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
        const val SETTLES = 4
    }
}
