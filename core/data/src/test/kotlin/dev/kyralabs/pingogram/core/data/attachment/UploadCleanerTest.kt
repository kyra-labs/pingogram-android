package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.closed
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.failedState
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.file
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.pendingState
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateDeleteMessages
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateMessageSendFailed
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateMessageSendSucceeded
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

/** When [UploadCleaner] deletes the copies of files being sent, and when it keeps them. */
@OptIn(ExperimentalCoroutinesApi::class)
class UploadCleanerTest {
    @TempDir
    lateinit var cacheDir: File

    private val client = FakeTdlibClient()
    private val files by lazy { UploadFiles { cacheDir } }

    /**
     * The upload directories reached through a symbolic link, as `cacheDir` is on Android up to 10 (`/data/user/0`
     * links to `/data/data`), while TDLib reports the real paths of the files it sends (`canonicalFile` here).
     */
    private val linkedFiles by lazy {
        val real = File(cacheDir, "data").apply { mkdirs() }
        val link = Files.createSymbolicLink(File(cacheDir, "user").toPath(), real.toPath()).toFile()
        UploadFiles { link }
    }

    private fun TestScope.cleaner(
        maxAge: Duration? = null,
        files: UploadFiles = this@UploadCleanerTest.files,
    ): UploadCleaner =
        UploadCleaner(client, files, StandardTestDispatcher(testScheduler), backgroundScope, maxAge).also {
            runCurrent()
        }

    /** A copy in a directory of its own, as the preparer leaves it. */
    private fun copy(
        name: String = "photo.jpg",
        files: UploadFiles = this.files,
    ) = File(files.newUploadDirectory(), name).apply { writeText("data") }

    /** An outgoing photo message uploading [copy], in [state]. */
    private fun photoMessage(
        id: Long,
        copy: File,
        state: TdApi.MessageSendingState? = pendingState(),
    ) = message(
        id = id,
        isOutgoing = true,
        sendingState = state,
        content =
            TdApiFixtures.messagePhoto(
                TdApiFixtures.photo(arrayOf(TdApiFixtures.photoSize(file = file(id = 9, localPath = copy.path)))),
            ),
    )

    /** An outgoing message of a picture without its metadata and its thumbnail, as the preparer leaves them. */
    private fun pictureMessage(
        id: Long,
        picture: File,
        small: File,
        state: TdApi.MessageSendingState? = pendingState(),
    ) = message(
        id = id,
        isOutgoing = true,
        sendingState = state,
        content =
            TdApiFixtures.messageDocument(
                TdApiFixtures.document(
                    thumbnail = TdApiFixtures.thumbnail(file = file(id = 51, localPath = small.path)),
                    file = file(id = 50, localPath = picture.path),
                ),
            ),
    )

    /** A picture in `original/` of an upload directory of its own, and its thumbnail beside that directory. */
    private fun pictureCopies(): Pair<File, File> {
        val directory = files.newUploadDirectory()
        val original = File(directory, "original").apply { mkdirs() }
        return File(original, "photo.jpg").apply { writeText("data") } to
            File(directory, "thumbnail.jpg").apply { writeText("small") }
    }

    private suspend fun TestScope.emit(update: TdApi.Update) {
        client.emit(update)
        runCurrent()
    }

    private fun TestScope.passGrace() {
        advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
        runCurrent()
    }

    @Test
    fun `a copy is deleted once its message is sent`() =
        runTest {
            cleaner()
            val copy = copy()

            emit(updateNewMessage(photoMessage(-1, copy)))
            assertTrue(copy.exists())
            emit(updateMessageSendSucceeded(photoMessage(10, copy, state = null), oldMessageId = -1))

            assertFalse(copy.exists())
            assertFalse(copy.parentFile!!.exists())
        }

