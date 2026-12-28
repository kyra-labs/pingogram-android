package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.testing.FakePlaybackSettingsRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.NOW
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import dev.kyralabs.pingogram.feature.chat.ui.FakeAudioPlayer
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeFileRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageThreadRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakePictureFiles
import dev.kyralabs.pingogram.feature.chat.ui.FakePinnedMessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakePlaybackAccount
import dev.kyralabs.pingogram.feature.chat.ui.FakePlaybackControls
import dev.kyralabs.pingogram.feature.chat.ui.FakePollRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeSearchRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeSharedMediaRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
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
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

/** A tapped picture sent as a file on the pinned messages page of [PinnedMessagesViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class PinnedPictureOpeningTest {
    private val pinned = FakePinnedMessageRepository()
    private val files = FakeFileRepository()
    private val pictures = FakePictureFiles()
    private val chats = FakeChatRepository()

    private val untitledPicture = ContentPreviewData.document("long.png", "image/png").withPictureFile()

    private val openPicture = PinnedPageEvent.OpenFile(messageId = 1, fileId = FILE_PICTURE)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        chats.setChats(chat(PRIVATE_CHAT))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun MessageContent.Document.withPictureFile(): MessageContent.Document =
        copy(document = document.copy(file = FileRef(FILE_PICTURE, size = 4)))

    private fun TestScope.viewModel(): PinnedMessagesViewModel {
        val messages = FakeMessageRepository()
        val viewModel =
            PinnedMessagesViewModel(
                chatId = PRIVATE_CHAT,
                topic = null,
                savedState = SavedStateHandle(),
                repository = pinned,
                chatRepository = chats,
                userRepository = FakeUserRepository(),
                messageRepository = messages,
                fileRepository = files,
                chatPlayback =
                    ChatPlayback(
                        FakeAudioPlayer(),
                        FakePlaybackControls(),
                        FakePlaybackAccount(files, FakeSharedMediaRepository(messages)).account,
                        FakePlaybackSettingsRepository(),
                    ) {},
                searchRepository = FakeSearchRepository(),
                threadRepository = FakeMessageThreadRepository(),
                pollRepository = FakePollRepository(),
                actions = FakeMessageActionRepository(),
                jumps = PinnedJumps(),
                clock = FakeWallClock(NOW),
                timePatterns = FakeTimePatterns(),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
                pictures = pictures,
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.transfers.fileStates.collect {} }
        runCurrent()
        return viewModel
    }

    /** A view model of a page with [content] pinned and on the device, and the effects it sends. */
    private fun TestScope.pageWith(
        content: MessageContent.Document = untitledPicture,
    ): Pair<PinnedMessagesViewModel, List<PinnedPageEffect>> {
        pinned.setPinned(PRIVATE_CHAT, message(1, date = NOW, content = content))
        files.setFile(FILE_PICTURE, FileState.Downloaded(path = PATH, size = 4))
        val viewModel = viewModel()
        val effects = mutableListOf<PinnedPageEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.collect(effects::add) }
        return viewModel to effects
    }

    private fun TestScope.send(
        viewModel: PinnedMessagesViewModel,
        event: PinnedPageEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    @Test
    fun `a pinned picture with a thumbnail opens without its file being read`() =
        runTest {
            val (viewModel, effects) = pageWith(ContentPreviewData.imageDocument.withPictureFile())

            send(viewModel, openPicture)

            assertEquals(listOf(PinnedPageEffect.OpenMedia(PRIVATE_CHAT, 1)), effects)
            assertEquals(emptyList<String>(), pictures.reads)
        }

    @Test
    fun `a readable pinned picture without a thumbnail opens in the media viewer`() =
        runTest {
            val (viewModel, effects) = pageWith()

            send(viewModel, openPicture)

            assertEquals(listOf(PinnedPageEffect.OpenMedia(PRIVATE_CHAT, 1)), effects)
            assertEquals(listOf(PATH), pictures.reads)
        }

    @Test
    fun `a damaged pinned picture without a thumbnail opens in another app`() =
        runTest {
            pictures.readable = false
            val (viewModel, effects) = pageWith()

            send(viewModel, openPicture)

            assertEquals(listOf(PinnedPageEffect.OpenFile(ChatEffect.OpenFile(PATH, "image/png"))), effects)
        }

    @Test
    fun `a second tap while a pinned picture is read opens it once`() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
            val (viewModel, effects) = pageWith()

            send(viewModel, openPicture)
            send(viewModel, openPicture)
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(PinnedPageEffect.OpenMedia(PRIVATE_CHAT, 1)), effects)
            assertEquals(1, pictures.reads.size)
        }

    @Test
    fun `nothing opens once the pinned page was left while a picture was read`() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
            val (viewModel, effects) = pageWith()

            send(viewModel, openPicture)
            send(viewModel, PinnedPageEvent.Stopped)
            gate.complete(Unit)
            runCurrent()

            assertEquals(emptyList<PinnedPageEffect>(), effects)
        }

    private companion object {
        const val FILE_PICTURE = 702
        const val PATH = "/files/documents/long.png"
    }
}
