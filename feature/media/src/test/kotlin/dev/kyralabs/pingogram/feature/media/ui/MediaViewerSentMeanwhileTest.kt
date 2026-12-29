package dev.kyralabs.pingogram.feature.media.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageIdChange
import dev.kyralabs.pingogram.feature.media.ui.FakeMessageActionRepository.Companion.properties
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.CHAT
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.chat
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.fullFileId
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.message
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    private companion object {
        /** The temporary id of the message being sent, and its id once it is sent. */
        const val SENDING = 51L
        const val SENT = 50L
    }
}
