package dev.kyralabs.pingogram.feature.chats.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeCompactChatListRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The chat list's swipes follow the device's settings, read and archive until they are read. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatSwipesViewModelTest {
    private val settings = FakeChatListSettingsRepository()
    private val compact = FakeCompactChatListRepository()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `follows the chosen swipes`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(ChatSwipes(SwipeAction.Read, SwipeAction.Archive), awaitItem())

                settings.settings.value = ChatListSettings(startSwipe = SwipeAction.Pin, endSwipe = SwipeAction.None)
                assertEquals(ChatSwipes(SwipeAction.Pin, SwipeAction.None), awaitItem())
            }
        }

    @Test
    fun `follows whether swiping the list changes the folder`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(false, awaitItem().changesFolder)

                settings.settings.value = ChatListSettings(swipeChangesFolder = true)
                assertEquals(ChatSwipes(changesFolder = true), awaitItem())
            }
        }

    @Test
    fun `follows whether rows are compact`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(false, awaitItem().compact)

                compact.setEnabled(true)
                assertEquals(ChatSwipes(compact = true), awaitItem())
            }
        }

    @Test
    fun `follows whether the header offers Drafts`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(true, awaitItem().draftsButton)

                settings.settings.value = ChatListSettings(showDraftsButton = false)
                assertEquals(ChatSwipes(draftsButton = false), awaitItem())
            }
        }

    @Test
    fun `follows whether the folder tabs show their unread counts`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(true, awaitItem().folderCounters)

                settings.settings.value = ChatListSettings(showFolderTabCounters = false)
                assertEquals(ChatSwipes(folderCounters = false), awaitItem())
            }
        }

    @Test
    fun `follows whether folder tab counters include muted chats`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(false, awaitItem().folderCountersIncludeMuted)

                settings.settings.value = ChatListSettings(folderTabCountersIncludeMuted = true)
                assertEquals(ChatSwipes(folderCountersIncludeMuted = true), awaitItem())
            }
        }

    @Test
    fun `follows whether the folder tabs sit at the bottom`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(false, awaitItem().folderTabsAtBottom)

                settings.settings.value = ChatListSettings(folderTabsAtBottom = true)
                assertEquals(ChatSwipes(folderTabsAtBottom = true), awaitItem())
            }
        }

    @Test
    fun `follows whether the folder tabs end in Edit folders`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(true, awaitItem().editFoldersButton)

                settings.settings.value = ChatListSettings(showEditFoldersButton = false)
                assertEquals(ChatSwipes(editFoldersButton = false), awaitItem())
            }
        }

    @Test
    fun `follows whether the rows show the kind of chat`() =
        runTest {
            ChatSwipesViewModel(settings, compact).swipes.test {
                assertEquals(true, awaitItem().chatTypeIcons)

                settings.settings.value = ChatListSettings(showChatTypeIcons = false)
                assertEquals(ChatSwipes(chatTypeIcons = false), awaitItem())
            }
        }
}
