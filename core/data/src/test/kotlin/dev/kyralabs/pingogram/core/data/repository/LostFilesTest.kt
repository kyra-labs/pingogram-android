package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.data.attachment.FakeContentSource
import dev.kyralabs.pingogram.core.data.attachment.FakeMediaProcessor
import dev.kyralabs.pingogram.core.data.attachment.ImageInfo
import dev.kyralabs.pingogram.core.data.attachment.Orientation
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.data.attachment.VideoInfo
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlin.coroutines.CoroutineContext

/**
 * The user leaves just as a file for them is finished: its result does not reach the caller any more, who alone would
 * know the file, so it is deleted. The caller's thread ([main]) and the one files are written on ([io]) stand still
 * between the steps, so that the caller is cancelled at that very moment.
 */
class LostFilesTest {
    @TempDir
    lateinit var cacheDir: File

    private val client = FakeTdlibClient()
    private val content = FakeContentSource().apply { add(PICKED, "picked.jpg", "image/jpeg", byteArrayOf(IMAGE)) }
    private val media =
        FakeMediaProcessor().apply {
            for (image in listOf(IMAGE, FakeMediaProcessor.writtenBytes.first())) {
                images[image] = ImageInfo(800, 600, Orientation.Normal)
            }
        }
    private val files by lazy { UploadFiles { cacheDir } }

    private val main = SteppedDispatcher()
    private val io = SteppedDispatcher()
    private val application = CoroutineScope(Job() + io)

    private val attachments by lazy { TdlibAttachmentRepository(client, files, content, media, io, application) }

    /** What is in the app's upload and camera directories. */
    private fun entries(): Set<File> = listOf("uploads", "camera").flatMap { File(cacheDir, it).walk().drop(1) }.toSet()

    /** The photo [attachments] prepared for a caller who was still there. */
    private fun preparedPhoto(): Attachment.Photo =
        checkNotNull(resultOf { attachments.prepare(PICKED, AttachmentKind.Media) }.getOrNull()) as Attachment.Photo

    /** An empty file for the camera app, in which it wrote a photo. */
    private fun cameraPhoto(): File = files.newCameraFile().apply { writeBytes(byteArrayOf(IMAGE)) }

    /** An empty file for the camera app, in which it recorded a video. */
    private fun cameraVideo(): File {
        media.videos[VIDEO] = VideoInfo(1920, 1080, rotation = 0, durationMillis = 5_000)
        return files.newCameraFile(video = true).apply { writeBytes(byteArrayOf(VIDEO)) }
    }

    /** What [call] returns to its caller. */
    private fun <T : Any> resultOf(call: suspend () -> T): T {
        var result: T? = null
        val caller = CoroutineScope(main).launch { result = call() }
        settle()
        // The user leaves right after: what has arrived is the caller's.
        caller.cancel()
        settle()
        return checkNotNull(result)
    }

    /** Cancels the caller of [call] once it has written its file, but before its result arrives. */
    private fun loseResultOf(call: suspend () -> Any) {
        val before = entries()
        var result: Any? = null
        val caller = CoroutineScope(main).launch { result = call() }
        main.run()
        io.run()
        assertNotEquals(before, entries(), "Nothing was written, so this is not the moment to test")

        caller.cancel()
        settle()

        assertNull(result, "The result arrived, so this is not the moment to test")
    }

    private fun settle() {
        do {
            val ran = main.run() or io.run()
        } while (ran)
    }

    @TestFactory
    fun `a new file whose result is lost is deleted`(): List<DynamicTest> {
        val setStickers = TdlibStickerSetCreationRepository(client, files, content, media, io, application)
        val drawnStickers = TdlibStickerMakerRepository(client, files, media, io, application)
        val calls: Map<String, suspend () -> Any> =
            mapOf(
                "a picked photo" to { attachments.prepare(PICKED, AttachmentKind.Media) },
                "a picked photo with its edit" to { attachments.prepare(PICKED, AttachmentKind.Media, TURNED) },
                "a keyboard's sticker" to { attachments.sendStickerImage(CHAT, PICKED) },
                "the camera's file" to { attachments.newCameraFile() },
                "the camera's file for a video" to { attachments.newCameraVideoFile() },
                "a new set's sticker" to { setStickers.prepareSticker(PICKED) },
                "a sticker made from a picture" to { drawnStickers.prepareSticker(byteArrayOf(IMAGE)) },
            )
        return calls.map { (name, call) ->
            dynamicTest(name) {
                val before = entries()
                loseResultOf(call)
                assertEquals(before, entries())
            }
        }
    }

