package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.photo
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Leaving the chat while the attach menu still prepares or sends (`REQUIREMENTS.md` FR-C5), in [ChatViewModel]: the
 * send goes on in the application scope, the files it needs stay, and a refusal reaches the app shell.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatLeftWhileSendingTest : ChatViewModelHarness() {
    private fun TestScope.privateChat(): ChatViewModel {
        appScope = backgroundScope
        return showing(chat(), history(message(1)))
    }

    /** A group's chat with a complete poll, whose photo is [photo] `poll`, in its open form. */
    private fun TestScope.groupWithPoll(): ChatViewModel {
        appScope = backgroundScope
        val viewModel = showing(groupChat, history(message(1, groupChat.id)))
        send(viewModel, ChatEvent.OpenPoll, ChatEvent.PickPollPhoto("content://poll"))
        val editor = viewModel.pollEditor
        editor.question.setTextAndPlaceCursorAtEnd("Lunch?")
        editor.options[0].text.setTextAndPlaceCursorAtEnd("Pizza")
        editor.options[1].text.setTextAndPlaceCursorAtEnd("Sushi")
        assertEquals(photo("poll"), editor.photo)
        return viewModel
    }

    @Test
    fun `a photo sent without compression goes after the chat is left, with its edit`() =
        runViewModelTest {
            val original = CompletableDeferred<Unit>()
            val viewModel = privateChat()
            send(viewModel, ChatEvent.AttachMedia(listOf("content://a")))
            send(viewModel, ChatEvent.EditPhoto(checkNotNull(viewModel.state.attachPreview).items.single().key))
            send(viewModel, ChatEvent.PhotoEdited("attach:" + photo("a").path, SavedPhotoEdit.Whole(TURNED)))
            send(viewModel, ChatEvent.SetOriginalQuality(true))
            attachments.onPrepare = { uri, kind ->
                original.await()
                Outcome.Success(photo(uri + kind.name))
            }
            send(viewModel, ChatEvent.SendAttachments())

            clear(viewModel)
            runCurrent()
            assertTrue(attachments.sent.isEmpty())
            assertTrue(attachments.discarded.isEmpty())

            original.complete(Unit)
            runCurrent()

            val sent = attachments.sent.single()
            assertEquals(ADA, sent.chatId)
            assertEquals(listOf(photo("a" + AttachmentKind.Original.name)), sent.attachments)
            assertEquals(listOf("content://a" to TURNED), attachments.preparedEdits)
        }

    @Test
    fun `a poll's photo stays while the poll is being sent as the chat is left`() =
        runViewModelTest {
            val answer = CompletableDeferred<Unit>()
            attachments.onSendPoll = { answer.await().let { Outcome.Success(Unit) } }
            val viewModel = groupWithPoll()
            send(viewModel, ChatEvent.SendPoll())

            clear(viewModel)
            answer.complete(Unit)
            runCurrent()

            assertEquals(
                photo("poll"),
                attachments.sentPolls
                    .single()
                    .poll.photo,
            )
            assertTrue(attachments.discarded.isEmpty())
        }

    @Test
    fun `leaving with the poll's form open deletes its photo`() =
        runViewModelTest {
            val viewModel = groupWithPoll()

            clear(viewModel)

            assertEquals(listOf(photo("poll")), attachments.discarded)
        }

    @Test
    fun `a refusal after the chat is left goes to the app shell, and the caption and reply into the chat's draft`() =
        runViewModelTest {
            val answer = leftWithCaption(draft = null)

            answer.complete(Unit)
            runCurrent()

            unsent.errors.test { assertEquals(DomainError.SendingNotAllowed, awaitItem()) }
            assertEquals(listOf(ADA to CAPTION), messages.drafts)
            assertEquals(listOf<ReplyTarget?>(ReplyTarget(1)), messages.draftReplyTargets)
        }

    @Test
    fun `the draft that still is the caption stays as it is`() =
        runViewModelTest {
            val answer = leftWithCaption(draft = ChatDraft(DraftContent.Text(CAPTION), 0))

            answer.complete(Unit)
            runCurrent()

            unsent.errors.test { assertEquals(DomainError.SendingNotAllowed, awaitItem()) }
            assertTrue(messages.drafts.isEmpty())
        }

    @Test
    fun `a text written by then keeps its reply and link preview choice, the caption below it`() =
        runViewModelTest {
            linkPreviews = FakeLinkPreviewRepository()
            val newer = DraftContent.Text(text("See https://example.com"), LinkPreviewOptions(isDisabled = true))
            val answer = leftWithCaption(draft = ChatDraft(newer, 0, ReplyTarget(2)))

            answer.complete(Unit)
            runCurrent()

            unsent.errors.test { assertEquals(DomainError.SendingNotAllowed, awaitItem()) }
            assertEquals(listOf(ADA to text("See https://example.com\nFrom the lake")), messages.drafts)
            assertEquals(listOf<ReplyTarget?>(ReplyTarget(2)), messages.draftReplyTargets)
            assertEquals(newer.linkPreviewOptions, messages.draftPreviews.last())
        }

    @Test
    fun `a recording another app left as the draft by then stays`() =
        runViewModelTest {
            val answer = leftWithCaption(draft = ChatDraft(DraftContent.VoiceNote, 0))

            answer.complete(Unit)
            runCurrent()

            assertTrue(messages.drafts.isEmpty())
        }

    @Test
    fun `a refusal while the chat is open is said there`() =
        runViewModelTest {
            attachments.onSend = { Outcome.Failure(DomainError.SendingNotAllowed) }
            val viewModel = privateChat()
            send(viewModel, ChatEvent.AttachMedia(listOf("content://a")))

            viewModel.effects.test {
                send(viewModel, ChatEvent.SendAttachments())
                assertEquals(ChatEffect.ShowError(DomainError.SendingNotAllowed), awaitItem())
            }
            unsent.errors.test { expectNoEvents() }
        }

    @Test
    fun `a poll refused after the chat is left goes to the app shell, its photo deleted`() =
        runViewModelTest {
            val answer = CompletableDeferred<Unit>()
            attachments.onSendPoll = { answer.await().let { Outcome.Failure(DomainError.SendingNotAllowed) } }
            val viewModel = groupWithPoll()
            send(viewModel, ChatEvent.SendPoll())

            clear(viewModel)
            answer.complete(Unit)
            runCurrent()

            unsent.errors.test { assertEquals(DomainError.SendingNotAllowed, awaitItem()) }
            assertEquals(listOf(photo("poll")), attachments.discarded)
        }

    /**
     * The chat with Ada left while a photo with [CAPTION], replying to message 1, is being sent, its draft [draft] by
     * then; completing the result refuses the photo.
     */
    private fun TestScope.leftWithCaption(draft: ChatDraft?): CompletableDeferred<Unit> {
        val answer = CompletableDeferred<Unit>()
        attachments.onSend = { answer.await().let { Outcome.Failure(DomainError.SendingNotAllowed) } }
        val viewModel = privateChat()
        send(viewModel, ChatEvent.Reply(1), ChatEvent.AttachMedia(listOf("content://a")))
        viewModel.attachCaption.setContent(CAPTION)
        send(viewModel, ChatEvent.SendAttachments())
        clear(viewModel)
        chats.setChats(chat(draft = draft))
        messages.drafts.clear()
        messages.draftReplyTargets.clear()
        return answer
    }

    private companion object {
        val TURNED = PhotoEdit(quarterTurns = 1)
        val CAPTION = FormattedText("From the lake", persistentListOf())
    }
}
