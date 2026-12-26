package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * [ChatViewModel] on the app's [TdlibMessageRepository] while the server takes long to answer a load that the
 * conversation waits for: whatever else loads the chat's messages meanwhile, a page as the list scrolls, a jump, the
 * home screen widget, the conversation gets the messages it asked for and shows them where it asked for them. Left and
 * opened anew, it does not wait for the old load.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatLateLoadTest : ChatViewModelHarness() {
    private val client = FakeTdlibClient()

    /** The requests that reached the server, in order; each waits for [answer]. */
    private val requests = mutableListOf<Request>()

    /** The messages TDLib has on the device; the server has 1 to [NEWEST]. */
    private var local = LongRange.EMPTY

    private class Request(
        val fromMessageId: Long,
        val answer: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    private fun page(
        ids: LongRange,
        request: TdApi.GetChatHistory,
    ): TdResult<TdApi.Messages> {
        val from = if (request.fromMessageId == 0L) Long.MAX_VALUE else request.fromMessageId
        val newer = ids.filter { it > from }.take(-request.offset)
        // As TDLib does: nothing for a place it has no message at or before.
        val older = ids.filter { it <= from }.takeLast(request.limit + request.offset)
        val page = if (older.isEmpty()) older else (older + newer).sortedDescending()
        return TdResult.Success(
            TdApiFixtures.messages(
                *page.map { TdApiFixtures.message(id = it, chatId = request.chatId) }.toTypedArray(),
            ),
        )
    }

    private fun TestScope.repository(): TdlibMessageRepository {
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = it.chatId, lastMessage = TdApiFixtures.message(NEWEST)))
        }
        client.on(TdApi.GetChatHistory::class) {
            if (!it.onlyLocal) {
                val request = Request(it.fromMessageId)
                requests += request
                request.answer.await()
            }
            page(if (it.onlyLocal) local else 1L..NEWEST, it)
        }
        return TdlibMessageRepository(
            client = client,
            scope = backgroundScope,
            linkPreviews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        ).also { runCurrent() }
    }

    /** The chat with everything after message [lastRead] unread. */
    private fun setChat(lastRead: Long = NEWEST) =
        chats.setChats(
            chat(unreadCount = (NEWEST - lastRead).toInt())
                .copy(lastReadInboxMessageId = lastRead, lastMessage = message(NEWEST)),
        )

    private fun TestScope.effectsOf(viewModel: ChatViewModel): List<ChatEffect> {
        val effects = mutableListOf<ChatEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.collect { effects += it } }
        return effects
    }

    /** Every content the conversation showed, in order. */
    private fun TestScope.contentsOf(viewModel: ChatViewModel): List<ChatContent.Content> {
        val contents = mutableListOf<ChatContent.Content>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { state -> (state.content as? ChatContent.Content)?.let { contents += it } }
        }
        return contents
    }

    private val ChatContent.Content.ids get() = items.flatMap { it.messageIds }

    private fun TestScope.after(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    /** The server answers the request for the messages at [messageId], if it was asked for them. */
    private fun TestScope.answer(messageId: Long) {
        requests.filter { it.fromMessageId == messageId }.forEach { it.answer.complete(Unit) }
        runCurrent()
    }

    /** The conversation shows message [id], which its list goes to, and never said that it is not there. */
    private fun ChatViewModel.assertAt(
        id: Long,
        effects: List<ChatEffect>,
    ) {
        assertEquals(emptyList<ChatEffect>(), effects)
        assertEquals(AnchorTarget.Message(id), anchor.target)
        assertTrue(id in bubbles.map { it.id }, "Shows ${bubbles.map { it.id }}")
    }

    @Test
    fun `an older page asked for while a jump takes long leaves the jump its messages`() =
        runViewModelTest {
            setChat()
            local = OPENED
            val viewModel = viewModel(repository = repository())
            val effects = effectsOf(viewModel)
            send(viewModel, ChatEvent.Started, ChatEvent.OpenReply(FAR_BACK))

            after(9.seconds)
            send(viewModel, ChatEvent.NearOldestChanged(true, viewModel.content.loadId))
            answer(OPENED.first)
            after(3.seconds)
            answer(FAR_BACK)

            viewModel.assertAt(FAR_BACK, effects)
        }

    @Test
    fun `a newer page asked for while a jump takes long leaves the jump its messages`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            local = MIDDLE - 30..MIDDLE + 30
            val viewModel = viewModel(repository = repository())
            val effects = effectsOf(viewModel)
            send(viewModel, ChatEvent.Started, ChatEvent.OpenReply(FAR_BACK))

            after(9.seconds)
            send(viewModel, ChatEvent.NearNewestChanged(true, viewModel.content.loadId))
            answer(MIDDLE + 30)
            after(3.seconds)
            answer(FAR_BACK)

            viewModel.assertAt(FAR_BACK, effects)
        }

    @Test
    fun `a jump while the chat takes long to open stays at its message`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            val viewModel = viewModel(repository = repository())
            val effects = effectsOf(viewModel)
            send(viewModel, ChatEvent.Started)

            after(9.seconds)
            send(viewModel, ChatEvent.OpenReply(FAR_BACK))
            answer(FAR_BACK)
            after(3.seconds)
            answer(MIDDLE)
            answer(FAR_BACK)

            viewModel.assertAt(FAR_BACK, effects)
        }

    @Test
    fun `a new jump does not wait for the one it replaces`() =
        runViewModelTest {
            setChat()
            local = OPENED
            val viewModel = viewModel(repository = repository())
            val effects = effectsOf(viewModel)
            send(viewModel, ChatEvent.Started, ChatEvent.OpenReply(MIDDLE))

            after(9.seconds)
            send(viewModel, ChatEvent.OpenReply(FAR_BACK))
            answer(FAR_BACK)

            viewModel.assertAt(FAR_BACK, effects)
        }

    @Test
    fun `the widget loading the newest messages while the chat takes long to open leaves it at the unread divider`() =
        runViewModelTest {
            setChat(lastRead = NEWEST - 10)
            local = NEWEST..NEWEST
            val repository = repository()
            val viewModel = viewModel(repository = repository)
            val effects = effectsOf(viewModel)
            send(viewModel, ChatEvent.Started)

            after(9.seconds)
            backgroundScope.launch { repository.loadNewest(PRIVATE_CHAT) }
            runCurrent()
            // Meanwhile the one on the device shows (OpeningPreview).
            assertTrue(viewModel.content.isPreview)
            assertEquals(listOf(NEWEST), viewModel.bubbles.map { it.id })
            after(3.seconds)
            answer(NEWEST - 10)

            assertEquals(emptyList<ChatEffect>(), effects)
            assertEquals(AnchorTarget.Unread, viewModel.anchor.target)
            val outline = viewModel.outline()
            assertEquals("m${NEWEST - 10}", outline[outline.indexOf("unread") + 1])
        }

    @Test
    fun `two seconds into the wait, not before, the newest messages on the device show`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            local = ON_DEVICE
            val viewModel = viewModel(repository = repository())
            send(viewModel, ChatEvent.Started)

            after(1_999.milliseconds)
            assertEquals(ChatContent.Loading, viewModel.state.content)
            after(1.milliseconds)

            assertEquals(ON_DEVICE.reversed().toList(), viewModel.bubbles.map { it.id })
            assertTrue(viewModel.content.isPreview && viewModel.content.isLoadingOlder)
        }

    @Test
    fun `with an answer just before two seconds, the newest messages never show`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            local = ON_DEVICE
            val viewModel = viewModel(repository = repository())
            val shown = contentsOf(viewModel)
            send(viewModel, ChatEvent.Started)

            after(1_999.milliseconds)
            answer(MIDDLE)
            after(3.seconds)

            assertTrue(shown.isNotEmpty() && shown.none { it.isPreview })
            assertEquals(setOf(ListAnchor(id = 1, target = AnchorTarget.Unread)), shown.map { it.anchor }.toSet())
        }

    @Test
    fun `an answer just after two seconds brings the place and its messages in one step`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            local = ON_DEVICE
            val viewModel = viewModel(repository = repository())
            val shown = contentsOf(viewModel)
            send(viewModel, ChatEvent.Started)

            after(2_001.milliseconds)
            answer(MIDDLE)

            val (before, after) = shown.partition { it.isPreview }
            assertTrue(before.isNotEmpty() && after.isNotEmpty())
            assertEquals(before + after, shown)
            assertTrue(before.all { it.anchor.target == AnchorTarget.Newest && MIDDLE !in it.ids })
            assertTrue(after.all { it.anchor.target == AnchorTarget.Unread && MIDDLE in it.ids })
        }

    @Test
    fun `left and opened anew, the chat does not wait for the load that hangs`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            val repository = repository()
            val left = viewModel(repository = repository)
            send(left, ChatEvent.Started)
            after(9.seconds)
            clear(left)

            val viewModel = viewModel(repository = repository)
            send(viewModel, ChatEvent.Started)
            assertEquals(2, requests.size)
            requests.last().answer.complete(Unit)
            runCurrent()

            assertEquals(AnchorTarget.Unread, viewModel.anchor.target)
            assertTrue("unread" in viewModel.outline())
        }

    @Test
    fun `left and opened at another message, the chat does not wait for the load that hangs`() =
        runViewModelTest {
            setChat(lastRead = MIDDLE)
            val repository = repository()
            val left = viewModel(repository = repository)
            send(left, ChatEvent.Started)
            after(9.seconds)
            clear(left)

            val viewModel = viewModel(repository = repository, messageId = FAR_BACK)
            val effects = effectsOf(viewModel)
            send(viewModel, ChatEvent.Started)
            answer(FAR_BACK)

            viewModel.assertAt(FAR_BACK, effects)
        }

    private companion object {
        const val NEWEST = 400L
        const val MIDDLE = 250L
        const val FAR_BACK = 100L

        /** What the chat opens with at its newest message. */
        val OPENED = 380L..NEWEST

        /** The newest messages, on the device while the chat opens at [MIDDLE]. */
        val ON_DEVICE = 396L..NEWEST
    }
}