    @Test
    fun `a recorded voice message and a video message with its thumbnail are deleted once sent`() =
        runTest {
            cleaner()
            val voice = copy("voice.ogg")
            val video = copy("video_note.mp4")
            val still = File(video.parentFile, "video_note.jpg").apply { writeText("data") }
            val voiceMessage = { id: Long, state: TdApi.MessageSendingState? ->
                val note = TdApiFixtures.voiceNote(file = file(id = 30, localPath = voice.path))
                message(
                    id = id,
                    isOutgoing = true,
                    sendingState = state,
                    content = TdApiFixtures.messageVoiceNote(note),
                )
            }
            val videoMessage = { id: Long, state: TdApi.MessageSendingState? ->
                val thumbnail = TdApiFixtures.thumbnail(file = file(id = 32, localPath = still.path))
                val note =
                    TdApiFixtures.videoNote(file = file(id = 31, localPath = video.path)).apply {
                        this.thumbnail =
                            thumbnail
                    }
                message(
                    id = id,
                    isOutgoing = true,
                    sendingState = state,
                    content = TdApi.MessageVideoNote(note, false, false),
                )
            }

            emit(updateNewMessage(voiceMessage(-1, pendingState())))
            emit(updateNewMessage(videoMessage(-2, pendingState())))
            assertTrue(voice.exists() && video.exists() && still.exists())
            emit(updateMessageSendSucceeded(voiceMessage(10, null), oldMessageId = -1))
            emit(updateMessageSendSucceeded(videoMessage(11, null), oldMessageId = -2))

            assertFalse(voice.parentFile!!.exists())
            assertFalse(video.parentFile!!.exists())
        }

    @Test
    fun `a sticker made from a keyboard's image is deleted once sent`() =
        runTest {
            cleaner()
            val copy = copy("sticker.webp")
            val stickerMessage = { id: Long, state: TdApi.MessageSendingState? ->
                val sticker = TdApiFixtures.sticker(setId = 0, file = file(id = 33, localPath = copy.path))
                message(
                    id = id,
                    isOutgoing = true,
                    sendingState = state,
                    content = TdApiFixtures.messageSticker(sticker),
                )
            }

            emit(updateNewMessage(stickerMessage(-1, pendingState())))
            assertTrue(copy.exists())
            emit(updateMessageSendSucceeded(stickerMessage(10, null), oldMessageId = -1))

            assertFalse(copy.parentFile!!.exists())
        }

    @Test
    fun `a copy is deleted when the message names it, also when it was not followed`() =
        runTest {
            // After a restart nothing is followed; TDLib keeps the local path of an uploaded file.
            cleaner()
            val copy = copy()

            emit(updateMessageSendSucceeded(photoMessage(10, copy, state = null), oldMessageId = -1))

            assertFalse(copy.exists())
        }

    @Test
    fun `a copy is deleted when its message fails for good`() =
        runTest {
            cleaner()
            val copy = copy()

            emit(updateNewMessage(photoMessage(-1, copy)))
            emit(updateMessageSendFailed(photoMessage(-2, copy, failedState(canRetry = false)), oldMessageId = -1))

            assertFalse(copy.exists())
        }

    @Test
    fun `a copy stays while its failed message can be sent again, and goes when that one is sent`() =
        runTest {
            cleaner()
            val copy = copy()

            emit(updateNewMessage(photoMessage(-1, copy)))
            emit(updateMessageSendFailed(photoMessage(-2, copy, failedState(canRetry = true)), oldMessageId = -1))
            assertTrue(copy.exists())
            // resendMessages deletes the failed message, then adds a new one with the same file.
            emit(updateDeleteMessages(100, -2))
            emit(updateNewMessage(photoMessage(-3, copy)))
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            assertTrue(copy.exists())
            emit(updateMessageSendSucceeded(photoMessage(11, copy, state = null), oldMessageId = -3))

            assertFalse(copy.exists())
        }

    @Test
    fun `the copy of a cancelled upload is deleted after a grace`() =
        runTest {
            cleaner()
            val copy = copy()

            emit(updateNewMessage(photoMessage(-1, copy)))
            emit(updateDeleteMessages(100, -1))
            assertTrue(copy.exists())
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()

            assertFalse(copy.exists())
        }

    @Test
    fun `messages removed from memory only keep their copies`() =
        runTest {
            cleaner()
            val copy = copy()

            emit(updateNewMessage(photoMessage(-1, copy)))
            emit(updateDeleteMessages(100, -1, isPermanent = false, fromCache = true))
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()

            assertTrue(copy.exists())
        }

    @Test
    fun `files outside the upload directories are never deleted`() =
        runTest {
            cleaner()
            val gallery = File(cacheDir, "DCIM.jpg").apply { writeText("keep") }

            emit(updateMessageSendSucceeded(photoMessage(10, gallery, state = null), oldMessageId = -1))

            assertTrue(gallery.exists())
        }

