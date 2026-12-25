package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** A caption made of the composer's text is the chat's draft until Telegram took the message, and comes back if not. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatCaptionDraftTest : TextAsCaptionHarness() {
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
        fun `a caption on its way stays in it beside a text too long for one, until Telegram answers`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                val both = text("Longer than that\nThe lake")
                for ((result, left) in listOf(
                    Outcome.Success(Unit) to text("Longer than that"),
                    Outcome.Failure(DomainError.SendingNotAllowed) to both,
                )) {
                    val answer = CompletableDeferred<Outcome<Unit>>()
                    attachments.onSend = { answer.await() }
                    val viewModel = privateChat(handle = SavedStateHandle())
                    write(viewModel, text("Longer than that"))
                    send(viewModel, GALLERY)
                    changeCaption(viewModel, "The lake")
                    send(viewModel, ChatEvent.SendAttachments())
                    send(viewModel, ChatEvent.Started, ChatEvent.Stopped)
                    assertEquals(both, kept.formatted)

                    clear(viewModel)
                    answer.complete(result)
                    runCurrent()

                    assertEquals(left, kept.formatted)
                }
            }

        @Test
        fun `it does not come back when an edit ends while the caption is on its way`() =
            runViewModelTest {
                val answer = CompletableDeferred<Outcome<Unit>>()
                attachments.onSend = { answer.await() }
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY, ChatEvent.SendAttachments())
                send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2), ChatEvent.CancelEdit)
                assertEquals(NOTHING, viewModel.composerText.content)

                answer.complete(Outcome.Success(Unit))
                waitForDraftSave()

                assertNull(kept)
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
}
