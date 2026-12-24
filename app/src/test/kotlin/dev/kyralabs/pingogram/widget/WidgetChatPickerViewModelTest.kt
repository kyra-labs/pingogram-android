package dev.kyralabs.pingogram.widget

import android.app.Application
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.domain.usecase.PickableChats
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Conversation widget's chat picker ([WidgetChatPickerViewModel], board 33), on the repositories as TDLib's answers
 * reach them. How the chats load and are searched is `PickableChatsTest`'s.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WidgetChatPickerViewModelTest {
    private val client = FakeTdlibClient(AuthState.Ready)
    private lateinit var picker: WidgetPickerOnTdlib

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        client.on(TdApi.LoadChats::class, TdResult.Failure(TdError(404, "Not Found")))
        found()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        chatLock: ChatLockRepository = FakeChatLockRepository(),
        localNames: Map<Long, String> = emptyMap(),
        dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
        seen: (ChatRepository) -> ChatRepository = { it },
    ): WidgetChatPickerViewModel {
        picker = WidgetPickerOnTdlib(client, backgroundScope, StandardTestDispatcher(testScheduler))
        val viewModel = picker.viewModel(chatLock, localNames, dispatcher, seen)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    /** The chats TDLib's search finds for every query. */
    private fun found(vararg ids: Long) {
        client.on(TdApi.SearchChats::class, TdResult.Success(TdApi.Chats(ids.size, ids)))
        client.on(TdApi.SearchChatsOnServer::class, TdResult.Success(TdApi.Chats(0, longArrayOf())))
    }

    private fun TestScope.search(
        viewModel: WidgetChatPickerViewModel,
        query: String,
    ) {
        viewModel.onQueryChange(query)
        advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
        runCurrent()
    }

    private val WidgetChatPickerViewModel.ids get() = state.value.chats.map { it.id }

    @Test
    fun `lists the main list's chats without secret ones, Saved Messages by its name`() =
        runTest {
            val viewModel = viewModel()
            client.emit(TdApiFixtures.myIdOption(ME))
            picker.announce(TRIP, "Trip — Coorg")
            picker.announce(SECRET, "Meera", TdApi.ChatTypeSecret(1, 9))
            picker.announce(ME, "Me", TdApi.ChatTypePrivate(ME))
            picker.announce(ARCHIVED, "Old crew", list = TdApi.ChatListArchive())
            runCurrent()

            val shown = viewModel.state.value.chats
            assertEquals(listOf(TRIP, ME), shown.map { it.id })
            assertEquals(AvatarShape.Group, shown.first().shape)
            assertEquals(AvatarShape.SavedMessages, shown.last().shape)
            assertEquals(UiR.string.chat_saved_messages, shown.last().titleRes)
        }

    @Test
    fun `loads the chats that are not loaded yet as the list asks for them`() =
        runTest {
            val pages = ArrayDeque(listOf(TRIP to "Trip — Coorg", CAFE to "Café crew"))
            client.on(TdApi.LoadChats::class) {
                pages.removeFirstOrNull()?.let { (id, title) ->
                    picker.announce(id, title)
                    TdResult.Success(TdApi.Ok())
                } ?: TdResult.Failure(TdError(404, "Not Found"))
            }
            val viewModel = viewModel()

            viewModel.onLoadMore()
            runCurrent()
            assertEquals(listOf(TRIP), viewModel.ids)
            assertEquals(OfferedChats.Load(pages = 1), viewModel.state.value.load)

            viewModel.onLoadMore()
            runCurrent()
            assertEquals(listOf(CAFE, TRIP), viewModel.ids)
        }

    @Test
    fun `a search finds a chat that is not loaded, but no secret or archived one`() =
        runTest {
            client.on(TdApi.SearchChats::class) {
                picker.announce(TRIP, "Trip — Coorg")
                picker.announce(SECRET, "Trip secrets", TdApi.ChatTypeSecret(1, 9))
                picker.announce(ARCHIVED, "Trip 2019", list = TdApi.ChatListArchive())
                TdResult.Success(TdApi.Chats(3, longArrayOf(TRIP, SECRET, ARCHIVED)))
            }
            val viewModel = viewModel()
            assertEquals(emptyList<Long>(), viewModel.ids)

            search(viewModel, "trip")

            assertEquals(listOf(TRIP), viewModel.ids)
        }

    @Test
    fun `a locked chat is neither listed nor found, even while the locked chats are open`() =
        runTest {
            found(LOCKED, TRIP)
            val viewModel = viewModel(FakeChatLockRepository(locked = setOf(LOCKED), unlocked = true))
            picker.announce(LOCKED, "Trip diary", TdApi.ChatTypePrivate(LOCKED))
            picker.announce(TRIP, "Trip — Coorg")
            runCurrent()
            assertEquals(listOf(TRIP), viewModel.ids)

            search(viewModel, "trip")
            assertEquals(listOf(TRIP), viewModel.ids)
        }

    @Test
    fun `offers nothing until the locked chats are known`() =
        runTest {
            val locked = MutableSharedFlow<Set<Long>>(replay = 1)
            val chatLock =
                object : ChatLockRepository by FakeChatLockRepository() {
                    override val lockedChatIds: Flow<Set<Long>> = locked
                }
            val viewModel = viewModel(chatLock)
            picker.announce(LOCKED, "Diary", TdApi.ChatTypePrivate(LOCKED))
            picker.announce(TRIP, "Trip — Coorg")
            runCurrent()
            assertEquals(emptyList<Long>(), viewModel.ids)
            assertTrue(viewModel.state.value.load.isLoading)

            locked.emit(setOf(LOCKED))
            runCurrent()
            assertEquals(listOf(TRIP), viewModel.ids)
        }

    @Test
    fun `a chat shows its name on this phone, and is found by it`() =
        runTest {
            val viewModel = viewModel(localNames = mapOf(TRIP to "Hills weekend"))
            picker.announce(TRIP, "Trip — Coorg")
            picker.announce(CAFE, "Café crew")
            runCurrent()
            assertEquals(
                listOf("Café crew", "Hills weekend"),
                viewModel.state.value.chats
                    .map { it.title },
            )

            search(viewModel, "hills")

            assertEquals(listOf(TRIP), viewModel.ids)
        }

    @Test
    fun `reads and maps the list off the main thread`() =
        runTest {
            var mapThread: Thread? = null
            val mapping = Executors.newSingleThreadExecutor { task -> Thread(task).also { mapThread = it } }
            val threads = mutableSetOf<Thread>()
            val viewModel =
                viewModel(dispatcher = mapping.asCoroutineDispatcher()) { chats ->
                    object : ChatRepository by chats {
                        override fun chatList(list: ChatListType): Flow<ImmutableList<Chat>> =
                            chats.chatList(list).onEach { threads += Thread.currentThread() }
                    }
                }
            picker.announce(TRIP, "Trip — Coorg")

            viewModel.state.first { it.chats.isNotEmpty() }
            mapping.shutdown()

            assertEquals(setOf(mapThread), threads)
            assertNotEquals(mapThread, Thread.currentThread())
        }

    @Test
    fun `picking a chat keeps it in the widget with the shown account, then closes`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onPick(TRIP)
            runCurrent()

            assertEquals(listOf(Triple(WidgetPickerOnTdlib.WIDGET, WidgetPickerOnTdlib.SLOT, TRIP)), picker.chosen)
            assertEquals(Unit, viewModel.closed.first())
        }

    private companion object {
        const val ME = 1L
        const val TRIP = -100L
        const val CAFE = -200L
        const val SECRET = -300L
        const val ARCHIVED = -400L
        const val LOCKED = 7L
    }
}
