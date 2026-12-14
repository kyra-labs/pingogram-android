package dev.kyralabs.pingogram.feature.chat.ui.menu

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatAbilities
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.ChatPosition
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.DeleteChatAction
import dev.kyralabs.pingogram.core.domain.model.DeleteChatOptions
import dev.kyralabs.pingogram.core.domain.repository.GroupAdministrationRepository
import dev.kyralabs.pingogram.core.ui.component.DeleteDialog
import dev.kyralabs.pingogram.core.ui.component.DeleteForEveryone
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

/** The end of the conversation's "More options" ([ChatMenuViewModel], `docs/DESIGN_SYSTEM.md` §13.5). */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatMenuViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val chats = FakeChatRepository()
    private val groups = FakeGroups()
    private val title = UiText.Plain("Ada")

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        chat(ChatType.Private(USER))
        allow(abilities(DeleteChatAction.Delete, canDeleteForEveryone = true, canClearHistory = true))
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun chat(
        type: ChatType,
        listed: Boolean = true,
    ) {
        val main = ChatPosition(ChatListType.Main, order = 1, isPinned = false)
        val positions = if (listed) persistentListOf(main) else persistentListOf()
        chats.setChats(ChatFixtures.chat(id = CHAT, type = type).copy(positions = positions))
    }

    private fun allow(abilities: ChatAbilities) {
        chats.onAbilities = { Outcome.Success(abilities) }
        chats.onDeleteOptions = { Outcome.Success(abilities.delete) }
    }

    private fun abilities(
        action: DeleteChatAction,
        canDeleteForEveryone: Boolean = false,
        canClearHistory: Boolean = false,
        canBeReported: Boolean = false,
    ) = ChatAbilities(canBeReported, canClearHistory, DeleteChatOptions(action, canDeleteForEveryone))

    private fun TestScope.viewModel(): ChatMenuViewModel {
        val viewModel = ChatMenuViewModel(CHAT, chats, groups)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.effectsOf(viewModel: ChatMenuViewModel): List<ChatMenuEffect> =
        mutableListOf<ChatMenuEffect>().also { list ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.collect(list::add) }
        }

    @Test
    fun `a private chat offers clearing its history and deleting it`() =
        runTest(dispatcher) {
            val state = viewModel().state.value

            assertEquals(ChatMenuUiState(canClearHistory = true, deleteKind = DeleteKind.DeleteChat), state)
        }

    @Test
    fun `a group the user is in offers reporting and leaving it`() =
        runTest(dispatcher) {
            chat(ChatType.BasicGroup(basicGroupId = 3))
            allow(abilities(DeleteChatAction.Leave, canBeReported = true))

            val state = viewModel().state.value

            assertEquals(ChatMenuUiState(canReport = true, deleteKind = DeleteKind.LeaveGroup), state)
        }

    @Test
    fun `a channel the user is in offers leaving it`() =
        runTest(dispatcher) {
            chat(ChatType.Supergroup(supergroupId = 3, isChannel = true))
            allow(abilities(DeleteChatAction.Leave, canBeReported = true))

            assertEquals(DeleteKind.LeaveChannel, viewModel().state.value.deleteKind)
        }

    @Test
    fun `a channel the user is not in offers no deleting`() =
        runTest(dispatcher) {
            chat(ChatType.Supergroup(supergroupId = 3, isChannel = true), listed = false)
            allow(abilities(DeleteChatAction.Delete, canBeReported = true))

            assertEquals(ChatMenuUiState(canReport = true), viewModel().state.value)
        }

    @Test
    fun `nothing is offered where TDLib could not say what the chat allows`() =
        runTest(dispatcher) {
            chats.onAbilities = { Outcome.Failure(DomainError.Network) }

            assertEquals(ChatMenuUiState(), viewModel().state.value)
        }

    @Test
    fun `joining the chat reads again what it allows`() =
        runTest(dispatcher) {
            chat(ChatType.Supergroup(supergroupId = 3, isChannel = true), listed = false)
            allow(abilities(DeleteChatAction.Delete))
            val viewModel = viewModel()

            allow(abilities(DeleteChatAction.Leave))
            chat(ChatType.Supergroup(supergroupId = 3, isChannel = true), listed = true)
            runCurrent()

            assertEquals(DeleteKind.LeaveChannel, viewModel.state.value.deleteKind)
            assertEquals(listOf(CHAT, CHAT), chats.abilitiesRequests)
        }

    @Test
    fun `clearing the history asks first, then clears it`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            viewModel.onEvent(ChatMenuEvent.ClearHistory)
            runCurrent()
            assertEquals(ChatMenuDialog.ClearHistory, viewModel.state.value.dialog)
            viewModel.onEvent(ChatMenuEvent.ConfirmClearHistory)
            runCurrent()

            assertNull(viewModel.state.value.dialog)
            assertEquals(listOf(CHAT), groups.cleared)
            assertEquals(listOf(ChatMenuEffect.HistoryCleared), effects)
        }

    @Test
    fun `dismissing the question clears nothing`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.onEvent(ChatMenuEvent.ClearHistory)
            viewModel.onEvent(ChatMenuEvent.DismissDialog)
            viewModel.onEvent(ChatMenuEvent.ConfirmClearHistory)
            runCurrent()

            assertNull(viewModel.state.value.dialog)
            assertEquals(emptyList<Long>(), groups.cleared)
        }

    @Test
    fun `deleting asks what TDLib allows now, then deletes for everyone and closes the conversation`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            viewModel.onEvent(ChatMenuEvent.Delete(title))
            runCurrent()
            val dialog = DeleteDialog.Single(CHAT, title, DeleteKind.DeleteChat, DeleteForEveryone.OtherUser)
            assertEquals(ChatMenuDialog.Delete(dialog), viewModel.state.value.dialog)
            viewModel.onEvent(ChatMenuEvent.ConfirmDelete(forEveryone = true))
            runCurrent()

            assertEquals(listOf(CHAT to true), chats.deleted)
            assertEquals(listOf(ChatMenuEffect.Left), effects)
        }

    @Test
    fun `leaving deletes for everyone only where the question offered it`() =
        runTest(dispatcher) {
            chat(ChatType.BasicGroup(basicGroupId = 3))
            allow(abilities(DeleteChatAction.Leave))
            val viewModel = viewModel()

            viewModel.onEvent(ChatMenuEvent.Delete(title))
            runCurrent()
            viewModel.onEvent(ChatMenuEvent.ConfirmDelete(forEveryone = true))
            runCurrent()

            assertEquals(listOf(CHAT to false), chats.deleted)
        }

    @Test
    fun `a failure says why and keeps the conversation open`() =
        runTest(dispatcher) {
            chats.onDeleteChat = { Outcome.Failure(DomainError.Network) }
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            viewModel.onEvent(ChatMenuEvent.Delete(title))
            runCurrent()
            viewModel.onEvent(ChatMenuEvent.ConfirmDelete(forEveryone = false))
            runCurrent()

            assertEquals(listOf(ChatMenuEffect.Failed(DomainError.Network)), effects)
        }

    @Test
    fun `where TDLib cannot say what deleting does, no question shows and a snackbar says why`() =
        runTest(dispatcher) {
            chats.onGetChat = { Outcome.Failure(DomainError.Network) }
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            viewModel.onEvent(ChatMenuEvent.Delete(title))
            runCurrent()

            assertNull(viewModel.state.value.dialog)
            assertEquals(listOf(ChatMenuEffect.Failed(DomainError.Network)), effects)
        }

    @Test
    fun `a second tap while a request runs does nothing`() =
        runTest(dispatcher) {
            val answer = CompletableDeferred<Outcome<Unit>>()
            groups.onClearHistory = { answer.await() }
            val viewModel = viewModel()
            viewModel.onEvent(ChatMenuEvent.ClearHistory)
            viewModel.onEvent(ChatMenuEvent.ConfirmClearHistory)
            runCurrent()

            viewModel.onEvent(ChatMenuEvent.Delete(title))
            runCurrent()
            answer.complete(Outcome.Success(Unit))
            runCurrent()

            assertNull(viewModel.state.value.dialog)
            assertEquals(listOf(CHAT), groups.cleared)
        }

    private companion object {
        const val CHAT = 7L
        const val USER = 70L
    }
}

/** Clears histories; nothing else of the conversation's menu administers a group. */
private class FakeGroups : GroupAdministrationRepository by unusedGroups() {
    val cleared = mutableListOf<Long>()

    var onClearHistory: suspend () -> Outcome<Unit> = { Outcome.Success(Unit) }

    override suspend fun clearHistory(chatId: Long): Outcome<Unit> {
        cleared += chatId
        return onClearHistory()
    }
}

private fun unusedGroups(): GroupAdministrationRepository =
    Proxy.newProxyInstance(
        GroupAdministrationRepository::class.java.classLoader,
        arrayOf(GroupAdministrationRepository::class.java),
    ) { _, method, _ -> throw UnsupportedOperationException("Not used by the conversation's menu: ${method.name}") }
        as GroupAdministrationRepository
