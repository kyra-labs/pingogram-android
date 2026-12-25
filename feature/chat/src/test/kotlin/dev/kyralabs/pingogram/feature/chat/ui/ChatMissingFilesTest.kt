package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.basicGroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.chat.ui.attach.PollSheet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The attach menu coming back with its saved state after its files were deleted, as copies a week old are when the app
 * starts (`REQUIREMENTS.md` FR-C5): nothing shows or sends a file that is not there.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatMissingFilesTest : TextAsCaptionHarness() {
    @Test
    fun `an item whose file is gone is dropped with a snackbar, the others stay`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            send(viewModel, ChatEvent.AttachMedia(listOf("content://a", "content://b", "content://c")))
            attachments.missingPaths += listOf(photo("a").path, photo("c").path)

            val restored = restarted(viewModel, handle)

            assertEquals(listOf(photo("b")), restored.state.attachPreview?.attachments)
            restored.effects.test {
                assertEquals(ChatEffect.ShowError(DomainError.FileUnavailable), awaitItem())
                expectNoEvents()
            }
        }

    @Test
    fun `with no item left the preview closes, and its caption is in the field`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            write(viewModel)
            send(viewModel, GALLERY)
            val caption = changeCaption(viewModel)
            attachments.missingPaths += photo("a").path

            val restored = restarted(viewModel, handle)
            settle()

            assertHeld(restored, field = caption, caption = NOTHING, isOpen = false)
        }

    @Test
    fun `a poll comes back without its photo when that is gone, the rest of its form as it was`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            groups.basicGroupMap.value = mapOf(ChatFixtures.BASIC_GROUP_ID to basicGroup(3))
            chats.setChats(groupChat)
            val viewModel = viewModel(groupChat.id, handle)
            send(viewModel, ChatEvent.OpenPoll, ChatEvent.PickPollPhoto("content://poll"))
            viewModel.pollEditor.question.setTextAndPlaceCursorAtEnd("Lunch?")
            settle()
            attachments.missingPaths += photo("poll").path

            val restored = viewModel(groupChat.id, handle)

            assertEquals(PollSheet(), restored.state.poll)
            assertEquals("Lunch?", "${restored.pollEditor.question.text}")
            assertNull(restored.pollEditor.photo)
            restored.effects.test {
                assertEquals(ChatEffect.ShowError(DomainError.FileUnavailable), awaitItem())
            }
        }
}
