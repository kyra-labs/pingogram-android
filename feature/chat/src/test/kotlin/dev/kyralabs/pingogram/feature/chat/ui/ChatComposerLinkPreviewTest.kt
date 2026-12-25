package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.snapshots.Snapshot
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.ChatPermissions
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkPreview
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkStrip
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** What a draft or an edited message says about its link preview goes back with what the composer sends. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatComposerLinkPreviewTest : ChatViewModelHarness() {
    private val disabled = LinkPreviewOptions(isDisabled = true)
    private val above = LinkPreviewOptions(url = "https://example.com/a", showAboveText = true, forceLargeMedia = true)

    private val link = "https://example.com/a"
    private val page =
        LinkPreview(
            url = link,
            displayUrl = "example.com/a",
            siteName = "Example",
            title = "Bread",
            description = text("How to bake it"),
            photo = null,
            showLargeMedia = false,
            showAboveText = false,
        )
    private val previews = FakeLinkPreviewRepository().apply { previews[link] = page }

    init {
        linkPreviews = previews
    }

    private fun draft(
        text: String,
        options: LinkPreviewOptions?,
    ) = ChatDraft(DraftContent.Text(text(text), options), date = 0)

    private fun textMessage(
        id: Long,
        options: LinkPreviewOptions?,
    ) = message(
        id,
        isOutgoing = true,
        content = MessageContent.Text(text("Message $id"), linkPreview = null, linkPreviewOptions = options),
    )

    /** A view model of a private chat with [draft] and [messages]. */
    private fun TestScope.privateChat(
        draft: ChatDraft? = null,
        vararg messages: Message = arrayOf(message(1)),
    ) = showing(chat(draft = draft), history(*messages))

    private fun TestScope.type(
        viewModel: ChatViewModel,
        text: String,
    ) {
        viewModel.composerText.state.edit { replace(0, length, text) }
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private fun TestScope.waitForDraftSave() {
        Snapshot.sendApplyNotifications()
        runCurrent()
        advanceTimeBy(ChatComposer.DRAFT_SAVE_DELAY_MILLIS)
        runCurrent()
    }

    private fun TestScope.edit(
        viewModel: ChatViewModel,
        messageId: Long,
        newText: String,
    ) {
        send(viewModel, ChatEvent.ShowMessageActions(messageId), ChatEvent.Edit(messageId))
        type(viewModel, newText)
        send(viewModel, ChatEvent.Send())
    }

    @Test
    fun `a saved draft keeps the draft's link preview options`() =
        runViewModelTest {
            val viewModel = privateChat(draft("Later", disabled))

            type(viewModel, "Later today")
            waitForDraftSave()

            assertEquals(listOf<LinkPreviewOptions?>(disabled), messages.draftPreviews)
        }

    @Test
    fun `a sent draft takes its link preview options along`() =
        runViewModelTest {
            val viewModel = privateChat(draft("Later", disabled))

            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(disabled), messages.sentPreviews)
        }

    @Test
    fun `emptying the field forgets the options`() =
        runViewModelTest {
            val viewModel = privateChat(draft("Later", disabled))

            type(viewModel, "")
            waitForDraftSave()
            type(viewModel, "Something else")
            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(null), messages.draftPreviews)
            assertEquals(listOf<LinkPreviewOptions?>(null), messages.sentPreviews)
        }

    @Test
    fun `a link no longer in the text is dropped from the saved and sent options`() =
        runViewModelTest {
            val viewModel = privateChat(draft("see https://example.com/a", above))

            type(viewModel, "see this")
            waitForDraftSave()
            send(viewModel, ChatEvent.Send())

            val expected = above.copy(url = "", forceLargeMedia = false)
            assertEquals(listOf<LinkPreviewOptions?>(expected), messages.draftPreviews)
            assertEquals(listOf<LinkPreviewOptions?>(expected), messages.sentPreviews)
        }

    @Test
    fun `a refused message comes back with its options`() =
        runViewModelTest {
            val answer = CompletableDeferred<Outcome<Unit>>()
            messages.onSendText = { answer.await() }
            val viewModel = privateChat(draft("Later", disabled))

            send(viewModel, ChatEvent.Send())
            // The field is seen empty before Telegram answers, as with a real request.
            Snapshot.sendApplyNotifications()
            runCurrent()
            answer.complete(Outcome.Failure(DomainError.Network))
            waitForDraftSave()
            send(viewModel, ChatEvent.Send())

            assertEquals(text("Later"), viewModel.composerText.content)
            assertEquals(listOf<LinkPreviewOptions?>(disabled), messages.draftPreviews)
            assertEquals(listOf<LinkPreviewOptions?>(disabled, disabled), messages.sentPreviews)
        }

    @Test
    fun `an edit keeps the message's options, and the draft keeps its own`() =
        runViewModelTest {
            val viewModel = privateChat(draft("Later", above.copy(url = "")), textMessage(2, disabled))

            edit(viewModel, 2, "Message 2, edited")
            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(disabled), messageActions.editPreviews)
            assertEquals(listOf<LinkPreviewOptions?>(above.copy(url = "")), messages.sentPreviews)
        }

    @Test
    fun `an edit of a message without options sends none, whatever the draft's are`() =
        runViewModelTest {
            val viewModel = privateChat(draft("Later", disabled), textMessage(2, null))

            edit(viewModel, 2, "Message 2, edited")

            assertEquals(listOf<LinkPreviewOptions?>(null), messageActions.editPreviews)
        }

    @Test
    fun `a text typed into a chat without a draft goes without options`() =
        runViewModelTest {
            val viewModel = privateChat()

            type(viewModel, "Hi")
            waitForDraftSave()
            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(null), messages.draftPreviews)
            assertEquals(listOf<LinkPreviewOptions?>(null), messages.sentPreviews)
        }

    @Test
    fun `the composer's state carries the preview of the typed link`() =
        runViewModelTest {
            val viewModel = privateChat()

            type(viewModel, "see $link")
            waitForPreview()

            assertEquals(ComposerLinkStrip("Example", "Bread"), viewModel.linkStrip)
        }

    @Test
    fun `no preview is asked where the chat does not allow link previews`() =
        runViewModelTest {
            val permissions = ChatPermissions(canSendBasicMessages = true, canAddLinkPreviews = false)
            val viewModel = showing(chat(permissions = permissions), history(message(1)))

            type(viewModel, "see $link")
            waitForPreview()

            assertNull(viewModel.linkStrip)
            assertEquals(emptyList<String>(), previews.asked)
        }

    @Test
    fun `removing the preview is saved with the draft although the text did not change`() =
        runViewModelTest {
            val viewModel = privateChat(draft("see $link", null))
            waitForPreview()

            send(viewModel, ReplyEvent.RemoveLinkPreview)
            waitForDraftSave()

            assertNull(viewModel.linkStrip)
            assertEquals(listOf<LinkPreviewOptions?>(disabled), messages.draftPreviews)
        }

    @Test
    fun `a message sent after removing the preview goes without one`() =
        runViewModelTest {
            val viewModel = privateChat()
            type(viewModel, "see $link")
            waitForPreview()

            send(viewModel, ReplyEvent.RemoveLinkPreview, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(disabled), messages.sentPreviews)
        }

    @Test
    fun `a message sent after the removed preview's link changed goes without options`() =
        runViewModelTest {
            val viewModel = privateChat()
            type(viewModel, "see $link")
            waitForPreview()
            send(viewModel, ReplyEvent.RemoveLinkPreview)

            type(viewModel, "see https://example.com/b")
            waitForPreview()
            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(null), messages.sentPreviews)
        }

    @Test
    fun `sending before the preview's answer sends the text at once without options`() =
        runViewModelTest {
            previews.gate = CompletableDeferred()
            val viewModel = privateChat()
            type(viewModel, "see $link")
            waitForPreview()

            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(null), messages.sentPreviews)
        }

    @Test
    fun `editing a message shows its own preview at once and keeps its options on save`() =
        runViewModelTest {
            val viewModel = privateChat(messages = arrayOf(linkMessage(above)))

            send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))

            assertEquals(ComposerLinkStrip("Example", "Bread"), viewModel.linkStrip)
            assertEquals(emptyList<String>(), previews.asked)

            type(viewModel, "see $link now")
            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(above), messageActions.editPreviews)
        }

    @Test
    fun `an edit keeps the message's options after process death`() =
        runViewModelTest {
            val viewModel = privateChat(messages = arrayOf(linkMessage(above)))
            send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))
            type(viewModel, "see $link now")
            clear(viewModel)

            val restored = viewModel()
            send(restored, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(above), messageActions.editPreviews)
        }

    @Test
    fun `removing the preview while editing is saved although the text did not change`() =
        runViewModelTest {
            val viewModel = privateChat(messages = arrayOf(linkMessage(null)))

            send(
                viewModel,
                ChatEvent.ShowMessageActions(2),
                ChatEvent.Edit(2),
                ReplyEvent.RemoveLinkPreview,
                ChatEvent.Send(),
            )

            assertEquals(listOf<LinkPreviewOptions?>(disabled), messageActions.editPreviews)
        }

    @Test
    fun `a preview removed for a link the edit put first is saved for that link`() =
        runViewModelTest {
            val other = "https://example.com/b"
            previews.previews[other] = page
            val viewModel = privateChat(messages = arrayOf(linkMessage(null)))
            send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))

            type(viewModel, "see $other")
            waitForPreview()
            send(viewModel, ReplyEvent.RemoveLinkPreview, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(disabled.copy(url = other)), messageActions.editPreviews)
        }

    @Test
    fun `an unchanged edit of a message with a preview sends nothing`() =
        runViewModelTest {
            val viewModel = privateChat(messages = arrayOf(linkMessage(null)))

            send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2), ChatEvent.Send())

            assertEquals(emptyList<LinkPreviewOptions?>(), messageActions.editPreviews)
        }

    @Test
    fun `a refused message comes back with its preview removed`() =
        runViewModelTest {
            val answer = CompletableDeferred<Outcome<Unit>>()
            messages.onSendText = { answer.await() }
            val viewModel = privateChat()
            type(viewModel, "see $link")
            waitForPreview()

            send(viewModel, ReplyEvent.RemoveLinkPreview, ChatEvent.Send())
            Snapshot.sendApplyNotifications()
            runCurrent()
            answer.complete(Outcome.Failure(DomainError.Network))
            waitForPreview()

            assertNull(viewModel.linkStrip)
            send(viewModel, ChatEvent.Send())
            assertEquals(listOf<LinkPreviewOptions?>(disabled, disabled), messages.sentPreviews)
        }

    @Test
    fun `a given back GIF caption comes back with its link preview options`() =
        runTest {
            val composer = composer(draft("see $link", above))
            composer.start()
            settle()

            val caption = requireNotNull(composer.takeCaption())
            settle()
            composer.restoreCaption(caption)
            settle()
            composer.send(SendOptions())
            runCurrent()

            assertEquals(listOf<LinkPreviewOptions?>(above), messages.sentPreviews)
        }

    private val ChatViewModel.linkStrip
        get() = (state.composer as ComposerUiState.Available).linkPreview

    private fun linkMessage(options: LinkPreviewOptions?) =
        message(
            2,
            isOutgoing = true,
            content = MessageContent.Text(text("see $link"), linkPreview = page, linkPreviewOptions = options),
        )

    private fun TestScope.composer(draft: ChatDraft) =
        ChatComposer(
            chatId = PRIVATE_CHAT,
            repository = messages,
            actions = messageActions,
            savedState = savedState,
            scope = backgroundScope,
            drafts = flowOf(draft),
            messageOf = { null },
            onEffect = {},
            log = { logged += it },
            previews = ComposerLinkPreview(PRIVATE_CHAT, previews, backgroundScope, savedState, flowOf(true)),
        )

    private fun TestScope.settle() {
        runCurrent()
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private fun TestScope.waitForPreview() {
        settle()
        advanceTimeBy(ComposerLinkPreview.PAUSE_MILLIS)
        runCurrent()
    }
}