    @Test
    fun `logging out deletes the copies of every message being sent`() =
        runTest {
            cleaner()
            val copy = copy()

            emit(updateNewMessage(photoMessage(-1, copy)))
            emit(TdApiFixtures.authorizationStateUpdate(closed()))

            assertFalse(copy.exists())
        }

    @Test
    fun `old leftovers are deleted at start`() =
        runTest {
            val eightDaysAgo = System.currentTimeMillis() - 8.days.inWholeMilliseconds
            val old = copy().parentFile!!.apply { setLastModified(eightDaysAgo) }
            val recent = copy().parentFile!!

            cleaner(maxAge = UploadCleaner.MAX_AGE)

            assertFalse(old.exists())
            assertTrue(recent.exists())
        }

    @Test
    fun `a held copy stays after its first message is sent, until a later one is`() =
        runTest {
            val cleaner = cleaner()
            val copy = copy()

            cleaner.hold(listOf(copy.path))
            emit(updateNewMessage(photoMessage(-1, copy)))
            emit(updateMessageSendSucceeded(photoMessage(10, copy, state = null), oldMessageId = -1))
            assertTrue(copy.exists())

            emit(updateNewMessage(photoMessage(-2, copy)))
            cleaner.release(listOf(copy.path))
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()
            assertTrue(copy.exists())

            emit(updateMessageSendSucceeded(photoMessage(11, copy, state = null), oldMessageId = -2))
            assertFalse(copy.exists())
        }

    @Test
    fun `a held picture file keeps its whole upload directory once sent, and goes with it when released`() =
        runTest {
            val cleaner = cleaner()
            val named = NamedFiles(client)
            val (picture, small) = pictureCopies()

            // The viewer holds the picture it shows, and knows nothing of the thumbnail beside it.
            cleaner.hold(listOf(picture.path))
            emit(updateNewMessage(pictureMessage(-1, picture, small)))
            named.uploaded(10, picture, small)
            emit(updateMessageSendSucceeded(pictureMessage(10, picture, small, state = null), oldMessageId = -1))
            assertTrue(picture.exists() && small.exists())

            cleaner.release(listOf(picture.path))
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()
            assertFalse(small.parentFile!!.exists())
            assertEquals(emptySet<Long>(), named.missing())
        }

    @Test
    fun `TDLib calls no sent file downloaded once its copy is deleted, whatever its kind`() =
        runTest {
            cleaner()
            val named = NamedFiles(client)
            val contents: Map<String, (TdApi.File) -> TdApi.MessageContent> =
                mapOf(
                    "voice.ogg" to { TdApiFixtures.messageVoiceNote(TdApiFixtures.voiceNote(file = it)) },
                    "video_note.mp4" to { TdApi.MessageVideoNote(TdApiFixtures.videoNote(file = it), false, false) },
                    "clip.mp4" to { TdApiFixtures.messageVideo(TdApiFixtures.video(file = it)) },
                    "funny.gif" to
                        {
                            val caption = TdApiFixtures.formattedText("")
                            TdApi.MessageAnimation(TdApiFixtures.animation(file = it), caption, false, false, false)
                        },
                    "report.pdf" to { TdApiFixtures.messageDocument(TdApiFixtures.document(file = it)) },
                )

            contents.entries.forEachIndexed { index, (name, content) ->
                val copy = copy(name)
                val id = 10L + index
                val sent = content(file(id = 40 + index, localPath = copy.path))
                emit(updateNewMessage(message(-id, isOutgoing = true, sendingState = pendingState(), content = sent)))
                named.uploaded(id, copy)
                emit(updateMessageSendSucceeded(message(id, isOutgoing = true, content = sent), oldMessageId = -id))
                assertFalse(copy.exists(), name)
            }

            assertEquals(emptySet<Long>(), named.missing())
        }

    @Test
    fun `TDLib calls no shared file downloaded once its held copy is deleted, in every chat it went to`() =
        runTest {
            val cleaner = cleaner()
            val named = NamedFiles(client)
            val copy = copy()

            cleaner.hold(listOf(copy.path))
            for (id in listOf(10L, 11L)) {
                emit(updateNewMessage(photoMessage(-id, copy)))
                named.uploaded(id, copy)
                emit(updateMessageSendSucceeded(photoMessage(id, copy, state = null), oldMessageId = -id))
                // The conversation shows it: TDLib finds the copy still there.
                client.send(TdApi.ViewMessages(CHAT, longArrayOf(id), TdApi.MessageSourceChatHistory(), false))
            }
            cleaner.release(listOf(copy.path))
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()

            assertFalse(copy.exists())
            assertEquals(emptySet<Long>(), named.missing())
        }

