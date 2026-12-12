package dev.kyralabs.pingogram.feature.chats.ui.create

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.navigation.AddMembersRoute
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.NOW
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.user
import dev.kyralabs.pingogram.feature.chats.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.chats.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.chats.ui.create.FakeChatCreationRepository.Companion.LINK
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * [AddMembersViewModel] on fakes: the people picked are added to the chat once, those Telegram did not add are named
 * with the chat's link to share, a wait counts down, other failures are snackbars, and the dialog survives process
 * death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AddMembersViewModelTest {
    private val contacts = FakeContactRepository()
    private val creation = FakeChatCreationRepository()
    private val users = FakeUserRepository()

    private val ada = user(2, firstName = "Ada", lastName = "Lovelace").copy(isContact = true)
    private val alan = user(3, firstName = "Alan", lastName = "Turing").copy(isContact = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(savedState: SavedStateHandle = routeState()): AddMembersViewModel {
        val viewModel =
            AddMembersViewModel(
                savedStateHandle = savedState,
                repository = creation,
                userRepository = users,
                contactRepository = contacts,
                clock = FakeWallClock(NOW),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.members.collect {} }
        runCurrent()
        return viewModel
    }

    /** What navigation puts in the page's [SavedStateHandle]: its route's arguments, by name. */
    private fun routeState() = SavedStateHandle(mapOf(AddMembersRoute::chatId.name to CHAT))

    private fun TestScope.effectsOf(viewModel: AddMembersViewModel): List<CreateChatEffect> {
        val effects = mutableListOf<CreateChatEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.collect(effects::add) }
        return effects
    }

    @Test
    fun `the people picked are added to the chat once, then the page goes back`() =
        runTest {
            contacts.setContacts(ada, alan)
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            viewModel.onMembersEvent(MemberPickerEvent.Toggle(3))
            viewModel.onMembersEvent(MemberPickerEvent.Toggle(2))

            viewModel.onAdd()
            viewModel.onAdd()
            runCurrent()

            assertEquals(listOf(CHAT to listOf(3L, 2L)), creation.added)
            assertEquals(listOf(CreateChatEffect.OpenChat(CHAT)), effects)
        }

    @Test
    fun `with no one picked, Add goes back without adding`() =
        runTest {
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            viewModel.onAdd()
            runCurrent()

            assertTrue(creation.added.isEmpty())
            assertEquals(listOf(CreateChatEffect.OpenChat(CHAT)), effects)
        }

    @Test
    fun `the people Telegram did not add are named, their link shared, and the dialog survives process death`() =
        runTest {
            contacts.setContacts(alan)
            users.setUsers(alan)
            creation.onAddMembers = { Outcome.Success(persistentListOf(3)) }
            val savedState = routeState()
            val viewModel = viewModel(savedState)
            viewModel.onMembersEvent(MemberPickerEvent.Toggle(3))
            viewModel.onAdd()
            runCurrent()
            val dialog = NotAddedDialog(CHAT, 1, persistentListOf("Alan Turing"))
            assertEquals(dialog, viewModel.state.value.notAdded)

            val restored = viewModel(savedState)
            assertEquals(dialog, restored.state.value.notAdded)
            val effects = effectsOf(restored)
            restored.onNotAddedEvent(NotAddedEvent.ShareLink)
            runCurrent()

            assertEquals(listOf(CHAT), creation.inviteLinks)
            assertEquals(listOf(CreateChatEffect.ShareLink(LINK), CreateChatEffect.OpenChat(CHAT)), effects)
            assertNull(restored.state.value.notAdded)
        }

    @Test
    fun `a wait counts down, other failures are snackbars, and the picks stay to try again`() =
        runTest {
            contacts.setContacts(ada)
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            viewModel.onMembersEvent(MemberPickerEvent.Toggle(2))

            creation.onAddMembers = { Outcome.Failure(DomainError.FloodWait(2)) }
            viewModel.onAdd()
            runCurrent()
            assertEquals(FloodWait(2, 2), viewModel.state.value.floodWait)
            viewModel.onAdd()
            runCurrent()
            assertEquals(1, creation.added.size)
            advanceUntilIdle()

            creation.onAddMembers = { Outcome.Failure(DomainError.AdminRightsRequired) }
            viewModel.onAdd()
            runCurrent()
            assertEquals(listOf(CreateChatEffect.ShowError(DomainError.AdminRightsRequired)), effects)
            assertFalse(viewModel.state.value.isAdding)
            assertEquals(
                listOf(2L),
                viewModel.members.value.picked
                    .map { it.userId },
            )
        }

    private companion object {
        const val CHAT = -5L
    }
}
