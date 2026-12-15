package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.testing.FakeDownloadsRepository
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.NOW
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.chat
import dev.kyralabs.pingogram.feature.chats.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chats.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.chats.ui.FakeWallClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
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
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * [DownloadsViewModel] on [FakeDownloadsRepository]: the part shown first and the one chosen, kept across process
 * death; pages; the list's changes; rows with their chats and progress; and what the actions and a tap do.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {
    private val downloads = FakeDownloadsRepository()
    private val chats = FakeChatRepository().also { it.chats.value = mapOf(ChatListType.Main to listOf(chat(CHAT))) }
    private val files = StateFiles()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(saved: SavedStateHandle = SavedStateHandle()): DownloadsViewModel {
        val viewModel =
            DownloadsViewModel(
                repository = downloads,
                rowSources = DownloadRowSources(chats, files),
                savedStateHandle = saved,
                clock = FakeWallClock(NOW),
                timePatterns = FakeTimePatterns(),
                locale = { Locale.US },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val DownloadsViewModel.rows
        get() = (uiState.value.list as DownloadsList.Content).rows

    private val DownloadsViewModel.fileIds
        get() = rows.map { it.fileId }

    @Test
    fun `it opens on Downloading while anything downloads, else on Downloaded, and keeps the part chosen`() =
        runTest {
            downloads.files = listOf(entry(1, completedAt = DONE), entry(2))
            val saved = SavedStateHandle()
            val first = viewModel(saved)
            assertEquals(DownloadsFilter.Downloading, first.uiState.value.filter)
            assertEquals(listOf(2), first.fileIds)
            assertEquals(DownloadCounts(active = 1, completed = 1), first.uiState.value.counts)

            first.onEvent(DownloadsEvent.ShowFilter(DownloadsFilter.Downloaded))
            runCurrent()
            assertEquals(listOf(1), first.fileIds)
            assertEquals(DownloadsFilter.Downloaded, viewModel(saved).uiState.value.filter)

            downloads.files = listOf(entry(1, completedAt = DONE))
            assertEquals(DownloadsFilter.Downloaded, viewModel().uiState.value.filter)
        }

    @Test
    fun `rows carry their chat, their progress while they download, when they finished, and load page by page`() =
        runTest {
            downloads.files = (1..60).map { entry(it, addedAt = it.toLong()) }
            files.states.value = mapOf(60 to FileState.Downloading(512, 1_024, isActive = true))
            val viewModel = viewModel()

            assertEquals(50, viewModel.rows.size)
            assertEquals(true, (viewModel.uiState.value.list as DownloadsList.Content).hasMore)
            val newest = viewModel.rows.first()
            assertEquals("Chat $CHAT", newest.chatTitle)
            assertEquals(FileState.Downloading(512, 1_024, isActive = true), newest.state)

            viewModel.onEvent(DownloadsEvent.ShowMore)
            runCurrent()
            assertEquals((60 downTo 1).toList(), viewModel.fileIds)

            downloads.files = listOf(entry(7, completedAt = NOW.epochSecond - 60))
            val finished = viewModel()
            assertEquals("9:40 AM", finished.rows.single().finished)
        }

    @Test
    fun `a failed part says why and loads again, an empty one says so, and a refused action is a snackbar`() =
        runTest {
            downloads.pageFailure = DomainError.Network
            val viewModel = viewModel()
            val effects = mutableListOf<DownloadsEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
            assertEquals(DownloadsList.Failed(DomainError.Network), viewModel.uiState.value.list)

            downloads.pageFailure = null
            downloads.files = listOf(entry(1))
            viewModel.onEvent(DownloadsEvent.Retry)
            runCurrent()
            assertEquals(listOf(1), viewModel.fileIds)

            viewModel.onEvent(DownloadsEvent.ShowFilter(DownloadsFilter.Downloaded))
            runCurrent()
            assertEquals(DownloadsList.Empty, viewModel.uiState.value.list)

            downloads.failure = DomainError.Network
            viewModel.onEvent(DownloadsEvent.Bulk(BulkAction.PauseAll))
            runCurrent()
            assertEquals(listOf<DownloadsEffect>(DownloadsEffect.Failed(DomainError.Network)), effects)
        }

    @Test
    fun `a row pauses and resumes, all pause and resume, and a tap opens the message`() =
        runTest {
            downloads.files = listOf(entry(1), entry(2))
            val viewModel = viewModel()
            val effects = mutableListOf<DownloadsEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }

            viewModel.onEvent(DownloadsEvent.SetPaused(1, paused = true))
            runCurrent()
            assertEquals(listOf(true, false), downloads.files.map { it.isPaused })
            viewModel.onEvent(DownloadsEvent.Bulk(BulkAction.PauseAll))
            runCurrent()
            assertEquals(listOf(true, true), downloads.files.map { it.isPaused })
            viewModel.onEvent(DownloadsEvent.SetPaused(2, paused = false))
            runCurrent()
            assertEquals(listOf(true, false), downloads.files.map { it.isPaused })

            viewModel.onEvent(DownloadsEvent.Open(viewModel.rows.first()))
            viewModel.onEvent(DownloadsEvent.OpenAutomaticDownload)
            assertEquals(
                listOf(DownloadsEffect.OpenMessage(CHAT, MESSAGE), DownloadsEffect.OpenAutomaticDownload),
                effects,
            )
        }

    @Test
    fun `a long press selects a row, select all takes the part, and showing the other part ends the selection`() =
        runTest {
            downloads.files = listOf(entry(1), entry(2), entry(3, completedAt = DONE))
            val viewModel = viewModel()

            viewModel.onEvent(DownloadsEvent.ToggleSelected(viewModel.rows.first()))
            runCurrent()
            assertEquals(
                setOf(2),
                viewModel.uiState.value.selection
                    ?.fileIds,
            )

            viewModel.onEvent(DownloadsEvent.SelectAll)
            runCurrent()
            assertEquals(
                setOf(1, 2),
                viewModel.uiState.value.selection
                    ?.fileIds,
            )

            viewModel.onEvent(DownloadsEvent.SetSelectedPaused(paused = true))
            runCurrent()
            assertEquals(listOf(true, true, false), downloads.files.map { it.isPaused })
            assertEquals(
                false,
                viewModel.uiState.value.selection
                    ?.canPause,
            )

            viewModel.onEvent(DownloadsEvent.ShowFilter(DownloadsFilter.Downloaded))
            runCurrent()
            assertEquals(null, viewModel.uiState.value.selection)
        }

    @Test
    fun `removing the selection asks first, with its size, and a snackbar says how many left the list`() =
        runTest {
            downloads.files = listOf(entry(1), entry(2))
            val viewModel = viewModel()
            val effects = mutableListOf<DownloadsEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
            viewModel.onEvent(DownloadsEvent.ToggleSelected(viewModel.rows.first()))

            viewModel.onEvent(DownloadsEvent.RemoveSelected(deleteFromPhone = false))
            runCurrent()
            assertEquals(DownloadsConfirm.Selected(1, 0, deleteFromPhone = false), viewModel.uiState.value.confirm)

            viewModel.onEvent(DownloadsEvent.ConfirmRemoval)
            runCurrent()
            assertEquals(null, viewModel.uiState.value.confirm)
            assertEquals(listOf(1), viewModel.fileIds)
            assertEquals(listOf(DownloadsEffect.Removed(1, freedBytes = null)), effects)
        }

    private fun entry(
        fileId: Int,
        completedAt: Long = 0,
        addedAt: Long = fileId.toLong(),
    ) = DownloadEntry(
        fileId = fileId,
        chatId = CHAT,
        messageId = MESSAGE,
        kind = DownloadKind.Document,
        name = "File $fileId.pdf",
        mimeType = "application/pdf",
        size = 1_024,
        thumbnail = null,
        minithumbnail = null,
        addedAt = addedAt,
        completedAt = completedAt,
        isPaused = false,
    )

    private companion object {
        const val CHAT = 42L
        const val MESSAGE = 9L
        const val DONE = 1_700_000_000L
    }
}
