package dev.kyralabs.pingogram.feature.chat.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.chat.ui.composer.ContentGrant
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * What the keyboard inserts into the composer ([ChatEvent.KeyboardFiles], design choice A1): a sticker, a PNG or WebP
 * with transparent pixels, is sent at once as a sticker with the composer's reply; an opaque one (a screenshot), a GIF
 * or a photo opens in the attach preview, copied at once. The keyboard's grant is held until the copy is made, then
 * released, also when the preview closes first.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeyboardFilesTest : ChatViewModelHarness() {
    private var releases = 0

    private val grant = ContentGrant { releases++ }

    private fun TestScope.privateChat(replyTo: Long? = null): ChatViewModel {
        val draft = replyTo?.let { ChatDraft(DraftContent.Text(FormattedText.Empty), 0, ReplyTarget(it)) }
        chats.setChats(chat(draft = draft))
        messages.setHistory(ADA, history(message(1)))
        return viewModel()
    }

    private fun keyboard(
        uri: String,
        route: ReceivedRoute,
        isMedia: Boolean = true,
    ) = ChatEvent.KeyboardFiles(listOf(uri), isMedia, route, grant)

    @Test
    fun `a keyboard's sticker with transparent pixels is sent at once as a sticker, with the composer's reply`() =
        runViewModelTest {
            attachments.stickerImages += STICKER
            val viewModel = privateChat(replyTo = 1)

            send(viewModel, keyboard(STICKER, ReceivedRoute.Sticker))

            assertEquals(listOf(Triple(STICKER, SendOptions(), 1L)), attachments.sentStickerImages)
            assertNull(viewModel.state.attachPreview)
            assertEquals(listOf<Pair<String, AttachmentKind>>(), attachments.prepared)
            assertEquals(1, releases)
        }

    @Test
    fun `a refused keyboard sticker shows the error, and its grant is released`() =
        runViewModelTest {
            attachments.stickerImages += STICKER
            attachments.stickerImageResult = Outcome.Failure(DomainError.FloodWait(30))
            val viewModel = privateChat()

            viewModel.effects.test {
                send(viewModel, keyboard(STICKER, ReceivedRoute.Sticker))

                assertEquals(ChatEffect.ShowError(DomainError.FloodWait(30)), awaitItem())
            }
            assertEquals(1, releases)
        }

    @Test
    fun `an opaque image from the keyboard opens the preview, its grant held until it is copied`() =
        runViewModelTest {
            val copied = CompletableDeferred<Outcome<Attachment>>()
            attachments.onPrepare = { _, _ -> copied.await() }
            val viewModel = privateChat()

            send(viewModel, keyboard(SCREENSHOT, ReceivedRoute.Sticker))
            assertEquals(listOf(SCREENSHOT), attachments.checkedImages)
            assertEquals(listOf(SCREENSHOT to AttachmentKind.Media), attachments.prepared)
            assertEquals(0, releases)
            copied.complete(Outcome.Success(photo(SCREENSHOT)))
            runCurrent()

            assertEquals(1, releases)
            assertEquals(listOf<Any>(), attachments.sentStickerImages)
            assertEquals(true, viewModel.state.attachPreview?.isReady)
        }

    @Test
    fun `a keyboard's GIF opens the preview without a transparency check, and without the original-quality offer`() =
        runViewModelTest {
            val viewModel = privateChat()

            send(viewModel, keyboard(GIF, ReceivedRoute.Preview))

            assertEquals(listOf<String>(), attachments.checkedImages)
            assertEquals(listOf(GIF to AttachmentKind.Media), attachments.prepared)
            assertEquals(false, viewModel.state.attachPreview?.offersOriginal)
            assertEquals(1, releases)
        }

    @Test
    fun `closing the preview before the copy is made releases the grant`() =
        runViewModelTest {
            attachments.onPrepare = { _, _ -> CompletableDeferred<Outcome<Attachment>>().await() }
            val viewModel = privateChat()

            send(viewModel, keyboard(GIF, ReceivedRoute.Preview))
            assertEquals(0, releases)
            send(viewModel, ChatEvent.DismissAttachments)

            assertEquals(1, releases)
            assertNull(viewModel.state.attachPreview)
        }

    private companion object {
        const val STICKER = "content://keyboard/sticker.png"
        const val SCREENSHOT = "content://keyboard/screenshot.png"
        const val GIF = "content://keyboard/cat.gif"
    }
}
