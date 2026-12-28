package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.domain.model.PowerSaving
import dev.kyralabs.pingogram.core.domain.model.PowerSavingPart
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakePowerSavingPolicy
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FolderTabsViewModelTest {
    private val client = FakeTdlibClient()
    private val chatListSettings = FakeChatListSettingsRepository()
    private val powerSaving = FakePowerSavingPolicy()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Through the real TDLib repository on FakeTdlibClient, which subscribes before TDLib announces the folders, as at
    // app start.
    private suspend fun TestScope.viewModel(
        folders: Array<TdApi.ChatFolderInfo> =
            arrayOf(
                TdApiFixtures.chatFolderInfo(id = 2, title = "Work"),
                TdApiFixtures.chatFolderInfo(id = 3, title = "Family"),
            ),
    ): FolderTabsViewModel {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        client.emit(TdApiFixtures.updateChatFolders(*folders))
        runCurrent()
        return FolderTabsViewModel(chatListSettings, chats, powerSaving)
    }

    private fun FolderTabsViewModel.content() = uiState.value as FolderTabsUiState.Content

    @Test
    fun `the folder tabs show names, the Edit folders button and counters at first`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()

            val tabs = viewModel.content().settings
            assertEquals(FolderTabStyle.Text, tabs.folderTabStyle)
            assertTrue(tabs.showEditFoldersButton)
            assertTrue(tabs.showFolderTabCounters)
            assertFalse(tabs.folderTabCountersIncludeMuted)
            assertFalse(tabs.folderTabsAtBottom)
        }

    @Test
    fun `each folder tabs' setting saves and shows`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()

            viewModel.onEvent(FolderTabsEvent.SetStyle(FolderTabStyle.Icon))
            viewModel.onEvent(FolderTabsEvent.SetShowEditButton(false))
            viewModel.onEvent(FolderTabsEvent.SetShowCounters(false))
            viewModel.onEvent(FolderTabsEvent.SetCountersIncludeMuted(true))
            viewModel.onEvent(FolderTabsEvent.SetAtBottom(true))
            runCurrent()

            val tabs = viewModel.content().settings
            assertEquals(FolderTabStyle.Icon, tabs.folderTabStyle)
            assertFalse(tabs.showEditFoldersButton)
            assertFalse(tabs.showFolderTabCounters)
            assertTrue(tabs.folderTabCountersIncludeMuted)
            assertTrue(tabs.folderTabsAtBottom)
            assertEquals(tabs, chatListSettings.settings.value)
        }

    @Test
    fun `unread counters turned off can be turned on again`() =
        runTest {
            chatListSettings.settings.value = chatListSettings.settings.value.copy(showFolderTabCounters = false)
            val viewModel = viewModel()
            runCurrent()
            assertFalse(viewModel.content().settings.showFolderTabCounters)

            viewModel.onEvent(FolderTabsEvent.SetShowCounters(true))
            runCurrent()

            assertTrue(viewModel.content().settings.showFolderTabCounters)
        }

    @Test
    fun `a folder tabs' setting that cannot be saved stays, with a snackbar`() =
        runTest {
            chatListSettings.failure = DomainError.Unknown(0, "Disk full")
            val viewModel = viewModel()
            runCurrent()

            viewModel.effects.test {
                viewModel.onEvent(FolderTabsEvent.SetShowEditButton(false))
                runCurrent()
                assertEquals(FolderTabsEffect.ShowError(DomainError.Unknown(0, "Disk full")), awaitItem())
            }
            assertTrue(viewModel.content().settings.showEditFoldersButton)
        }

    @Test
    fun `a silent failure to save shows nothing`() =
        runTest {
            chatListSettings.failure = DomainError.Silent
            val viewModel = viewModel()
            runCurrent()

            viewModel.effects.test {
                viewModel.onEvent(FolderTabsEvent.SetShowEditButton(false))
                runCurrent()
                expectNoEvents()
            }
            assertTrue(viewModel.content().settings.showEditFoldersButton)
        }

    @Test
    fun `nothing shows until the settings and folders are read`() =
        runTest {
            val viewModel = viewModel()

            assertEquals(FolderTabsUiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `the drawing follows what the tabs show`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()

            val shown =
                listOf(FolderTabStyle.IconAndText, FolderTabStyle.Icon, FolderTabStyle.Text).map { style ->
                    viewModel.onEvent(FolderTabsEvent.SetStyle(style))
                    runCurrent()
                    val sample = viewModel.content().sample
                    Triple(sample.style, sample.showsNames, sample.showsIcons)
                }

            assertEquals(
                listOf(
                    Triple(FolderTabStyle.IconAndText, true, true),
                    Triple(FolderTabStyle.Icon, false, true),
                    Triple(FolderTabStyle.Text, true, false),
                ),
                shown,
            )
        }

    @Test
    fun `the drawing follows the Edit folders button, the tabs' place and the counters`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()
            val first = viewModel.content().sample
            assertTrue(first.editButton)
            assertFalse(first.atBottom)
            assertTrue(first.counters)

            viewModel.onEvent(FolderTabsEvent.SetShowEditButton(false))
            viewModel.onEvent(FolderTabsEvent.SetAtBottom(true))
            viewModel.onEvent(FolderTabsEvent.SetShowCounters(false))
            runCurrent()

            val changed = viewModel.content().sample
            assertFalse(changed.editButton)
            assertTrue(changed.atBottom)
            assertFalse(changed.counters)
        }

    @Test
    fun `the drawing names the user's first three folders in their order`() =
        runTest {
            val viewModel =
                viewModel(
                    folders =
                        arrayOf(
                            TdApiFixtures.chatFolderInfo(id = 5, title = "Family", iconName = "Favorite"),
                            TdApiFixtures.chatFolderInfo(id = 2, title = "Work", iconName = "Work"),
                            TdApiFixtures.chatFolderInfo(id = 3, title = "Reading club", iconName = "Book"),
                            TdApiFixtures.chatFolderInfo(id = 4, title = "Travel", iconName = "Travel"),
                        ),
                )
            runCurrent()

            val expected =
                listOf(
                    SampleFolder("Family", "Favorite"),
                    SampleFolder("Work", "Work"),
                    SampleFolder("Reading club", "Book"),
                )
            assertEquals(expected, viewModel.content().folders)
            assertEquals(expected, viewModel.content().sample.folders)
        }

    @Test
    fun `the drawing holds still while power saving holds stickers still`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()
            assertFalse(viewModel.content().sample.still)

            powerSaving.inEffect.value = PowerSaving(persistentSetOf(PowerSavingPart.AnimatedStickers))
            runCurrent()
            assertTrue(viewModel.content().sample.still)

            powerSaving.inEffect.value = PowerSaving(persistentSetOf(PowerSavingPart.Autoplay))
            runCurrent()
            assertFalse(viewModel.content().sample.still)
        }

    @Test
    fun `without folders the drawing names none`() =
        runTest {
            val viewModel = viewModel(folders = emptyArray())
            runCurrent()

            assertTrue(viewModel.content().folders.isEmpty())
            assertTrue(
                viewModel
                    .content()
                    .sample.folders
                    .isEmpty(),
            )
        }
}
