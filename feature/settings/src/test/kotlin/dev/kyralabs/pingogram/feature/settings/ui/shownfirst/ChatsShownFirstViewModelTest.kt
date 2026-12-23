package dev.kyralabs.pingogram.feature.settings.ui.shownfirst

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSearchRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.domain.usecase.PickableChats
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeChatsShownFirstRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.feature.settings.ui.FakeChatPages
import dev.kyralabs.pingogram.feature.settings.ui.PickerSources
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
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
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Chats shown first: the chats in their order, adding through the picker up to the most, removing, moving, errors. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatsShownFirstViewModelTest {
    private val client = FakeTdlibClient(AuthState.Ready)
    private val savedState = SavedStateHandle()
    private val chatLock = FakeChatLockRepository()
    private val club = TdApiFixtures.chat(id = -300, type = TdApi.ChatTypeBasicGroup(3), title = "Book club")
    private val attic = TdApiFixtures.chat(id = -400, type = TdApi.ChatTypeBasicGroup(4), title = "Attic")
    private val shownFirst = FakeChatsShownFirstRepository(listOf(TEAM, ADA))

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Through the real repositories on FakeTdlibClient, TDLib having announced the chats but [club] and [attic].
    private suspend fun TestScope.viewModel(handle: SavedStateHandle = savedState): ChatsShownFirstViewModel {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        runCurrent()
        val loaded =
            CHATS.mapIndexed { index, (id, title) ->
                val position = TdApiFixtures.chatPosition(order = 10L + CHATS.size - index)
                TdApiFixtures.chat(id, TdApi.ChatTypePrivate(id), title, positions = arrayOf(position))
            }
        FakeChatPages(client, backgroundScope, main = listOf(club), archive = listOf(attic), loaded = loaded)
        loaded.forEach { client.emit(TdApiFixtures.updateNewChat(it)) }
        runCurrent()
        val search = TdlibSearchRepository(client, chats, TdlibUserRepository(client, backgroundScope))
        return ChatsShownFirstViewModel(handle, shownFirst, PickerSources(chats, search, chatLock)).also {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.pickerState.collect {} }
            // A restored query is searched once it rests.
            advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
            runCurrent()
        }
    }

    private fun TestScope.send(
        viewModel: ChatsShownFirstViewModel,
        vararg events: ChatsShownFirstEvent,
    ) {
        events.forEach {
            viewModel.onEvent(it)
            // A query is searched once it rests.
            advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
            runCurrent()
        }
    }

    private val ChatsShownFirstViewModel.offered get() = pickerState.value!!.candidates.map { it.id }

    private val ChatsShownFirstViewModel.content get() = uiState.value as ChatsShownFirstUiState.Content

    @Test
    fun `shows the chats in their order with their names`() =
        runTest {
            val content = viewModel().content

            assertEquals(listOf("Team", "Ada"), content.chats.map { it.title })
            assertEquals(true, content.canAdd)
        }

    @Test
    fun `the picker offers the other chats, takes as many as fit, and adds them at the end`() =
        runTest {
            shownFirst.ids.value = persistentListOf(TEAM, ADA, GRACE)
            val viewModel = viewModel()

            send(viewModel, ChatsShownFirstEvent.OpenPicker)
            val picker = viewModel.pickerState.value!!
            assertEquals(listOf(ALAN, CHARLES, KATHERINE), picker.candidates.map { it.id })
            assertEquals(2, picker.slots)

            send(
                viewModel,
                ChatsShownFirstEvent.TogglePicked(KATHERINE),
                ChatsShownFirstEvent.TogglePicked(ALAN),
                ChatsShownFirstEvent.TogglePicked(CHARLES),
                ChatsShownFirstEvent.ClosePicker,
            )

            assertNull(viewModel.pickerState.value)
            assertEquals(listOf(TEAM, ADA, GRACE, KATHERINE, ALAN), shownFirst.ids.value)
            assertFalse(viewModel.content.canAdd)
        }

    @Test
    fun `the picker filters by name and survives process death`() =
        runTest {
            val viewModel = viewModel()
            send(
                viewModel,
                ChatsShownFirstEvent.OpenPicker,
                ChatsShownFirstEvent.PickerQueryChanged("al"),
                ChatsShownFirstEvent.TogglePicked(ALAN),
            )
            assertEquals(
                listOf(ALAN),
                viewModel.pickerState.value!!
                    .candidates
                    .map { it.id },
            )

            val restored = viewModel(SavedStateHandle(savedState.keys().associateWith { savedState.get<Any>(it) }))
            val picker = restored.pickerState.value!!
            assertEquals("al", picker.query)
            assertEquals(listOf(true), picker.candidates.map { it.selected })
        }

    @Test
    fun `the picker reaches the whole main list, scrolling and searching, but not the archive`() =
        runTest {
            val viewModel = viewModel()

            send(viewModel, ChatsShownFirstEvent.OpenPicker, ChatsShownFirstEvent.PickerQueryChanged("attic"))
            assertEquals(emptyList<Long>(), viewModel.offered)
            send(viewModel, ChatsShownFirstEvent.PickerQueryChanged("club"))
            assertEquals(listOf(-300L), viewModel.offered)

            send(viewModel, ChatsShownFirstEvent.PickerQueryChanged(""))
            repeat(3) { send(viewModel, ChatsShownFirstEvent.LoadMoreChats) }
            assertEquals(listOf(GRACE, ALAN, CHARLES, KATHERINE, -300L), viewModel.offered)
        }

    @Test
    fun `a locked chat is offered neither by scrolling, nor by search, nor picked, until the locked chats are open`() =
        runTest {
            chatLock.setUnlocked(true)
            chatLock.lock(setOf(GRACE, ALAN, -300L))
            val viewModel = viewModel()
            send(viewModel, ChatsShownFirstEvent.OpenPicker, ChatsShownFirstEvent.TogglePicked(GRACE))

            chatLock.setUnlocked(false)
            repeat(3) { send(viewModel, ChatsShownFirstEvent.LoadMoreChats) }
            assertEquals(listOf(CHARLES, KATHERINE), viewModel.offered)
            listOf("grace", "alan", "club").forEach {
                send(viewModel, ChatsShownFirstEvent.PickerQueryChanged(it))
                assertEquals(emptyList<Long>(), viewModel.offered)
            }

            chatLock.setUnlocked(true)
            runCurrent()
            assertEquals(listOf(-300L), viewModel.offered)
            send(viewModel, ChatsShownFirstEvent.PickerQueryChanged(""))
            assertEquals(listOf(GRACE, ALAN, CHARLES, KATHERINE, -300L), viewModel.offered)
        }

    @Test
    fun `removes and moves a chat`() =
        runTest {
            val viewModel = viewModel()

            send(viewModel, ChatsShownFirstEvent.Move(ADA, up = true))
            assertEquals(listOf(ADA, TEAM), shownFirst.ids.value)

            send(viewModel, ChatsShownFirstEvent.Move(ADA, up = true))
            assertEquals(listOf(ADA, TEAM), shownFirst.ids.value)

            send(viewModel, ChatsShownFirstEvent.Remove(ADA))
            assertEquals(listOf(TEAM), shownFirst.ids.value)
        }

    @Test
    fun `a locked chat shows only while the locked chats are open, and keeps its place`() =
        runTest {
            shownFirst.ids.value = persistentListOf(TEAM, ADA, GRACE, ALAN, CHARLES)
            chatLock.lock(setOf(ADA))
            val viewModel = viewModel()

            fun shown() = viewModel.content.chats.map { it.id }
            assertEquals(listOf(TEAM, GRACE, ALAN, CHARLES), shown())
            // Its place is taken, though the page does not show by whom.
            assertFalse(viewModel.content.canAdd)

            send(viewModel, ChatsShownFirstEvent.Move(GRACE, up = true))
            assertEquals(listOf(GRACE, TEAM, ADA, ALAN, CHARLES), shownFirst.ids.value)
            send(viewModel, ChatsShownFirstEvent.Move(TEAM, up = false))
            assertEquals(listOf(GRACE, ADA, ALAN, TEAM, CHARLES), shownFirst.ids.value)
            send(viewModel, ChatsShownFirstEvent.Remove(CHARLES))
            assertEquals(listOf(GRACE, ADA, ALAN, TEAM), shownFirst.ids.value)

            chatLock.setUnlocked(true)
            runCurrent()
            assertEquals(listOf(GRACE, ADA, ALAN, TEAM), shown())
        }

    @Test
    fun `a change that cannot be saved says why`() =
        runTest {
            val viewModel = viewModel()
            val effects = mutableListOf<ChatsShownFirstEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
            shownFirst.failure = DomainError.Network

            send(viewModel, ChatsShownFirstEvent.Remove(TEAM))

            assertEquals(listOf(ChatsShownFirstEffect.ShowError(DomainError.Network)), effects)
            assertEquals(listOf(TEAM, ADA), shownFirst.ids.value)
        }

    private companion object {
        const val TEAM = 2L
        const val ADA = 5L
        const val GRACE = 6L
        const val ALAN = 7L
        const val CHARLES = 8L
        const val KATHERINE = 9L
        val CHATS =
            listOf(
                TEAM to "Team",
                ADA to "Ada",
                GRACE to "Grace",
                ALAN to "Alan",
                CHARLES to "Charles",
                KATHERINE to "Katherine",
            )
    }
}
