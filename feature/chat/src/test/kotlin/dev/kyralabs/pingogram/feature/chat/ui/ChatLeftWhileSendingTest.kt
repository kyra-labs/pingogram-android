package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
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
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
    fun `a caption refused while the chat is open again goes below the text in its field, with the reply`() =
        runViewModelTest {
            val answer = leftWithCaption(draft = ChatDraft(DraftContent.Text(text("See you")), 0))
            val reopened = reopened()
            assertEquals("See you", reopened.composerText.content.text)
            write(reopened, text("See you there"))

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            unsent.errors.test { assertEquals(DomainError.SendingNotAllowed, awaitItem()) }
            assertEquals("See you there\nFrom the lake", reopened.composerText.content.text)
            assertEquals(listOf(ADA to text("See you there\nFrom the lake")), messages.drafts)
            assertEquals(listOf<ReplyTarget?>(ReplyTarget(1)), messages.draftReplyTargets)
        }

    @Test
    fun `a caption that came into the open chat's field with the draft doesn't come a second time`() =
        runViewModelTest {
            val answer = leftWithCaption(draft = ChatDraft(DraftContent.Text(CAPTION), 0))
            val reopened = reopened()
            assertEquals(CAPTION, reopened.composerText.content)
            write(reopened, text("From the lake, at night"))

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals("From the lake, at night", reopened.composerText.content.text)
            assertEquals(listOf(ADA to text("From the lake, at night")), messages.drafts)
        }

    @Test
    fun `a chat opened again and left again gets the caption into its draft`() =
        runViewModelTest {
            val answer = leftWithCaption(draft = null)
            clear(reopened())

            answer.complete(Unit)
            runCurrent()

            assertEquals(listOf(ADA to CAPTION), messages.drafts)
        }

    @Test
    fun `a caption refused while another account has the same chat open goes into its own account's draft`() =
        assertStaysWithItsAccount(other = 1)

    @Test
    fun `a caption refused while the demo has the same chat open goes into its own account's draft`() =
        assertStaysWithItsAccount(other = ChatPlaces.DEMO_ACCOUNT)

    @Test
    fun `a caption sent once the chat is open again leaves its field, and the reply with it`() =
        runViewModelTest {
            val answer = leftWithCaption(DRAFT, SENT)
            val reopened = reopened()
            assertEquals(CAPTION, reopened.composerText.content)
            assertEquals(1L, reopened.bar?.messageId)

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals("", reopened.composerText.content.text)
            assertNull(reopened.bar)
            assertEquals(FormattedText.Empty, messages.drafts.last().second)
            assertNull(messages.draftReplyTargets.last())
        }

    @Test
    fun `a field where the sent caption was changed since keeps all of it`() =
        runViewModelTest {
            val answer = leftWithCaption(DRAFT, SENT)
            val reopened = reopened()
            write(reopened, text("From the lake, at night"))

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals("From the lake, at night", reopened.composerText.content.text)
            assertEquals(1L, reopened.bar?.messageId)
            assertEquals(text("From the lake, at night"), messages.drafts.last().second)
        }

    @Test
    fun `a field that holds more than the sent caption, which the draft kept too, keeps all of it`() =
        runViewModelTest {
            val both = text("See you there\nFrom the lake")
            val answer = leftWithCaption(ChatDraft(DraftContent.Text(both), 0), SENT, beside = text("See you there"))
            val reopened = reopened()
            assertEquals(both, reopened.composerText.content)

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals(both, reopened.composerText.content)
        }

    @Test
    fun `a reply begun since stays as the sent caption leaves the field`() =
        runViewModelTest {
            val answer = leftWithCaption(DRAFT, SENT)
            messages.setHistory(ADA, history(message(1), message(2)))
            val reopened = reopened()
            send(reopened, ChatEvent.Reply(2))
            assertEquals(2L, reopened.bar?.messageId)

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals("", reopened.composerText.content.text)
            assertEquals(2L, reopened.bar?.messageId)
        }

    @Test
    fun `the same text in another account's field stays as the caption is sent`() =
        runViewModelTest {
            val answer = leftWithCaption(DRAFT, SENT)
            activeAccount = 1
            val others = reopened()
            assertEquals(CAPTION, others.composerText.content)

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals(CAPTION, others.composerText.content)
            assertEquals(1L, others.bar?.messageId)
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
     * then, the field holding [beside] all along; completing the result has Telegram answer with [outcome].
     */
    private fun TestScope.leftWithCaption(
        draft: ChatDraft?,
        outcome: Outcome<Unit> = Outcome.Failure(DomainError.SendingNotAllowed),
        beside: FormattedText = FormattedText.Empty,
    ): CompletableDeferred<Unit> {
        val answer = CompletableDeferred<Unit>()
        attachments.onSend = { answer.await().let { outcome } }
        val viewModel = privateChat()
        send(viewModel, ChatEvent.Reply(1), ChatEvent.AttachMedia(listOf("content://a")))
        viewModel.attachCaption.setContent(CAPTION)
        viewModel.composerText.setContent(beside)
        send(viewModel, ChatEvent.SendAttachments())
        clear(viewModel)
        chats.setChats(chat(draft = draft))
        messages.drafts.clear()
        messages.draftReplyTargets.clear()
        return answer
    }

    /** Account 0's caption, refused while account [other] writes in the chat with the same id. */
    private fun assertStaysWithItsAccount(other: Int) =
        runViewModelTest {
            val answer = leftWithCaption(draft = null)
            activeAccount = other
            val others = reopened()

            answer.complete(Unit)
            advanceTimeBy(SAVED_BY_THEN)

            assertEquals("", others.composerText.content.text)
            assertEquals(listOf(ADA to CAPTION), messages.drafts)
            assertEquals(listOf<ReplyTarget?>(ReplyTarget(1)), messages.draftReplyTargets)
        }

    /** The strip of the message the composer replies to. */
    private val ChatViewModel.bar get() = (state.composer as ComposerUiState.Available).bar

    private fun TestScope.write(
        viewModel: ChatViewModel,
        text: FormattedText,
    ) {
        viewModel.composerText.setContent(text)
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    /** The chat with Ada, opened again. */
    private fun TestScope.reopened(): ChatViewModel = viewModel(handle = SavedStateHandle()).also { runCurrent() }

    private companion object {
        /** Past the time after which the composer saves its text as the draft. */
        const val SAVED_BY_THEN = 2_000L
        val TURNED = PhotoEdit(quarterTurns = 1)
        val CAPTION = FormattedText("From the lake", persistentListOf())

        /** The chat's draft while the photo is on its way. */
        val DRAFT = ChatDraft(DraftContent.Text(CAPTION), 0, replyTo = ReplyTarget(1))
        val SENT = Outcome.Success(Unit)
    }
}
