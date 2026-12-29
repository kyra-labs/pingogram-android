package dev.kyralabs.pingogram.feature.media.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatMediaFilter
import dev.kyralabs.pingogram.core.domain.model.ChatMediaPage
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageIdChange
import dev.kyralabs.pingogram.feature.media.ui.FakeMessageActionRepository.Companion.properties
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.CHAT
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.chat
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.fullFileId
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.message
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * A picture opened in [MediaViewerViewModel] while this device sends it: once it is sent its message has another id, by
 * which alone TDLib knows it, and its copy on this device would go. The viewer keeps showing it from that copy, and
 * Save, Delete, Forward and "Show in chat" act on the message as it is now.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaViewerSentMeanwhileTest : MediaViewerViewModelHarness() {
    private val copy = FileState.Downloaded("/cache/uploads/1/original/photo.jpg", size = 1_000)

    @BeforeEach
    fun openChat() {
        chats.chats.value = mapOf(CHAT to chat(CHAT, "Engines"))
        media.serve(listOf(message(SENDING)))
        files.setFile(fullFileId(SENDING), copy)
        // As TDLib answers: by the temporary id only until the message is sent, by the new one from then on. A message
        // being sent cannot be forwarded, nor deleted for its sender alone.
        messageActions.onProperties = { id ->
            answerFor(id) { properties(forSelf = id == SENT, forEveryone = true, forward = id == SENT) }
        }
        media.onCanBeSaved = { id -> answerFor(id) { true } }
    }

    private var known = SENDING

    private fun <T> answerFor(
        id: Long,
        answer: () -> T,
    ): Outcome<T> = if (id == known) Outcome.Success(answer()) else Outcome.Failure(DomainError.NotFound)

    private suspend fun TestScope.sent() {
        known = SENT
        outgoing.idChanges.emit(MessageIdChange(SENDING, SENT))
        runCurrent()
    }

    private val MediaViewerViewModel.actions get() = content.actions

    @Test
    fun `the page stays as it is, its file held until the viewer closes and never downloaded`() =
        runViewModelTest {
            val viewModel = viewModel(SENDING)
            val before = viewModel.content
            assertEquals(listOf(copy.path), outgoing.held)

            sent()

            assertEquals(before.items, viewModel.content.items)
            assertEquals(before.files, viewModel.content.files)
            assertEquals(listOf(copy.path), outgoing.held)
            clear(viewModel)
            assertEquals(emptyList<String>(), outgoing.held)
            assertEquals(emptyList<String>(), files.calls)
        }

    @Test
    fun `Save saves the copy, whether TDLib was asked before the message was sent or after`() =
        runViewModelTest {
            val viewModel = viewModel(SENDING)
            assertTrue(viewModel.actions.canSave)

            sent()
            assertTrue(viewModel.actions.canSave)
            send(viewModel, MediaViewerEvent.Save)

            assertEquals(listOf(SENDING, SENT), media.saveChecks)
            assertEquals(listOf(copy.path), sharedStorage.saved.map { it.path })
        }

    @Test
    fun `an answer that came too late for the temporary id is asked for by the new one`() =
        runViewModelTest {
            // Sent as the viewer opened: TDLib does not find it by the temporary id any more.
            known = SENT
            val viewModel = viewModel(SENDING)
            assertFalse(viewModel.actions.canSave)

            sent()

            assertTrue(viewModel.actions.canSave)
            assertTrue(viewModel.actions.canDelete)
        }

    @Test
    fun `Delete offers what the sent message allows, deletes it, and its report closes the page`() =
        runViewModelTest {
            val viewModel = viewModel(SENDING)
            send(viewModel, MediaViewerEvent.Delete)
            assertEquals(DeleteScope.ForEveryone, viewModel.actions.deleteConfirmation?.scope)
            send(viewModel, MediaViewerEvent.DeleteDismissed)

            sent()
            send(viewModel, MediaViewerEvent.Delete)
            assertEquals(DeleteScope.Choice, viewModel.actions.deleteConfirmation?.scope)
            send(viewModel, MediaViewerEvent.DeleteConfirmed(forEveryone = true))

            assertEquals(listOf("$SENT:true"), messageActions.deleted)
            media.deletions.emit(setOf(SENT))
            runCurrent()
            assertEquals(MediaViewerUiState.Unavailable, viewModel.state)
        }

    @Test
    fun `Forward shows once the message is sent, and it and Show in chat take the new id`() =
        runViewModelTest {
            val viewModel = viewModel(SENDING)
            assertFalse(viewModel.actions.canForward)

            sent()

            assertTrue(viewModel.actions.canForward)
            viewModel.effects.test {
                send(viewModel, MediaViewerEvent.Forward, MediaViewerEvent.ShowInChat)
                assertEquals(MediaViewerEffect.Forward(CHAT, SENT), awaitItem())
                assertEquals(MediaViewerEffect.ShowInChat(CHAT, SENT), awaitItem())
            }
        }

    @Test
    fun `after process death the viewer opens on the sent message`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            viewModel(SENDING, handle)

            sent()

            assertEquals(SENT, handle.get<Long>(MediaViewerViewModel.KEY_CURRENT))
        }

    @Test
    fun `a newer page that brings the sent message before its new id is known leaves one item once it is`() =
        runViewModelTest {
            val newer = servePagesAround()
            val viewModel = viewModel(SENDING)
            newer.complete(page(message(SENT), total = OTHERS + 1))
            runCurrent()
            send(viewModel, MediaViewerEvent.PageSettled(SENT))

            sent()

            viewModel.assertShownOnceAsNewest()
        }

    @Test
    fun `a newer page that brings the sent message after its new id is known adds no second item`() =
        runViewModelTest {
            val newer = servePagesAround()
            val viewModel = viewModel(SENDING)

            sent()
            newer.complete(page(message(SENT), total = OTHERS + 1))
            runCurrent()

            viewModel.assertShownOnceAsNewest()
        }

    /**
     * Two of [OTHERS] older photos beside the one being sent, as TDLib answers: it neither counts a message being sent
     * nor knows its position. The page after it comes once the returned one is completed, and none after the sent one.
     */
    private fun servePagesAround(): CompletableDeferred<Outcome<ChatMediaPage>> {
        val newer = CompletableDeferred<Outcome<ChatMediaPage>>()
        media.onOlder = { id ->
            if (id == SENDING) page(message(49), message(48), total = OTHERS) else awaitCancellation()
        }
        media.onNewer = { id -> if (id == SENDING) newer.await() else page(total = OTHERS + 1) }
        media.onPosition = { Outcome.Failure(DomainError.Unknown(400, "Message can't be found in the filter")) }
        return newer
    }

    private fun page(
        vararg messages: Message,
        total: Int,
    ) = Outcome.Success(
        ChatMediaPage(
            messages.toList().toImmutableList(),
            ChatMediaFilter.PhotosAndVideos,
            reachedOldest = false,
            reachedNewest = messages.isEmpty(),
            totalCount = total,
        ),
    )

    /** One item for the photo, under its temporary id, which keeps its page, and counted as the newest of all. */
    private fun MediaViewerViewModel.assertShownOnceAsNewest() {
        assertEquals(listOf(48L, 49L, SENDING), content.items.map { it.messageId })
        assertEquals(SENDING, content.current.messageId)
        assertEquals(MediaPosition(OTHERS + 1, OTHERS + 1), content.count?.positionOf(content.currentIndex))
    }

    private companion object {
        /** The temporary id of the message being sent, and its id once it is sent, which is above it. */
        const val SENDING = 51L
        const val SENT = 52L

        /** How many photos and videos the chat has besides it. */
        const val OTHERS = 100
    }
}
