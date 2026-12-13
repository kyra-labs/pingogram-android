package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.attachment.FakeContentSource
import dev.kyralabs.pingogram.core.data.attachment.FakeMediaProcessor
import dev.kyralabs.pingogram.core.data.attachment.ImageInfo
import dev.kyralabs.pingogram.core.data.attachment.Orientation
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** What [TdlibAttachmentRepository.sendStickerImage] sends for an image a keyboard commits as a sticker. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibStickerImageTest {
    @TempDir
    lateinit var cacheDir: File

    private val client = FakeTdlibClient()
    private val content = FakeContentSource()
    private val media = FakeMediaProcessor()
    private val files by lazy { UploadFiles { cacheDir } }

    private fun TestScope.repository() =
        TdlibAttachmentRepository(
            client = client,
            files = files,
            content = content,
            media = media,
            io = StandardTestDispatcher(testScheduler),
            scope = backgroundScope,
        )

    /** A picture a keyboard committed, at [KEYBOARD_IMAGE], that decodes as a 300 × 200 image. */
    private fun keyboardImage() {
        content.add(KEYBOARD_IMAGE, "cat.png", "image/png", bytes = byteArrayOf(1))
        media.images[1] = ImageInfo(300, 200, Orientation.Normal)
    }

    private val TdApi.SendMessage.stickerPath: String
        get() = ((inputMessageContent as TdApi.InputMessageSticker).sticker.sticker as TdApi.InputFileLocal).path

    @Test
    fun `a keyboard's image goes as a sticker of its own, a 512 pixel WebP with its size and no emoji`() =
        runTest {
            client.on(TdApi.SendMessage::class, TdResult.Success(message(id = -1)))
            keyboardImage()

            val result = repository().sendStickerImage(CHAT, KEYBOARD_IMAGE, replyTo = ReplyTarget(7))

            val request = client.sentOf<TdApi.SendMessage>().single()
            val sticker = request.inputMessageContent as TdApi.InputMessageSticker
            assertEquals(Outcome.Success(Unit), result)
            assertEquals("sticker.webp", File(request.stickerPath).name)
            assertTrue(files.isUpload(request.stickerPath) && File(request.stickerPath).exists())
            assertEquals(listOf(512, 341), listOf(sticker.sticker.width, sticker.sticker.height))
            assertNull(sticker.sticker.thumbnail)
            assertEquals("", sticker.emoji)
            assertEquals(CHAT, request.chatId)
            assertEquals(7L, (request.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        }

    @Test
    fun `an image Android cannot decode sends no sticker`() =
        runTest {
            content.add(KEYBOARD_IMAGE, "IMG_2.dng", "image/x-adobe-dng", bytes = byteArrayOf(2))

            val result = repository().sendStickerImage(CHAT, KEYBOARD_IMAGE)

            assertEquals(Outcome.Failure(DomainError.PhotoInvalid), result)
            assertEquals(emptyList<TdApi.SendMessage>(), client.sentOf<TdApi.SendMessage>())
        }

    @Test
    fun `the copy of a sticker TDLib refuses is deleted`() =
        runTest {
            val refusal = TdError(400, "Not enough rights to send stickers to the chat")
            client.on(TdApi.SendMessage::class, TdResult.Failure(refusal))
            keyboardImage()

            val result = repository().sendStickerImage(CHAT, KEYBOARD_IMAGE)
            runCurrent()

            assertTrue(result is Outcome.Failure)
            assertFalse(File(client.sentOf<TdApi.SendMessage>().single().stickerPath).parentFile!!.exists())
        }

    private companion object {
        const val CHAT = 100L
        const val KEYBOARD_IMAGE = "content://keyboard/cat"
    }
}
