package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.FORUM_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumTopic
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.supergroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkPreview
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkStrip
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The link preview of a text that is lent to the attach preview as its caption: its strip does not show over the
 * empty field, and what the user chose for it comes back with the text.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatCaptionLinkPreviewTest : TextAsCaptionHarness() {
    private val link = "https://example.com/a"
    private val other = "https://example.com/b"
    private val withLink = text("see $link")
    private val above = LinkPreviewOptions(url = link, showAboveText = true, forceLargeMedia = true)
    private val strip = ComposerLinkStrip("Example", "Bread")
    private val pages =
        FakeLinkPreviewRepository().apply {
            listOf(link, other).forEach { previews[it] = page(it) }
            linkPreviews = this
        }

    private fun page(url: String) =
        LinkPreview(
            url,
            "example.com",
            "Example",
            "Bread",
            text(""),
            null,
            showLargeMedia = false,
            showAboveText = false,
        )

    private val ChatViewModel.strip get() = (state.composer as ComposerUiState.Available).linkPreview

    private fun TestScope.waitForPreview() {
        settle()
        advanceTimeBy(ComposerLinkPreview.PAUSE_MILLIS)
        runCurrent()
    }

    /** A chat whose field holds [withLink] with its strip, or without it once [removed]. */
    private fun TestScope.withStrip(removed: Boolean): ChatViewModel {
        val viewModel = privateChat()
        write(viewModel, withLink)
        waitForPreview()
        assertEquals(strip, viewModel.strip)
        if (removed) send(viewModel, ReplyEvent.RemoveLinkPreview)
        return viewModel
    }

    @Test
    fun `the strip goes with the text, and comes back with it`() =
        runViewModelTest {
            val viewModel = withStrip(removed = false)

            send(viewModel, GALLERY)
            assertNull(viewModel.strip)
            waitForPreview()
            assertNull(viewModel.strip)

            send(viewModel, ChatEvent.DismissAttachments)
            waitForPreview()
            assertEquals(strip, viewModel.strip)
        }

    @Test
    fun `an answer that arrives once the text is the caption brings no strip over the empty field`() =
        runViewModelTest {
            val gate = CompletableDeferred<Unit>().also { pages.gate = it }
            val viewModel = privateChat()
            write(viewModel, withLink)
            waitForPreview()
            assertEquals(listOf(withLink.text), pages.asked)

            send(viewModel, GALLERY)
            gate.complete(Unit)
            waitForPreview()

            assertNull(viewModel.strip)
            assertHeld(viewModel, field = NOTHING, caption = withLink, isOpen = true)
            assertEquals(1, pages.cancelled)
        }

    @Test
    fun `a link typed just before, or changed in the caption, is not asked about while the preview is open`() =
        runViewModelTest {
            val viewModel = privateChat()
            write(viewModel, withLink)
            send(viewModel, GALLERY)
            waitForPreview()
            viewModel.attachCaption.setContent(text("see $other"))
            waitForPreview()
            assertEquals(emptyList<String>(), pages.asked)
            assertNull(viewModel.strip)

            send(viewModel, ChatEvent.DismissAttachments)
            waitForPreview()

            assertEquals(listOf("see $other"), pages.asked)
            assertEquals(strip, viewModel.strip)
        }

    @Test
    fun `a removed preview stays removed in the draft, and when the text is back`() =
        runViewModelTest {
            val viewModel = withStrip(removed = true)
            send(viewModel, GALLERY)
            changeCaption(viewModel, " from the lake")
            waitForDraftSave()
            assertEquals(noPreview, kept.options)

            send(viewModel, ChatEvent.DismissAttachments)
            waitForPreview()
            assertNull(viewModel.strip)
            send(viewModel, ChatEvent.Send())

            assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
        }

    @Test
    fun `a preview removed for a link the caption replaced shows for the new one`() =
        runViewModelTest {
            val viewModel = withStrip(removed = true)
            send(viewModel, GALLERY)
            viewModel.attachCaption.setContent(text("see $other"))

            send(viewModel, ChatEvent.DismissAttachments)
            waitForPreview()

            assertEquals(strip, viewModel.strip)
        }

    @Test
    fun `a caption emptied in the preview, or sent, leaves nothing of the choice for the next text`() =
        runViewModelTest {
            val viewModel = withStrip(removed = true)
            send(viewModel, GALLERY)
            viewModel.attachCaption.setContent(NOTHING)
            settle()
            send(viewModel, ChatEvent.DismissAttachments)
            write(viewModel, withLink)
            waitForPreview()
            assertEquals(strip, viewModel.strip)

            send(viewModel, ReplyEvent.RemoveLinkPreview, GALLERY)
            settle()
            send(viewModel, ChatEvent.SendAttachments())
            write(viewModel, withLink)
            waitForPreview()
            assertEquals(strip, viewModel.strip)
        }

    @Test
    fun `a refused caption comes back without its removed preview`() =
        runViewModelTest {
            val answer = CompletableDeferred<Outcome<Unit>>()
            attachments.onSend = { answer.await() }
            val viewModel = withStrip(removed = true)
            send(viewModel, GALLERY, ChatEvent.SendAttachments())
            waitForPreview()

            answer.complete(Outcome.Failure(DomainError.SendingNotAllowed))
            waitForPreview()

            assertEquals(withLink, viewModel.composerText.content)
            assertNull(viewModel.strip)
            send(viewModel, ChatEvent.Send())
            assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
        }

    @Test
    fun `refused after the chat was left, the draft keeps the choice`() =
        runViewModelTest {
            val answer = CompletableDeferred<Outcome<Unit>>()
            attachments.onSend = { answer.await() }
            val viewModel = withStrip(removed = true)
            send(viewModel, GALLERY, ChatEvent.SendAttachments())
            clear(viewModel)

            answer.complete(Outcome.Failure(DomainError.SendingNotAllowed))
            runCurrent()

            assertEquals(draft(withLink, noPreview), kept)
        }

    @Test
    fun `after process death with the preview open, the text comes back with its choice`() =
        runViewModelTest {
            listOf(noPreview, above).forEach { chosen ->
                messages.sentPreviews.clear()
                val handle = SavedStateHandle()
                val viewModel = privateChat(draft(withLink, chosen), handle)
                waitForPreview()
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel, " from the lake")

                val restored = restarted(viewModel, handle)
                waitForPreview()
                assertNull(restored.strip)
                assertHeld(restored, field = NOTHING, caption = changed, isOpen = true)

                send(restored, ChatEvent.DismissAttachments)
                waitForPreview()
                assertEquals(strip.takeUnless { chosen.isDisabled }, restored.strip)
                send(restored, ChatEvent.Send())
                assertEquals(listOf<LinkPreviewOptions?>(chosen), messages.sentPreviews)
            }
        }

    @Test
    fun `after process death in a topic, which has no draft, a removed preview stays removed`() =
        runViewModelTest {
            val topic = MessageTopic.Forum(TOPIC)
            chats.setChats(forumChat)
            groups.supergroupMap.value = mapOf(SUPERGROUP_ID to supergroup(10, isChannel = false, isForum = true))
            forumTopics.setTopics(FORUM_CHAT, forumTopic(TOPIC))
            messages.setHistory(FORUM_CHAT, history(message(1, chatId = FORUM_CHAT)))
            val viewModel = viewModel(FORUM_CHAT, handle = savedState, topic = topic)
            write(viewModel, withLink)
            waitForPreview()
            assertEquals(strip, viewModel.strip)
            send(viewModel, ReplyEvent.RemoveLinkPreview, GALLERY)
            waitForPreview()

            val saved = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
            val restored = viewModel(FORUM_CHAT, handle = saved, topic = topic)
            waitForPreview()
            send(restored, ChatEvent.DismissAttachments)
            waitForPreview()

            assertEquals(withLink, restored.composerText.content)
            assertNull(restored.strip)
            send(restored, ChatEvent.Send())
            assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
        }

    @Test
    fun `a text too long for a caption stays in the field with its strip and its choice`() =
        runViewModelTest {
            attachments.captionLengthMax.value = 5
            val viewModel = withStrip(removed = false)
            send(viewModel, GALLERY)
            waitForPreview()
            assertEquals(strip, viewModel.strip)

            send(viewModel, ChatEvent.DismissAttachments, ReplyEvent.RemoveLinkPreview, GALLERY)
            changeCaption(viewModel, "Hi")
            send(viewModel, ChatEvent.DismissAttachments)
            waitForDraftSave()

            assertEquals(draft(text("${withLink.text}\nHi"), noPreview), kept)
        }

    private companion object {
        const val TOPIC = 5
    }
}
