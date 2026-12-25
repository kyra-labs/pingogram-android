package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.text.TextRange
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.composer.CaptionPlace
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkPreview
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * A caption Telegram refuses once something new is in the composer: it goes below that text, on a line of its own,
 * and takes nothing from it: not the cursor, the reply or the link preview choice.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatRefusedCaptionTest : TextAsCaptionHarness() {
    private val newer =
        FormattedText(
            "Good 👋 morning",
            persistentListOf(
                TextEntity(5, 2, TextEntityType.CustomEmoji(WAVE + 1)),
                TextEntity(8, 7, TextEntityType.Italic),
            ),
        )

    /** [newer], a line break, then [typed], each with its own formatting. */
    private val both =
        FormattedText(
            "Good 👋 morning\nHello 👋 https://example.com",
            persistentListOf(
                TextEntity(5, 2, TextEntityType.CustomEmoji(WAVE + 1)),
                TextEntity(8, 7, TextEntityType.Italic),
                TextEntity(16, 5, TextEntityType.Bold),
                TextEntity(22, 2, TextEntityType.CustomEmoji(WAVE)),
            ),
        )
    private val refusal = DomainError.SendingNotAllowed
    private val answers = ArrayDeque<CompletableDeferred<Unit>>()

    init {
        linkPreviews = FakeLinkPreviewRepository().apply { previews[LINK] = PAGE }
        attachments.onSend = {
            val answer = CompletableDeferred<Unit>().also(answers::addLast)
            answer.await()
            Outcome.Failure(refusal)
        }
    }

    /** A chat whose photo with the caption [draft] keeps is on its way, the field empty. */
    private fun TestScope.sending(
        draft: ChatDraftOf = ChatDraftOf(),
        handle: SavedStateHandle = SavedStateHandle(),
    ): ChatViewModel {
        val viewModel = privateChat(draft(draft.text, draft.options, draft.replyTo), handle)
        send(viewModel, GALLERY, ChatEvent.SendAttachments())
        settle()
        assertEquals(NOTHING, viewModel.composerText.content)
        return viewModel
    }

    /** The next photo is refused, which the snackbar says with where the caption is. */
    private suspend fun TestScope.assertRefusalSays(
        viewModel: ChatViewModel,
        place: CaptionPlace?,
        refuse: () -> Unit = ::refuseNextOf,
    ) = viewModel.effects.test {
        refuse()
        runCurrent()
        var effect = awaitItem()
        while (effect == ChatEffect.FocusComposer) effect = awaitItem()
        assertEquals(ChatEffect.ShowError(refusal, place), effect)
    }

    private fun refuseNextOf() {
        answers.removeFirst().complete(Unit)
    }

    private fun TestScope.refuseNext() {
        refuseNextOf()
        runCurrent()
    }

    private fun TestScope.lookAtLinks() {
        settle()
        advanceTimeBy(ComposerLinkPreview.PAUSE_MILLIS)
        runCurrent()
    }

    private fun ChatViewModel.select(selection: TextRange) = composerText.state.edit { this.selection = selection }

    @Nested
    inner class InTheField {
        @Test
        fun `it goes below the new text, both with their formatting, and into the draft`() =
            runViewModelTest {
                val viewModel = sending()
                write(viewModel, newer)

                assertRefusalSays(viewModel, CaptionPlace.BelowText)
                assertEquals(both, viewModel.composerText.content)
                waitForDraftSave()
                assertEquals(both, kept.formatted)
            }

        @Test
        fun `the cursor stays in the middle of the text, and a selection as it was made`() =
            runViewModelTest {
                for (selection in listOf(TextRange(4), TextRange(15, 8), TextRange(newer.text.length))) {
                    val viewModel = sending()
                    write(viewModel, newer)
                    viewModel.select(selection)

                    refuseNext()

                    assertEquals(both, viewModel.composerText.content)
                    assertEquals(selection, viewModel.composerText.state.selection)
                    clear(viewModel)
                }
            }

        @Test
        fun `a field with only white space takes it alone, with its link preview choice`() =
            runViewModelTest {
                val viewModel = sending()
                write(viewModel, text(" \n "))

                assertRefusalSays(viewModel, place = null)
                assertEquals(typed, viewModel.composerText.content)
                send(viewModel, ChatEvent.Send())
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `two refusals in a row go below it in their order`() =
            runViewModelTest {
                val viewModel = sending()
                write(viewModel, text("Second"))
                send(viewModel, GALLERY, ChatEvent.SendAttachments())
                write(viewModel, text("Third"))

                answers.forEach { it.complete(Unit) }
                runCurrent()

                assertEquals("Third\n${typed.text}\nSecond", viewModel.composerText.content.text)
                waitForDraftSave()
                assertEquals("Third\n${typed.text}\nSecond", kept.formatted?.text)
            }

        @Test
        fun `a GIF's caption goes below the new text too`() =
            runViewModelTest {
                val answer = CompletableDeferred<Unit>()
                attachments.onSendAnimation = { answer.await().let { Outcome.Failure(refusal) } }
                val viewModel = privateChat(draft())
                send(viewModel, ChatEvent.SendAnimation(GIF))
                write(viewModel, newer)

                assertRefusalSays(viewModel, CaptionPlace.BelowText) { answer.complete(Unit) }
                assertEquals(both, viewModel.composerText.content)
            }

        @Test
        fun `the field's reply stays, and the caption's comes back where there is none`() =
            runViewModelTest {
                for ((newReply, expected) in listOf(2L to 2L, null to 1L)) {
                    val viewModel = sending(ChatDraftOf(replyTo = ReplyTarget(1)))
                    write(viewModel, newer)
                    newReply?.let { send(viewModel, ChatEvent.Reply(it)) }

                    refuseNext()

                    assertEquals(expected, viewModel.replyTo)
                    clear(viewModel)
                }
            }
    }

    @Nested
    inner class TheLinkPreview {
        /** The options the joined text is sent with, the caption's link [LINK] with [ofCaption]. */
        private fun TestScope.sentWith(
            ofCaption: LinkPreviewOptions?,
            newText: FormattedText,
            looksAtLinks: Boolean = true,
        ): LinkPreviewOptions? {
            val viewModel = sending(ChatDraftOf(text("see $LINK"), ofCaption))
            write(viewModel, newText)
            if (looksAtLinks) lookAtLinks()
            refuseNext()
            lookAtLinks()
            waitForDraftSave()
            val saved = kept.options
            send(viewModel, ChatEvent.Send())
            assertEquals(saved, messages.sentPreviews.last())
            clear(viewModel)
            return saved
        }

        @Test
        fun `a removed preview stays removed when the caption's link is the first`() =
            runViewModelTest {
                assertEquals(noPreview, sentWith(noPreview, text("No link")))
                assertEquals(noPreview, sentWith(noPreview, text("No link"), looksAtLinks = false))
                assertEquals(null, sentWith(null, text("No link")))
            }

        @Test
        fun `the new text's link keeps its own preview`() =
            runViewModelTest {
                assertEquals(null, sentWith(noPreview, text("https://example.com/new")))
                assertEquals(null, sentWith(noPreview, text("https://example.com/new"), looksAtLinks = false))
            }

        @Test
        fun `the second of two refused captions has the first link, its removed preview stays removed`() =
            runViewModelTest {
                val viewModel = sending(ChatDraftOf(text("First"), null))
                write(viewModel, text("see $LINK"))
                lookAtLinks()
                send(viewModel, ReplyEvent.RemoveLinkPreview, GALLERY, ChatEvent.SendAttachments())
                write(viewModel, text("Third"))

                answers.forEach { it.complete(Unit) }
                waitForDraftSave()

                assertEquals(draft(text("Third\nFirst\nsee $LINK")), kept)
            }
    }

    @Nested
    inner class DuringAnEdit {
        /** An edit of message 2 begun with [newer] in the field, or nothing, while the photo is on its way. */
        private fun TestScope.editing(
            new: FormattedText?,
            replyTo: Long? = null,
            handle: SavedStateHandle = SavedStateHandle(),
        ): ChatViewModel {
            val viewModel = sending(ChatDraftOf(replyTo = ReplyTarget(1)), handle)
            new?.let { write(viewModel, it) }
            replyTo?.let { send(viewModel, ChatEvent.Reply(it)) }
            send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))
            return viewModel
        }

        @Test
        fun `the edit stays as it is, and the caption is below the text when it ends`() =
            runViewModelTest {
                val viewModel = editing(newer, replyTo = 2)
                viewModel.select(TextRange(1))
                val edited = viewModel.composerText.content

                assertRefusalSays(viewModel, CaptionPlace.BehindEdit)
                assertEquals(edited, viewModel.composerText.content)
                assertEquals(TextRange(1), viewModel.composerText.state.selection)

                send(viewModel, ChatEvent.CancelEdit)
                assertEquals(both, viewModel.composerText.content)
                assertEquals(2L, viewModel.replyTo)
                send(viewModel, ChatEvent.Send())
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `its reply comes back after the edit where the text had none`() =
            runViewModelTest {
                val viewModel = editing(newer)
                refuseNext()

                send(viewModel, ChatEvent.CancelEdit)

                assertEquals(both, viewModel.composerText.content)
                assertEquals(1L, viewModel.replyTo)
            }

        @Test
        fun `it comes back once where nothing new was written, also below a reply begun meanwhile`() =
            runViewModelTest {
                for ((newReply, expected) in listOf(null to 1L, 2L to 2L)) {
                    val viewModel = editing(new = null, newReply)
                    refuseNext()

                    send(viewModel, ChatEvent.CancelEdit)

                    assertEquals(typed, viewModel.composerText.content)
                    assertEquals(expected, viewModel.replyTo)
                    clear(viewModel)
                }
            }

        @Test
        fun `two refusals during one edit are both there after it`() =
            runViewModelTest {
                val viewModel = sending()
                write(viewModel, text("Second"))
                send(viewModel, GALLERY, ChatEvent.SendAttachments())
                write(viewModel, text("Third"))
                send(viewModel, ChatEvent.ShowMessageActions(2), ChatEvent.Edit(2))

                answers.forEach { it.complete(Unit) }
                runCurrent()
                send(viewModel, ChatEvent.CancelEdit)

                assertEquals("Third\n${typed.text}\nSecond", viewModel.composerText.content.text)
                waitForDraftSave()
                assertEquals(noPreview, kept.options)
            }

        @Test
        fun `it survives the process, whether the edit does or not`() =
            runViewModelTest {
                for (keepsState in listOf(true, false)) {
                    val handle = SavedStateHandle()
                    val viewModel = editing(newer, handle = handle)
                    refuseNext()

                    val reopened = restarted(viewModel, handle.takeIf { keepsState })
                    send(reopened, ChatEvent.CancelEdit)

                    assertEquals(both, reopened.composerText.content)
                    clear(reopened)
                }
            }
    }

    @Nested
    inner class DuringThePreview {
        /** The preview open with [newer] as its caption, a photo sent before it refused. */
        private fun TestScope.refusedBehindPreview(handle: SavedStateHandle = SavedStateHandle()): ChatViewModel {
            val viewModel = sending(handle = handle)
            write(viewModel, newer)
            send(viewModel, GALLERY)
            refuseNext()
            settle()
            assertHeld(viewModel, field = NOTHING, caption = newer, isOpen = true)
            waitForDraftSave()
            assertEquals(both, kept.formatted)
            return viewModel
        }

        @Test
        fun `it is below the text once the preview is dismissed`() =
            runViewModelTest {
                val viewModel = refusedBehindPreview()

                send(viewModel, ChatEvent.DismissAttachments)
                settle()

                assertHeld(viewModel, field = both, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `it is in the field alone once the preview is sent`() =
            runViewModelTest {
                val viewModel = refusedBehindPreview()

                send(viewModel, ChatEvent.SendAttachments())
                settle()

                assertEquals(newer, attachments.sent.last().caption)
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `it survives the process with its removed preview, whether the open preview does or not`() =
            runViewModelTest {
                for (keepsState in listOf(true, false)) {
                    val handle = SavedStateHandle()
                    val reopened = restarted(refusedBehindPreview(handle), handle.takeIf { keepsState })
                    send(reopened, ChatEvent.DismissAttachments)
                    lookAtLinks()

                    assertHeld(reopened, field = both, caption = NOTHING, isOpen = false)
                    send(reopened, ChatEvent.Send())
                    assertEquals(noPreview, messages.sentPreviews.last())
                    clear(reopened)
                }
            }
    }

    /** What the draft that becomes the caption holds. */
    private inner class ChatDraftOf(
        val text: FormattedText = typed,
        val options: LinkPreviewOptions? = noPreview,
        val replyTo: ReplyTarget? = null,
    )

    private companion object {
        const val LINK = "https://example.com/caption"
        val PAGE =
            LinkPreview(
                LINK,
                "example.com",
                "Example",
                "Bread",
                text(""),
                null,
                showLargeMedia = false,
                showAboveText = false,
            )
        val GIF = Animation(2, 320, 240, "video/mp4", minithumbnail = null, thumbnail = null, FileRef(10, 100))
    }
}
