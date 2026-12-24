package dev.kyralabs.pingogram.feature.settings.ui.folders

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatFolderRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSearchRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.domain.model.ChatFolderExcludedType
import dev.kyralabs.pingogram.core.domain.model.ChatFolderIncludedType
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.usecase.PickableChats
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.feature.settings.ui.FakeChatPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatFolderEditViewModelTest {
    private val client = FakeTdlibClient(AuthState.Ready)
    private val savedState = SavedStateHandle()
    private val chatLock = FakeChatLockRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val ada = TdApiFixtures.chat(id = 1, title = "Ada")
    private val team = TdApiFixtures.chat(id = 2, title = "Design team", type = TdApi.ChatTypeBasicGroup(5))
    private val news = TdApiFixtures.chat(id = 3, title = "News", type = TdApi.ChatTypeSupergroup(6, true))
    private val club = TdApiFixtures.chat(id = 4, title = "Book club", type = TdApi.ChatTypeBasicGroup(7))
    private val attic = TdApiFixtures.chat(id = 5, title = "Attic", type = TdApi.ChatTypeBasicGroup(8))
    private val left =
        TdApiFixtures.chat(id = 6, title = "Left", type = TdApi.ChatTypeBasicGroup(9), positions = arrayOf())

    /** Work: Ada pinned, the design team included, muted chats left out, with a custom emoji in its title. */
    private val work =
        TdApi.ChatFolder(
            TdApi.ChatFolderName(
                TdApi.FormattedText("Work", arrayOf(TdApi.TextEntity(0, 1, TdApi.TextEntityTypeCustomEmoji(9)))),
                true,
            ),
            TdApi.ChatFolderIcon("Custom"),
            3,
            false,
            longArrayOf(1),
            longArrayOf(2),
            longArrayOf(),
            true,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
        )

    private suspend fun TestScope.viewModel(
        folderId: Int? = 7,
        handle: SavedStateHandle = savedState,
        chatLock: ChatLockRepository = this@ChatFolderEditViewModelTest.chatLock,
    ): ChatFolderEditViewModel {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        listOf(ada, team, news).forEach { client.emit(TdApiFixtures.updateNewChat(it)) }
        runCurrent()
        val search = TdlibSearchRepository(client, chats, TdlibUserRepository(client, backgroundScope))
        return ChatFolderEditViewModel(folderId, handle, chats, TdlibChatFolderRepository(client), search, chatLock)
            .also { backgroundScope.launch { it.picker.collect {} } }
    }

    /** The titles the picker shows. */
    private val ChatFolderEditViewModel.offered get() = picker.value!!.chats.map { it.title }

    private fun TestScope.search(
        viewModel: ChatFolderEditViewModel,
        query: String,
    ) {
        viewModel.onEvent(ChatFolderEditEvent.PickerQueryChanged(query))
        advanceTimeBy(PickableChats.DEBOUNCE_MILLIS + 1)
        runCurrent()
    }

    private fun TestScope.content(viewModel: ChatFolderEditViewModel): ChatFolderEditUiState.Content {
        runCurrent()
        return viewModel.uiState.value as ChatFolderEditUiState.Content
    }

    @Test
    fun `shows a folder's name, icon, chats and kinds of chats`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))

            val state = content(viewModel())

            assertFalse(state.isNew)
            assertEquals("Work", state.name)
            assertEquals("Custom", state.iconName)
            assertEquals(listOf("Ada", "Design team"), state.includedChats.map { it.title })
            assertEquals(setOf(ChatFolderExcludedType.Muted), state.excludedTypes)
            assertEquals(7, client.sentOf<TdApi.GetChatFolder>().single().chatFolderId)
        }

    @Test
    fun `a folder that cannot be read shows the error, and Retry reads again`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Failure(TdError(500, "Network")))
            val viewModel = viewModel()
            runCurrent()
            assertEquals(ChatFolderEditUiState.Error(DomainError.Network), viewModel.uiState.value)

            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            viewModel.onEvent(ChatFolderEditEvent.Retry)

            assertEquals("Work", content(viewModel).name)
        }

    @Test
    fun `a new folder starts empty and asks for nothing`() =
        runTest {
            val state = content(viewModel(folderId = null))

            assertTrue(state.isNew)
            assertEquals("", state.name)
            assertTrue(client.sentOf<TdApi.GetChatFolder>().isEmpty())
        }

    @Test
    fun `the name keeps at most 12 characters`() =
        runTest {
            val viewModel = viewModel(folderId = null)
            runCurrent()

            viewModel.onEvent(ChatFolderEditEvent.NameChanged("A very long folder name"))

            assertEquals("A very long ", content(viewModel).name)
        }

    @Test
    fun `Save asks for a name and something to include before Telegram`() =
        runTest {
            val viewModel = viewModel(folderId = null)
            runCurrent()

            viewModel.effects.test {
                viewModel.onEvent(ChatFolderEditEvent.Save)

                assertEquals(ChatFolderEditEffect.Rejected, awaitItem())
            }
            val state = content(viewModel)
            assertTrue(state.nameMissing && state.nothingIncluded)
            assertTrue(client.sentOf<TdApi.CreateChatFolder>().isEmpty())

            viewModel.onEvent(ChatFolderEditEvent.NameChanged("Bots"))
            viewModel.onEvent(ChatFolderEditEvent.ToggleIncludedType(ChatFolderIncludedType.Bots))
            val fixed = content(viewModel)
            assertFalse(fixed.nameMissing || fixed.nothingIncluded)
        }

    @Test
    fun `creates a new folder with what was picked`() =
        runTest {
            client.on(TdApi.CreateChatFolder::class, TdResult.Success(TdApiFixtures.chatFolderInfo(id = 9)))
            val viewModel = viewModel(folderId = null)
            runCurrent()

            viewModel.effects.test {
                viewModel.onEvent(ChatFolderEditEvent.NameChanged("Groups "))
                viewModel.onEvent(ChatFolderEditEvent.SelectIcon("Groups"))
                viewModel.onEvent(ChatFolderEditEvent.ToggleIncludedType(ChatFolderIncludedType.Groups))
                viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Excluded))
                viewModel.onEvent(ChatFolderEditEvent.TogglePickedChat(FolderChatItem(3, "News", null)))
                viewModel.onEvent(ChatFolderEditEvent.ClosePicker)
                viewModel.onEvent(ChatFolderEditEvent.Save)
                runCurrent()

                assertEquals(ChatFolderEditEffect.Done, awaitItem())
            }
            val sent = client.sentOf<TdApi.CreateChatFolder>().single().folder
            assertEquals("Groups", sent.name.text.text)
            assertEquals("Groups", sent.icon?.name)
            assertTrue(sent.includeGroups)
            assertArrayEquals(longArrayOf(3), sent.excludedChatIds)
        }

    @Test
    fun `editing keeps what the editor does not show`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            client.on(TdApi.EditChatFolder::class, TdResult.Success(TdApiFixtures.chatFolderInfo(id = 7)))
            val viewModel = viewModel()
            runCurrent()

            viewModel.onEvent(ChatFolderEditEvent.SelectIcon(null))
            viewModel.onEvent(ChatFolderEditEvent.Save)
            runCurrent()

            val sent = client.sentOf<TdApi.EditChatFolder>().single()
            assertEquals(7, sent.chatFolderId)
            assertEquals(1, sent.folder.name.text.entities.size)
            assertEquals(3, sent.folder.colorId)
            assertArrayEquals(longArrayOf(1), sent.folder.pinnedChatIds)
            assertArrayEquals(longArrayOf(2), sent.folder.includedChatIds)
            assertNull(sent.folder.icon)
        }

    @Test
    fun `a chat picked for one side leaves the other, and a removed pinned chat is no longer pinned`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            client.on(TdApi.EditChatFolder::class, TdResult.Success(TdApiFixtures.chatFolderInfo(id = 7)))
            val viewModel = viewModel()
            runCurrent()

            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Excluded))
            viewModel.onEvent(ChatFolderEditEvent.TogglePickedChat(FolderChatItem(1, "Ada", null)))
            val state = content(viewModel)
            assertEquals(listOf("Design team"), state.includedChats.map { it.title })
            assertEquals(listOf("Ada"), state.excludedChats.map { it.title })

            viewModel.onEvent(ChatFolderEditEvent.ClosePicker)
            viewModel.onEvent(ChatFolderEditEvent.Save)
            runCurrent()
            val sent = client.sentOf<TdApi.EditChatFolder>().single().folder
            assertArrayEquals(longArrayOf(), sent.pinnedChatIds)
            assertArrayEquals(longArrayOf(1), sent.excludedChatIds)
        }

    @Test
    fun `the picker lists the chats that match, those of its side picked`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            FakeChatPages(client, backgroundScope, loaded = listOf(ada, team, news))
            val viewModel = viewModel()
            runCurrent()

            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            runCurrent()
            val all = viewModel.picker.value!!
            assertEquals(
                setOf(1L, 2L),
                all.chats
                    .filter { it.selected }
                    .map { it.chatId }
                    .toSet(),
            )
            assertEquals(3, all.chats.size)

            search(viewModel, "news")
            assertEquals(listOf("News"), viewModel.offered)

            viewModel.onEvent(ChatFolderEditEvent.ClosePicker)
            runCurrent()
            assertNull(viewModel.picker.value)
        }

    @Test
    fun `the picker reaches the main list's later pages, then the archive`() =
        runTest {
            FakeChatPages(client, backgroundScope, main = listOf(club), archive = listOf(attic))
            val viewModel = viewModel(folderId = null)
            runCurrent()
            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            runCurrent()
            assertEquals(setOf("Ada", "Design team", "News"), viewModel.offered.toSet())

            viewModel.onEvent(ChatFolderEditEvent.LoadMoreChats)
            runCurrent()
            assertEquals("Book club", viewModel.offered.last())

            viewModel.onEvent(ChatFolderEditEvent.LoadMoreChats)
            runCurrent()
            assertEquals(listOf("Book club", "Attic"), viewModel.offered.takeLast(2))

            repeat(2) {
                viewModel.onEvent(ChatFolderEditEvent.LoadMoreChats)
                runCurrent()
            }
            assertEquals(4, client.sentOf<TdApi.LoadChats>().size)
        }

    @Test
    fun `a search finds chats whose page is not loaded, and a picked one stays without the query`() =
        runTest {
            FakeChatPages(client, backgroundScope, main = listOf(club), archive = listOf(attic))
            val viewModel = viewModel(folderId = null)
            runCurrent()
            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            search(viewModel, "book")
            assertEquals(listOf("Book club"), viewModel.offered)
            search(viewModel, "attic")
            assertEquals(listOf("Attic"), viewModel.offered)

            viewModel.onEvent(
                ChatFolderEditEvent.TogglePickedChat(
                    viewModel.picker.value!!
                        .chats
                        .single(),
                ),
            )
            search(viewModel, "")

            assertEquals("Attic", viewModel.offered.first())
            assertTrue(
                viewModel.picker.value!!
                    .chats
                    .first()
                    .selected,
            )
        }

    @Test
    fun `a chat a search finds outside the user's lists is not offered`() =
        runTest {
            FakeChatPages(client, backgroundScope, loaded = listOf(left))
            val viewModel = viewModel(folderId = null)
            client.emit(TdApiFixtures.updateNewChat(left))
            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))

            search(viewModel, "left")

            assertEquals(emptyList<String>(), viewModel.offered)
        }

    @Test
    fun `the folder's chats show in the picker before their page is loaded`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work.apply { includedChatIds = longArrayOf(4) }))
            FakeChatPages(client, backgroundScope, main = listOf(club), loaded = listOf(ada, team, news))
            val viewModel = viewModel()
            runCurrent()

            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            runCurrent()

            assertEquals("Book club", viewModel.offered.first())
        }

    @Test
    fun `a locked chat is offered neither by scrolling, nor by search, nor picked, until the locked chats are open`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            val loaded = listOf(ada, team, news)
            FakeChatPages(client, backgroundScope, main = listOf(club), archive = listOf(attic), loaded = loaded)
            chatLock.lock(setOf(team.id, club.id, attic.id))
            val viewModel = viewModel()
            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            repeat(3) {
                viewModel.onEvent(ChatFolderEditEvent.LoadMoreChats)
                runCurrent()
            }
            assertEquals(setOf("Ada", "News"), viewModel.offered.toSet())
            listOf("design", "book", "attic").forEach {
                search(viewModel, it)
                assertEquals(emptyList<String>(), viewModel.offered)
            }

            chatLock.setUnlocked(true)
            runCurrent()
            assertEquals(listOf("Attic"), viewModel.offered)
            search(viewModel, "")
            assertEquals(setOf("Ada", "Design team", "News", "Book club", "Attic"), viewModel.offered.toSet())

            chatLock.setUnlocked(false)
            runCurrent()
            assertEquals(setOf("Ada", "News"), viewModel.offered.toSet())
        }

    @Test
    fun `the picker offers nothing until the locked chats are known`() =
        runTest {
            val chatLock = FakeChatLockRepository(known = false)
            FakeChatPages(client, backgroundScope, loaded = listOf(ada, team, news))
            val viewModel = viewModel(folderId = null, chatLock = chatLock)
            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            runCurrent()
            assertEquals(emptyList<String>(), viewModel.offered)
            assertTrue(
                viewModel.picker.value!!
                    .load.isLoading,
            )

            chatLock.lock(setOf(team.id))
            runCurrent()
            assertEquals(setOf("Ada", "News"), viewModel.offered.toSet())
        }

    @Test
    fun `the folder's locked chats show only while they are open`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            val chatLock = FakeChatLockRepository(known = false)
            val viewModel = viewModel(chatLock = chatLock)
            runCurrent()
            assertEquals(ChatFolderEditUiState.Loading, viewModel.uiState.value)

            chatLock.lock(setOf(ada.id))
            runCurrent()
            assertEquals(listOf("Design team"), content(viewModel).includedChats.map { it.title })

            chatLock.setUnlocked(true)
            runCurrent()
            assertEquals(listOf("Ada", "Design team"), content(viewModel).includedChats.map { it.title })
        }

    @Test
    fun `saving keeps the folder's locked chats, which count as something included`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            client.on(TdApi.EditChatFolder::class, TdResult.Success(TdApiFixtures.chatFolderInfo(id = 7)))
            chatLock.lock(setOf(ada.id, team.id))
            val viewModel = viewModel()
            runCurrent()

            viewModel.onEvent(ChatFolderEditEvent.OpenPicker(FolderPickerSide.Included))
            viewModel.onEvent(ChatFolderEditEvent.ClosePicker)
            viewModel.onEvent(ChatFolderEditEvent.NameChanged("Jobs"))
            viewModel.onEvent(ChatFolderEditEvent.Save)
            runCurrent()

            assertFalse(content(viewModel).nothingIncluded)
            assertEquals(emptyList<String>(), content(viewModel).includedChats.map { it.title })
            val sent = client.sentOf<TdApi.EditChatFolder>().single().folder
            assertArrayEquals(longArrayOf(1), sent.pinnedChatIds)
            assertArrayEquals(longArrayOf(2), sent.includedChatIds)
        }

    @Test
    fun `a refused save stays on the page with a snackbar`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            client.on(TdApi.EditChatFolder::class, TdResult.Failure(TdError(400, "DIALOG_FILTERS_TOO_MUCH")))
            val viewModel = viewModel()
            runCurrent()

            viewModel.effects.test {
                viewModel.onEvent(ChatFolderEditEvent.Save)
                runCurrent()

                assertEquals(ChatFolderEditEffect.Rejected, awaitItem())
                assertEquals(ChatFolderEditEffect.ShowError(DomainError.TooManyChatFolders), awaitItem())
            }
            assertFalse(content(viewModel).isSaving)
        }

    @Test
    fun `deletes the folder after the question, its chats kept`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            client.on(TdApi.DeleteChatFolder::class, TdResult.Success(TdApi.Ok()))
            val viewModel = viewModel()
            runCurrent()

            viewModel.effects.test {
                viewModel.onEvent(ChatFolderEditEvent.RequestDelete)
                assertTrue(content(viewModel).confirmingDelete)
                viewModel.onEvent(ChatFolderEditEvent.ConfirmDelete)
                runCurrent()

                assertEquals(ChatFolderEditEffect.Done, awaitItem())
            }
            val sent = client.sentOf<TdApi.DeleteChatFolder>().single()
            assertEquals(7, sent.chatFolderId)
            assertArrayEquals(longArrayOf(), sent.leaveChatIds)
        }

    @Test
    fun `what was typed survives process death`() =
        runTest {
            client.on(TdApi.GetChatFolder::class, TdResult.Success(work))
            val viewModel = viewModel()
            runCurrent()
            viewModel.onEvent(ChatFolderEditEvent.NameChanged("Jobs"))
            viewModel.onEvent(ChatFolderEditEvent.ToggleIncludedType(ChatFolderIncludedType.Contacts))
            viewModel.onEvent(ChatFolderEditEvent.RemoveChat(FolderPickerSide.Included, 2))

            val restored = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
            val state = content(viewModel(handle = restored))

            assertEquals("Jobs", state.name)
            assertEquals(setOf(ChatFolderIncludedType.Contacts), state.includedTypes)
            assertEquals(listOf("Ada"), state.includedChats.map { it.title })
        }
}
