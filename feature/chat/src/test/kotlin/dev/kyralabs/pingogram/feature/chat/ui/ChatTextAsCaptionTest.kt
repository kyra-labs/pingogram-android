package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.Location
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * The composer's text as the caption of what the attach menu picks (`REQUIREMENTS.md` FR-C5): it moves into the
 * preview and comes back when nothing is sent, and stays the chat's draft until Telegram took the message. TDLib keeps
 * each saved draft here and reports it back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatTextAsCaptionTest : ChatViewModelHarness() {
    private val typed =
        FormattedText(
            "Hello 👋 https://example.com",
            persistentListOf(
                TextEntity(0, 5, TextEntityType.Bold),
                TextEntity(6, 2, TextEntityType.CustomEmoji(WAVE)),
            ),
        )
    private val noPreview = LinkPreviewOptions(isDisabled = true)

    private fun draft(
        text: FormattedText = typed,
        options: LinkPreviewOptions? = noPreview,
        replyTo: ReplyTarget? = null,
    ) = ChatDraft(DraftContent.Text(text, options), date = 0, replyTo)

    /** The chat's draft as TDLib has it now. */
    private var kept: ChatDraft? = null

    private fun TestScope.privateChat(
        draft: ChatDraft? = null,
        handle: SavedStateHandle = savedState,
    ): ChatViewModel {
        appScope = backgroundScope
        kept = draft
        messages.onSetDraft = { text ->
            val replyTo = messages.draftReplyTargets.last()
            kept =
                draft(text, messages.draftPreviews.last(), replyTo).takeIf { text.text.isNotEmpty() || replyTo != null }
            chats.setChats(chat(draft = kept))
            Outcome.Success(Unit)
        }
        chats.setChats(chat(draft = draft))
        messages.setHistory(ADA, history(message(1), message(2, isOutgoing = true)))
        return viewModel(handle = handle)
    }

    /** The process dies with [viewModel]'s screen stopped, and the chat opens again, with what [handle] kept if set. */
    private fun TestScope.restarted(
        viewModel: ChatViewModel,
        handle: SavedStateHandle?,
    ): ChatViewModel {
        settle()
        send(viewModel, ChatEvent.Started, ChatEvent.Stopped)
        val saved = SavedStateHandle(handle?.keys().orEmpty().associateWith { handle?.get<Any?>(it) })
        return privateChat(kept, saved)
    }

    private fun TestScope.settle() {
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private fun TestScope.waitForDraftSave() {
        settle()
        advanceTimeBy(ChatComposer.DRAFT_SAVE_DELAY_MILLIS)
        runCurrent()
    }

    private fun TestScope.write(
        viewModel: ChatViewModel,
        text: FormattedText = typed,
    ) {
        viewModel.composerText.setContent(text)
        settle()
    }

    private fun TestScope.changeCaption(
        viewModel: ChatViewModel,
        end: String = ", from the lake",
    ): FormattedText {
        viewModel.attachCaption.insert(end)
        settle()
        return viewModel.attachCaption.content
    }

    /** What the composer and the preview hold, and whether the preview is open. */
    private fun assertHeld(
        viewModel: ChatViewModel,
        field: FormattedText,
        caption: FormattedText,
        isOpen: Boolean,
    ) {
        assertEquals(field, viewModel.composerText.content)
        assertEquals(caption, viewModel.attachCaption.content)
        if (isOpen) assertNotNull(viewModel.state.attachPreview) else assertNull(viewModel.state.attachPreview)
    }

    private val ChatDraft?.formatted get() = (this?.content as? DraftContent.Text)?.text

    private val ChatDraft?.options get() = (this?.content as? DraftContent.Text)?.linkPreviewOptions

    private val ChatViewModel.replyTo get() = (state.composer as ComposerUiState.Available).bar?.messageId

    @Nested
    inner class IntoThePreview {
        @Test
        fun `the text becomes the caption, however the preview opens`() =
            runViewModelTest {
                val keyboard =
                    ChatEvent.KeyboardFiles(
                        listOf(PHOTO),
                        isMedia = true,
                        ReceivedRoute.Preview,
                        grant = null,
                    )
                val ways: List<List<ChatEvent>> =
                    listOf(
                        listOf(GALLERY),
                        listOf(ChatEvent.AttachFiles(listOf(PHOTO))),
                        listOf(ChatEvent.TakePhoto, ChatEvent.PhotoTaken(taken = true)),
                        listOf(keyboard),
                    )

                ways.forEach { events ->
                    val viewModel = privateChat(handle = SavedStateHandle())
                    write(viewModel)

                    send(viewModel, *events.toTypedArray())

                    assertHeld(viewModel, field = NOTHING, caption = typed, isOpen = true)
                }
            }

        @Test
        fun `what opens no preview leaves the text in the field`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)

                send(
                    viewModel,
                    ChatEvent.TakePhoto,
                    ChatEvent.PhotoTaken(taken = false),
                    ChatEvent.SendLocation(DeviceLocation(Location(1.0, 2.0), accuracyMeters = null), SendOptions()),
                    ChatEvent.AttachContact("content://contact"),
                    ChatEvent.OpenPoll,
                    ChatEvent.DismissPoll,
                    ChatEvent.OpenChecklist,
                    ChatEvent.DismissChecklist,
                )

                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `more items keep the caption, and so does a preview of files in place of one of photos`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                send(viewModel, ChatEvent.AttachMedia(listOf("content://b")))
                assertEquals(
                    2,
                    viewModel.state.attachPreview
                        ?.items
                        ?.size,
                )
                assertHeld(viewModel, field = NOTHING, caption = changed, isOpen = true)

                send(viewModel, ChatEvent.AttachFiles(listOf("content://c")))
                assertEquals(AttachmentKind.Document, viewModel.state.attachPreview?.kind)
                assertHeld(viewModel, field = NOTHING, caption = changed, isOpen = true)
            }

        @Test
        fun `files shared from another app leave the text in the field, and take their caption with them`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, ChatEvent.Started)

                shareInbox.deliver(ADA, SharedContent(text("Holidays"), persistentListOf(PHOTO), AttachmentKind.Media))
                runCurrent()
                assertHeld(viewModel, field = typed, caption = text("Holidays"), isOpen = true)

                send(viewModel, ChatEvent.DismissAttachments)
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `a text too long for a caption stays in the field, counted in characters as Telegram does`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                val fits = text("👋".repeat(10))
                val tooLong = text("👋".repeat(11))
                val viewModel = privateChat()

                write(viewModel, fits)
                send(viewModel, GALLERY)
                assertHeld(viewModel, field = NOTHING, caption = fits, isOpen = true)

                send(viewModel, ChatEvent.DismissAttachments)
                write(viewModel, tooLong)
                send(viewModel, GALLERY)
                assertHeld(viewModel, field = tooLong, caption = NOTHING, isOpen = true)
            }

        @Test
        fun `a caption written beside a text too long for one is not lost`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                val viewModel = privateChat()
                write(viewModel, text("Longer than that"))
                send(viewModel, GALLERY)
                changeCaption(viewModel, "The lake")
                waitForDraftSave()
                assertEquals(text("Longer than that\nThe lake"), kept.formatted)

                send(viewModel, ChatEvent.DismissAttachments)

                assertHeld(viewModel, field = text("Longer than that\nThe lake"), caption = NOTHING, isOpen = false)
            }

        @Test
        fun `the caption's custom emoji are loaded, also after process death`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                customEmoji.loads.clear()

                restarted(viewModel, savedState)
                advanceTimeBy(ChatComposer.DRAFT_SAVE_DELAY_MILLIS)

                assertEquals(listOf(setOf(WAVE)), customEmoji.loads)
            }
    }

    @Nested
    inner class BackToTheField {
        @Test
        fun `a dismissed preview gives back the caption as it is by then, with the text's link preview choice`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                send(viewModel, ChatEvent.DismissAttachments)
                assertHeld(viewModel, field = changed, caption = NOTHING, isOpen = false)

                send(viewModel, ChatEvent.Send())
                assertEquals(changed, messages.sent.single().second)
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `a preview whose last item is removed, or whose items all fail, gives the text back`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                send(viewModel, ChatEvent.RemoveAttachment(checkNotNull(viewModel.state.attachPreview).items[0].key))
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)

                attachments.onPrepare = { _, _ -> Outcome.Failure(DomainError.FileUnavailable) }
                send(viewModel, ChatEvent.AttachMedia(listOf(PHOTO, "content://b")))
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `a caption emptied in the preview comes back empty, and the draft goes`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)
                viewModel.attachCaption.setContent(NOTHING)

                send(viewModel, ChatEvent.DismissAttachments)
                waitForDraftSave()

                assertHeld(viewModel, field = NOTHING, caption = NOTHING, isOpen = false)
                assertNull(kept)
            }

        @Test
        fun `a text shared into the chat meanwhile stays with the caption that comes back`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel, text("Mine"))
                send(viewModel, ChatEvent.Started, GALLERY)
                shareInbox.deliver(ADA, SharedContent(text("Shared")))
                runCurrent()

                send(viewModel, ChatEvent.DismissAttachments)

                assertHeld(viewModel, field = text("Shared\nMine"), caption = NOTHING, isOpen = false)
            }

        @Test
        fun `a topic, which has no draft, lends and gets back its text too`() =
            runViewModelTest {
                val viewModel = viewModel(handle = savedState, topic = MessageTopic.Thread(1))
                write(viewModel)
                send(viewModel, GALLERY)
                assertEquals(typed, viewModel.attachCaption.content)

                send(viewModel, ChatEvent.DismissAttachments)

                assertEquals(typed, viewModel.composerText.content)
                assertEquals(emptyList<Any>(), messages.drafts)
            }
    }

    @Nested
    inner class TheDraft {
        @Test
        fun `it follows the caption while the preview is open, and never fills the field`() =
            runViewModelTest {
                val viewModel = privateChat(draft(replyTo = ReplyTarget(1)))
                send(viewModel, GALLERY)
                waitForDraftSave()
                assertEquals(typed, kept.formatted)

                val changed = changeCaption(viewModel)
                waitForDraftSave()

                assertEquals(draft(changed, replyTo = ReplyTarget(1)), kept)
                assertHeld(viewModel, field = NOTHING, caption = changed, isOpen = true)
            }

        @Test
        fun `the app swiped away with the preview open, the chat opens with the caption in its field`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                val reopened = restarted(viewModel, handle = null)

                assertHeld(reopened, field = changed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `another device's draft waits while the preview is open`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)

                chats.setChats(chat(draft = draft(text("From my tablet"))))
                runCurrent()
                assertHeld(viewModel, field = NOTHING, caption = typed, isOpen = true)

                send(viewModel, ChatEvent.DismissAttachments)
                waitForDraftSave()
                assertEquals(typed, viewModel.composerText.content)
                assertEquals(typed, kept.formatted)
            }

        @Test
        fun `it stays until Telegram took the message, then goes`() =
            runViewModelTest {
                val answer = CompletableDeferred<Outcome<Unit>>()
                attachments.onSend = { answer.await() }
                val viewModel = privateChat(draft(replyTo = ReplyTarget(1)))
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                send(viewModel, ChatEvent.SendAttachments())
                waitForDraftSave()
                assertEquals(changed, attachments.sent.single().caption)
                assertEquals(draft(changed, replyTo = ReplyTarget(1)), kept)
                assertHeld(viewModel, field = NOTHING, caption = NOTHING, isOpen = false)

                answer.complete(Outcome.Success(Unit))
                runCurrent()
                assertNull(kept)
                assertHeld(viewModel, field = NOTHING, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `it goes too when Telegram takes the message after the chat was left, unless it is another by then`() =
            runViewModelTest {
                listOf(null, draft(text("Something new"))).forEach { later ->
                    val answer = CompletableDeferred<Outcome<Unit>>()
                    attachments.onSend = { answer.await() }
                    val viewModel = privateChat(draft(), SavedStateHandle())
                    send(viewModel, GALLERY, ChatEvent.SendAttachments())
                    clear(viewModel)
                    assertEquals(typed, kept.formatted)
                    if (later != null) {
                        kept = later
                        chats.setChats(chat(draft = later))
                    }

                    answer.complete(Outcome.Success(Unit))
                    runCurrent()

                    assertEquals(later, kept)
                }
            }

        @Test
        fun `it goes when Telegram takes the message during an edit, which gives back an empty field`() =
            runViewModelTest {
                val answer = CompletableDeferred<Outcome<Unit>>()
                attachments.onSend = { answer.await() }
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY, ChatEvent.SendAttachments())
                send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))

                answer.complete(Outcome.Success(Unit))
                runCurrent()
                send(viewModel, ChatEvent.CancelEdit)

                assertNull(kept)
                assertEquals(NOTHING, viewModel.composerText.content)
            }

        @Test
        fun `a message written while the preview is on its way is the draft from then on`() =
            runViewModelTest {
                val answer = CompletableDeferred<Outcome<Unit>>()
                attachments.onSend = { answer.await() }
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY, ChatEvent.SendAttachments())
                write(viewModel, text("And another"))
                waitForDraftSave()
                assertEquals(draft(text("And another"), options = null), kept)

                answer.complete(Outcome.Success(Unit))
                waitForDraftSave()

                assertEquals(text("And another"), kept.formatted)
                assertEquals(text("And another"), viewModel.composerText.content)
            }

        @Test
        fun `a GIF's caption is the draft no longer once it is sent`() =
            runViewModelTest {
                val gif = Animation(2, 320, 240, "video/mp4", minithumbnail = null, thumbnail = null, FileRef(10, 100))
                val viewModel = privateChat(draft())

                send(viewModel, ChatEvent.SendAnimation(gif))

                assertEquals(typed, attachments.animationCaptions.single().first)
                assertNull(kept)
            }
    }

    @Nested
    inner class Refused {
        /** A chat whose photo with [typed], replying to message 1, Telegram refuses once [answer] is completed. */
        private fun TestScope.sending(answer: CompletableDeferred<Unit>): ChatViewModel {
            attachments.onSend = { answer.await().let { Outcome.Failure(DomainError.SendingNotAllowed) } }
            val viewModel = privateChat(draft(replyTo = ReplyTarget(1)))
            send(viewModel, GALLERY, ChatEvent.SendAttachments())
            assertHeld(viewModel, field = NOTHING, caption = NOTHING, isOpen = false)
            return viewModel
        }

        @Test
        fun `the caption comes back into the field with its reply and link preview choice, and stays the draft`() =
            runViewModelTest {
                val answer = CompletableDeferred<Unit>()
                val viewModel = sending(answer)

                answer.complete(Unit)
                waitForDraftSave()
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
                assertEquals(1L, viewModel.replyTo)
                assertEquals(draft(replyTo = ReplyTarget(1)), kept)

                send(viewModel, ChatEvent.Send())
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `it does not replace what was written meanwhile`() =
            runViewModelTest {
                val answer = CompletableDeferred<Unit>()
                val viewModel = sending(answer)
                write(viewModel, text("Something new"))

                answer.complete(Unit)
                runCurrent()

                assertEquals(text("Something new"), viewModel.composerText.content)
            }

        @Test
        fun `it waits for the end of an edit begun meanwhile`() =
            runViewModelTest {
                val answer = CompletableDeferred<Unit>()
                val viewModel = sending(answer)
                send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))
                val edited = viewModel.composerText.content

                answer.complete(Unit)
                runCurrent()
                assertEquals(edited, viewModel.composerText.content)

                send(viewModel, ChatEvent.CancelEdit)
                assertEquals(typed, viewModel.composerText.content)
                assertEquals(1L, viewModel.replyTo)
            }

        @Test
        fun `the text beside it, too long for a caption, keeps it`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                attachments.onSend = { Outcome.Failure(DomainError.SendingNotAllowed) }
                val viewModel = privateChat()
                write(viewModel, text("Longer than that"))
                send(viewModel, GALLERY)
                changeCaption(viewModel, "The lake")

                send(viewModel, ChatEvent.SendAttachments())

                assertEquals(text("The lake"), attachments.sent.single().caption)
                assertEquals(text("Longer than that\nThe lake"), viewModel.composerText.content)
            }
    }

    @Nested
    inner class ProcessDeath {
        @Test
        fun `the caption stays in the preview, not in the field too, and comes back when it is dismissed`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                val restored = restarted(viewModel, savedState)
                assertHeld(restored, field = NOTHING, caption = changed, isOpen = true)

                send(restored, ChatEvent.DismissAttachments)
                assertHeld(restored, field = changed, caption = NOTHING, isOpen = false)
                send(restored, ChatEvent.Send())
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `the text comes back when nothing picked was ready`() =
            runViewModelTest {
                attachments.onPrepare = { _, _ -> CompletableDeferred<Nothing>().await() }
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                val restored = restarted(viewModel, savedState)

                assertHeld(restored, field = changed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `behind the camera, the text is in the field until the photo comes`() =
            runViewModelTest {
                listOf(true, false).forEach { taken ->
                    val handle = SavedStateHandle()
                    val viewModel = privateChat(handle = handle)
                    write(viewModel)
                    send(viewModel, ChatEvent.TakePhoto)

                    val restored = restarted(viewModel, handle)
                    assertHeld(restored, field = typed, caption = NOTHING, isOpen = false)
                    send(restored, ChatEvent.PhotoTaken(taken))

                    if (taken) {
                        assertHeld(restored, field = NOTHING, caption = typed, isOpen = true)
                    } else {
                        assertHeld(restored, field = typed, caption = NOTHING, isOpen = false)
                    }
                }
            }

        @Test
        fun `a caption on its way is the draft, which fills the field again`() =
            runViewModelTest {
                attachments.onSend = { CompletableDeferred<Nothing>().await() }
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY, ChatEvent.SendAttachments())

                val restored = restarted(viewModel, savedState)

                assertHeld(restored, field = typed, caption = NOTHING, isOpen = false)
            }
    }

    private companion object {
        const val WAVE = 77L
        const val PHOTO = "content://a"
        val GALLERY = ChatEvent.AttachMedia(listOf(PHOTO))
        val NOTHING = FormattedText.Empty
    }
}
