package dev.kyralabs.pingogram.feature.chats.ui.folder

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatFolderRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** "Add to folder" on the real repositories: Ada is in Work, Grace and Alan in no folder. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddToFolderViewModelTest {
    private val client = FakeTdlibClient()
    private val effects = mutableListOf<AddToFolderEffect>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        client.on(TdApi.AddChatToList::class, TdResult.Success(TdApi.Ok()))
        client.on(TdApi.GetChatListsToAddChat::class, takers(WORK, FAMILY))
        client.on(TdApi.GetChatFolder::class, TdResult.Success(work(included = longArrayOf(ADA))))
        client.on(TdApi.EditChatFolder::class, TdResult.Success(TdApiFixtures.chatFolderInfo(WORK)))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `it is offered only with folders`() =
        runTest {
            val viewModel = viewModel(folders = emptyArray())

            assertFalse(viewModel.uiState.value.hasFolders)

            client.emit(TdApiFixtures.updateChatFolders(TdApiFixtures.chatFolderInfo(WORK, "Work")))
            runCurrent()

            assertTrue(viewModel.uiState.value.hasFolders)
        }

    @Test
    fun `a folder that holds every selected chat is done, one that holds some of them is open`() =
        runTest {
            val viewModel = viewModel()

            viewModel.open(ADA)
            assertEquals(listOf(FolderRoom.Done, FolderRoom.Open), viewModel.rooms())

            viewModel.open(ADA, GRACE)
            assertEquals(listOf(FolderRoom.Open, FolderRoom.Open), viewModel.rooms())
        }

    @Test
    fun `a folder that takes none of the missing chats is full`() =
        runTest {
            client.on(TdApi.GetChatListsToAddChat::class, takers(FAMILY))
            val viewModel = viewModel()

            viewModel.open(ADA, GRACE)

            assertEquals(listOf(FolderRoom.Full, FolderRoom.Open), viewModel.rooms())
        }

    @Test
    fun `folders are offered when TDLib does not say which take a chat`() =
        runTest {
            client.on(TdApi.GetChatListsToAddChat::class, TdResult.Failure(TdError(500, "Network is unreachable")))
            val viewModel = viewModel()

            viewModel.open(GRACE)

            assertEquals(listOf(FolderRoom.Open, FolderRoom.Open), viewModel.rooms())
        }

    @Test
    fun `a tap adds only the chats that are missing and closes the sheet`() =
        runTest {
            val viewModel = viewModel()
            viewModel.open(ADA, GRACE, ALAN)

            viewModel.send(AddToFolderEvent.Choose(WORK))

            assertNull(viewModel.uiState.value.choices)
            assertEquals(listOf(GRACE to WORK, ALAN to WORK), added())
            assertEquals(listOf(addedEffect(GRACE, ALAN)), effects)
        }

    @Test
    fun `a folder that fills up on the way says how many went there and why`() =
        runTest {
            client.on(TdApi.AddChatToList::class) {
                if (it.chatId == GRACE) TdResult.Success(TdApi.Ok()) else TdResult.Failure(FULL)
            }
            val viewModel = viewModel()
            viewModel.open(GRACE, ALAN)

            viewModel.send(AddToFolderEvent.Choose(WORK))

            assertEquals(listOf(addedEffect(GRACE, requested = 2, error = DomainError.ChatFolderFull)), effects)
        }

    @Test
    fun `nothing added shows only why, and the rest is not tried`() =
        runTest {
            client.on(TdApi.AddChatToList::class, TdResult.Failure(TdError(429, "Too Many Requests: retry after 5")))
            val viewModel = viewModel()
            viewModel.open(GRACE, ALAN)

            viewModel.send(AddToFolderEvent.Choose(WORK))

            assertEquals(listOf(AddToFolderEffect.ShowError(DomainError.FloodWait(5))), effects)
            assertEquals(1, added().size)
        }

    @Test
    fun `undo takes the added chats out again and keeps what else changed since`() =
        runTest {
            val excluding = work(included = longArrayOf(ADA), excluded = longArrayOf(GRACE))
            client.on(TdApi.GetChatFolder::class, TdResult.Success(excluding))
            val viewModel = viewModel()
            viewModel.open(GRACE, ALAN)
            viewModel.send(AddToFolderEvent.Choose(WORK))
            // Since then chat 9 came in on another device.
            val since = work(included = longArrayOf(ADA, GRACE, ALAN, 9))
            client.on(TdApi.GetChatFolder::class, TdResult.Success(since))

            viewModel.send(AddToFolderEvent.Undo((effects.single() as AddToFolderEffect.Added).chats))

            val edited = client.sentOf<TdApi.EditChatFolder>().single()
            assertEquals(WORK, edited.chatFolderId)
            assertEquals(listOf(ADA, 9L), edited.folder.includedChatIds.toList())
            assertEquals(listOf(GRACE), edited.folder.excludedChatIds.toList())
        }

    @Test
    fun `closing the sheet adds nothing`() =
        runTest {
            val viewModel = viewModel()
            viewModel.open(GRACE)

            viewModel.send(AddToFolderEvent.Close)

            assertNull(viewModel.uiState.value.choices)
            assertTrue(added().isEmpty())
        }

    @Test
    fun `an open sheet is open again after process death`() =
        runTest {
            val savedState = SavedStateHandle(mapOf("chatList.addToFolder" to longArrayOf(ADA)))

            val viewModel = viewModel(savedState = savedState)

            assertEquals(listOf(FolderRoom.Done, FolderRoom.Open), viewModel.rooms())
        }

    private val testScope = mutableListOf<TestScope>()

    private suspend fun TestScope.viewModel(
        folders: Array<TdApi.ChatFolderInfo> =
            arrayOf(TdApiFixtures.chatFolderInfo(WORK, "Work"), TdApiFixtures.chatFolderInfo(FAMILY, "Family")),
        savedState: SavedStateHandle = SavedStateHandle(),
    ): AddToFolderViewModel {
        testScope += this
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        client.emit(TdApiFixtures.updateChatFolders(*folders))
        listOf(ADA, GRACE, ALAN).forEach { id ->
            val lists = listOfNotNull(TdApi.ChatListMain(), TdApi.ChatListFolder(WORK).takeIf { id == ADA })
            val positions = lists.map { TdApi.ChatPosition(it, id, false, null) }.toTypedArray()
            client.emit(TdApiFixtures.updateNewChat(TdApiFixtures.chat(id = id, positions = positions)))
        }
        val viewModel = AddToFolderViewModel(chats, TdlibChatFolderRepository(client), savedState)
        backgroundScope.launch { viewModel.uiState.collect {} }
        backgroundScope.launch { viewModel.effects.collect(effects::add) }
        runCurrent()
        return viewModel
    }

    private fun AddToFolderViewModel.send(event: AddToFolderEvent) {
        onEvent(event)
        testScope.single().runCurrent()
    }

    private fun AddToFolderViewModel.open(vararg chatIds: Long) = send(AddToFolderEvent.Open(chatIds.toSet()))

    private fun AddToFolderViewModel.rooms() =
        uiState.value.choices
            .orEmpty()
            .map { it.room }

    /** The chats added, each to its folder, in order. */
    private fun added(): List<Pair<Long, Int>> =
        client.sentOf<TdApi.AddChatToList>().map { it.chatId to (it.chatList as TdApi.ChatListFolder).chatFolderId }

    private fun addedEffect(
        vararg chatIds: Long,
        requested: Int = chatIds.size,
        error: DomainError? = null,
    ) = AddToFolderEffect.Added(AddedChats(WORK, chatIds.toList(), emptyList()), "Work", requested, error)

    private fun takers(vararg folderIds: Int) =
        TdResult.Success(TdApi.ChatLists(folderIds.map { TdApi.ChatListFolder(it) }.toTypedArray()))

    private fun work(
        included: LongArray,
        excluded: LongArray = longArrayOf(),
    ) = TdApi.ChatFolder().apply {
        name = TdApi.ChatFolderName(TdApi.FormattedText("Work", emptyArray()), false)
        colorId = -1
        pinnedChatIds = longArrayOf()
        includedChatIds = included
        excludedChatIds = excluded
    }

    private companion object {
        const val WORK = 1
        const val FAMILY = 2
        const val ADA = 101L
        const val GRACE = 102L
        const val ALAN = 103L

        val FULL = TdError(400, "The maximum number of included chats exceeded")
    }
}
