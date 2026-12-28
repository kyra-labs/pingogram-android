package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/** The thumbnail [AttachmentPreparer] makes for a picture sent as a file, from the file as it is sent. */
class AttachmentPreparerThumbnailTest {
    @TempDir
    lateinit var cacheDir: File

    private val content = FakeContentSource()
    private val media = FakeMediaProcessor()

    private val uploads get() = File(cacheDir, "uploads")

    private fun prepare(
        uri: String,
        kind: AttachmentKind,
        edit: PhotoEdit = PhotoEdit(),
    ): Outcome<Attachment> =
        runBlocking { AttachmentPreparer(UploadFiles { cacheDir }, content, media).prepare(uri, kind, edit = edit) }

    private fun document(
        uri: String,
        kind: AttachmentKind,
        edit: PhotoEdit = PhotoEdit(),
    ) = (prepare(uri, kind, edit) as Outcome.Success).value as Attachment.Document

    private fun pick(
        name: String = "IMG_1.jpg",
        type: String = "image/jpeg",
        first: Byte = PICKED,
    ) = "content://$name".also { content.add(it, name, type, bytes = byteArrayOf(first)) }

    /** The one upload directory left. */
    private fun directory(): File = uploads.listFiles().orEmpty().single()

    private fun leftFiles(): List<String> =
        uploads
            .walk()
            .filter { it.isFile }
            .map { it.relativeTo(directory()).path }
            .sorted()
            .toList()

    private fun assertThumbnail(
        document: Attachment.Document,
        width: Int,
        height: Int,
    ) {
        val thumbnail = requireNotNull(document.thumbnail)
        assertEquals(listOf(width, height), listOf(thumbnail.width, thumbnail.height))
        assertEquals(directory(), File(thumbnail.path).parentFile)
        assertTrue(File(thumbnail.path).exists())
    }

    /** The thumbnail was written from [document]'s file in `original/`, the picked copy being gone. */
    private fun assertMadeFromOriginal(document: Attachment.Document) {
        val (source, target) = media.photoWrites.last()
        assertEquals(document.path, source.path)
        assertEquals(File(directory(), "original"), source.parentFile)
        assertEquals(document.thumbnail?.path, target.path)
        assertFalse(File(directory(), "IMG_1.jpg").exists())
    }

    @Test
    fun `a picture picked as a file has a thumbnail beside its copy`() {
        media.images[PICKED] = ImageInfo(4000, 3000, Orientation.Normal)

        val document = document(pick(), AttachmentKind.Document)

        assertThumbnail(document, 320, 240)
        assertEquals(
            document.path,
            media.photoWrites
                .single()
                .first.path,
        )
        assertEquals(listOf("IMG_1.jpg", File(requireNotNull(document.thumbnail).path).name), leftFiles())
    }

    @Test
    fun `a photo sent without compression has a thumbnail made from the file without its metadata`() {
        media.images[PICKED] = ImageInfo(8000, 6000, Orientation.Normal)
        media.images[STRIPPED] = ImageInfo(6000, 8000, Orientation.Normal)
        media.jpegs += PICKED

        val document = document(pick(), AttachmentKind.Original)

        assertThumbnail(document, 240, 320)
        assertMadeFromOriginal(document)
        assertEquals(FakeMediaProcessor.strippedBytes.toList(), media.photoSources.single())
    }

    @Test
    fun `an edited photo sent without compression has a thumbnail of the edited picture`() {
        media.images[PICKED] = ImageInfo(4000, 3000, Orientation.Normal)
        media.images[WRITTEN] = ImageInfo(900, 1200, Orientation.Normal)

        val document = document(pick(), AttachmentKind.Original, edit = PhotoEdit(quarterTurns = 1))

        assertThumbnail(document, 240, 320)
        assertMadeFromOriginal(document)
        assertEquals(1, media.edits.size)
        assertEquals(FakeMediaProcessor.writtenBytes.toList(), media.photoSources.single())
    }

    @Test
    fun `a very long photo, sent as a file, has a thin thumbnail of all of it`() {
        media.images[PICKED] = ImageInfo(21_000, 1000, Orientation.Normal)
        media.images[STRIPPED] = ImageInfo(21_000, 1000, Orientation.Normal)
        media.jpegs += PICKED

        val document = document(pick(), AttachmentKind.Media)

        assertThumbnail(document, 320, 15)
        assertMadeFromOriginal(document)
    }

    @Test
    fun `a GIF, picked as a file or from the gallery, has no thumbnail`() {
        media.images[PICKED] = ImageInfo(100, 100, Orientation.Normal)

        for (kind in listOf(AttachmentKind.Document, AttachmentKind.Media)) {
            assertNull(document(pick("cat.gif", "image/gif"), kind).thumbnail)
        }

        assertTrue(media.photoWrites.isEmpty())
        assertFalse(uploads.walk().any { it.name.startsWith("thumbnail") })
    }

    @Test
    fun `a video sent as a file, a PDF and a picture Android cannot decode have no thumbnail`() {
        media.videos[VIDEO] = VideoInfo(1920, 1080, 0, 5_000)
        val picked =
            listOf(
                pick("clip.mp4", "video/mp4", VIDEO) to AttachmentKind.Document,
                pick("notes.pdf", "application/pdf") to AttachmentKind.Document,
                pick("broken.png", "image/png") to AttachmentKind.Document,
                pick("broken.jpg", "image/jpeg") to AttachmentKind.Media,
                pick("broken.webp", "image/webp") to AttachmentKind.Original,
            )

        for ((uri, kind) in picked) assertNull(document(uri, kind).thumbnail, uri)

        assertTrue(media.photoWrites.isEmpty())
        assertEquals(picked.size, uploads.walk().count { it.isFile })
    }

    @Test
    fun `a picture whose thumbnail cannot be written is still sent, without one`() {
        media.images[PICKED] = ImageInfo(4000, 3000, Orientation.Normal)
        media.images[STRIPPED] = ImageInfo(4000, 3000, Orientation.Normal)
        media.jpegs += PICKED
        media.canWritePhotos = false

        val asFile = document(pick(), AttachmentKind.Document)
        val original = document(pick(), AttachmentKind.Original)

        assertNull(asFile.thumbnail)
        assertNull(original.thumbnail)
        assertEquals(2, media.photoWrites.size)
        assertFalse(uploads.walk().any { it.name.startsWith("thumbnail") })
        assertTrue(File(asFile.path).exists() && File(original.path).exists())
    }

    @Test
    fun `a failed edit of a photo sent without compression leaves nothing behind`() {
        media.images[PICKED] = ImageInfo(4000, 3000, Orientation.Normal)
        media.edited = EditedPhoto.Failed

        val result = prepare(pick(), AttachmentKind.Original, edit = PhotoEdit(quarterTurns = 1))

        assertEquals(Outcome.Failure(DomainError.PhotoEditFailed), result)
        assertTrue(uploads.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `cancelling while the thumbnail is made leaves nothing behind`() {
        media.images[PICKED] = ImageInfo(4000, 3000, Orientation.Normal)
        media.onWritePhoto = { throw CancellationException() }
        val uri = pick()

        assertThrows(CancellationException::class.java) { prepare(uri, AttachmentKind.Document) }

        assertTrue(uploads.listFiles().orEmpty().isEmpty())
    }

    private companion object {
        const val PICKED: Byte = 1
        const val VIDEO: Byte = 2

        /** The first bytes of what [FakeMediaProcessor] writes and of a JPEG without its metadata. */
        val WRITTEN = FakeMediaProcessor.writtenBytes.first()
        val STRIPPED = FakeMediaProcessor.strippedBytes.first()
    }
}