    @Test
    fun `a released copy no message uploads is deleted after the grace`() =
        runTest {
            val cleaner = cleaner()
            val copy = copy()

            cleaner.hold(listOf(copy.path))
            runCurrent()
            cleaner.release(listOf(copy.path))
            runCurrent()
            assertTrue(copy.exists())

            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()
            assertFalse(copy.exists())
        }

    @Test
    fun `a shared copy released by a linked path stays while a message uploads it by its real one`() =
        runTest {
            val cleaner = cleaner(files = linkedFiles)
            val named = NamedFiles(client)
            val copy = copy(files = linkedFiles)
            val real = copy.canonicalFile
            assertNotEquals(copy.path, real.path)

            cleaner.hold(listOf(copy.path))
            emit(updateNewMessage(photoMessage(-1, real)))
            cleaner.release(listOf(copy.path))
            passGrace()
            assertTrue(copy.exists())

            named.uploaded(10, real)
            emit(updateMessageSendSucceeded(photoMessage(10, real, state = null), oldMessageId = -1))
            assertFalse(copy.exists())
            assertEquals(emptySet<Long>(), named.missing())
        }

    @Test
    fun `TDLib looks for a sent file whose copy goes when it is released by a linked path`() =
        runTest {
            val cleaner = cleaner(files = linkedFiles)
            val named = NamedFiles(client)
            val copy = copy(files = linkedFiles)
            val real = copy.canonicalFile

            cleaner.hold(listOf(copy.path))
            emit(updateNewMessage(photoMessage(-1, real)))
            named.uploaded(10, real)
            emit(updateMessageSendSucceeded(photoMessage(10, real, state = null), oldMessageId = -1))
            assertTrue(copy.exists())
            cleaner.release(listOf(copy.path))
            passGrace()

            assertFalse(copy.exists())
            assertEquals(emptySet<Long>(), named.missing())
        }

    @Test
    fun `a file released while another of its directory still uploads takes neither, until that one is sent`() =
        runTest {
            val cleaner = cleaner()
            val (picture, small) = pictureCopies()

            cleaner.hold(listOf(small.path))
            emit(updateNewMessage(photoMessage(-1, picture)))
            cleaner.release(listOf(small.path))
            passGrace()
            assertTrue(picture.exists() && small.exists())

            emit(updateMessageSendSucceeded(photoMessage(10, picture, state = null), oldMessageId = -1))
            assertFalse(small.parentFile!!.exists())
        }

    @Test
    fun `two files of a directory held one by one are let go together, and each keeps it until then`() =
        runTest {
            val cleaner = cleaner()
            val (picture, small) = pictureCopies()
            val (other, otherSmall) = pictureCopies()

            for (file in listOf(picture, small, other, otherSmall)) cleaner.hold(listOf(file.path))
            cleaner.release(listOf(picture.path, small.path))
            cleaner.release(listOf(other.path))
            passGrace()
            assertFalse(small.parentFile!!.exists())
            assertTrue(other.exists() && otherSmall.exists())

            cleaner.release(listOf(otherSmall.path))
            passGrace()
            assertFalse(otherSmall.parentFile!!.exists())
        }

    @Test
    fun `a sent picture file takes its whole upload directory, thumbnail and all`() =
        runTest {
            cleaner()
            val (picture, small) = pictureCopies()
            val directory = small.parentFile!!

            emit(updateNewMessage(pictureMessage(-1, picture, small)))
            assertTrue(picture.exists() && small.exists())
            emit(updateMessageSendSucceeded(pictureMessage(10, picture, small, state = null), oldMessageId = -1))

            assertFalse(directory.exists())
        }

    @Test
    fun `a cancelled picture file takes its whole upload directory after the grace`() =
        runTest {
            cleaner()
            val (picture, small) = pictureCopies()
            val directory = small.parentFile!!

            emit(updateNewMessage(pictureMessage(-1, picture, small)))
            emit(updateDeleteMessages(CHAT, -1, isPermanent = true, fromCache = false))
            assertTrue(picture.exists() && small.exists())
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()

            assertFalse(directory.exists())
        }

    private companion object {
        /** The chat of [TdApiFixtures]' messages. */
        const val CHAT = 100L
    }
}