    @Test
    fun `a photo the user leaves while it is being decoded is deleted`() {
        lateinit var caller: Job
        var result: Any? = null
        content.openOverride = { leavingAtTheEnd { caller.cancel() } }

        caller = CoroutineScope(main).launch { result = attachments.prepare(PICKED, AttachmentKind.Media) }
        settle()

        assertNull(result)
        assertEquals(1, media.plans.size, "The photo was written after the user left")
        assertEquals(emptySet<File>(), entries())
    }

    /** The picked image, which calls [leave] once it is read to its end: nothing asks for a cancellation after. */
    private fun leavingAtTheEnd(leave: () -> Unit): InputStream =
        object : ByteArrayInputStream(byteArrayOf(IMAGE)) {
            override fun read(
                b: ByteArray,
                off: Int,
                len: Int,
            ): Int = super.read(b, off, len).also { if (it < 0) leave() }
        }

    @Test
    fun `a photo that arrived stays when the user leaves then`() {
        assertTrue(File(preparedPhoto().path).isFile)
    }

    @Test
    fun `a lost edited photo is deleted, not the photo it was made from`() {
        val photo = preparedPhoto()
        val before = entries()

        loseResultOf { attachments.edit(photo, TURNED) }

        assertTrue(File(photo.path) in before)
        assertEquals(before, entries())
    }

    @Test
    fun `an edited photo that arrived stays, and so does the photo it was made from`() {
        val photo = preparedPhoto()

        val edited = checkNotNull(resultOf { attachments.edit(photo, TURNED) }.getOrNull())

        assertNotEquals(photo.path, edited.path)
        assertTrue(listOf(photo, edited).all { File(it.path).isFile })
    }

    @Test
    fun `a lost file of an edit is deleted, not the photo beside it`() {
        val photo = preparedPhoto()
        val before = entries()

        loseResultOf { attachments.savedEdit(photo.path, TURNED, room = TURNED.savedSize - 1) }

        assertEquals(before, entries())
    }

    @Test
    fun `a lost file of an edit whose photo is gone by then leaves no empty directory`() {
        val photo = File(preparedPhoto().path)
        photo.delete()

        loseResultOf { attachments.savedEdit(photo.path, TURNED, room = TURNED.savedSize - 1) }

        assertEquals(emptySet<File>(), entries())
    }

    @Test
    fun `a lost camera photo is deleted with the camera's file`() {
        val shot = cameraPhoto()

        loseResultOf { attachments.prepareCameraPhoto(shot.path) }

        assertEquals(emptySet<File>(), entries())
    }

    @Test
    fun `a camera photo the user leaves before it is prepared takes the camera's file with it`() {
        val shot = cameraPhoto()
        val caller = CoroutineScope(main).launch { attachments.prepareCameraPhoto(shot.path) }
        main.run()

        caller.cancel()
        settle()

        assertEquals(emptySet<File>(), entries())
    }

    @Test
    fun `a lost camera video is deleted with the camera's file`() {
        val recording = cameraVideo()

        loseResultOf { attachments.prepareCameraVideo(recording.path) }

        assertEquals(emptySet<File>(), entries())
    }

    @Test
    fun `a camera video the user leaves before it is prepared takes the camera's file with it`() {
        val recording = cameraVideo()
        val caller = CoroutineScope(main).launch { attachments.prepareCameraVideo(recording.path) }
        main.run()

        caller.cancel()
        settle()

        assertEquals(emptySet<File>(), entries())
    }

    @Test
    fun `a camera video that arrived stays in the uploads, and the camera's file is gone`() {
        val recording = cameraVideo()

        val video = checkNotNull(resultOf { attachments.prepareCameraVideo(recording.path) }.getOrNull())

        assertTrue(File(video.path).isFile && !recording.exists())
        assertTrue(File(video.path).startsWith(File(cacheDir, "uploads")))
    }

    /** A thread that stands still until the test lets it [run] what waits. */
    private class SteppedDispatcher : CoroutineDispatcher() {
        private val waiting = ArrayDeque<Runnable>()

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            waiting += block
        }

        /** Runs what waits, and what that adds, to the end; false if nothing waited. */
        fun run(): Boolean {
            if (waiting.isEmpty()) return false
            while (waiting.isNotEmpty()) waiting.removeFirst().run()
            return true
        }
    }

    private companion object {
        const val CHAT = 100L
        const val PICKED = "content://gallery/1"
        const val IMAGE: Byte = 1
        const val VIDEO: Byte = 7
        val TURNED = PhotoEdit(quarterTurns = 1)
    }
}
