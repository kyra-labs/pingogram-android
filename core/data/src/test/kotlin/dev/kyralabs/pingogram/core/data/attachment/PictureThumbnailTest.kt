package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Which pictures sent as files get a thumbnail ([pictureThumbnail]), of what size, and that none leaves a file. */
class PictureThumbnailTest {
    @TempDir
    lateinit var root: File

    private val media = FakeMediaProcessor()
    private val picture by lazy { File(root, "picture").apply { writeBytes(byteArrayOf(PICTURE)) } }
    private val directory by lazy { File(root, "upload").apply { mkdirs() } }

    private fun thumbnail(
        type: String = "image/jpeg",
        info: ImageInfo? = ImageInfo(640, 480, Orientation.Normal),
        into: File = directory,
    ): AttachmentThumbnail? {
        if (info != null) media.images[PICTURE] = info
        return media.pictureThumbnail(picture, type, into)
    }

    private fun left(): List<String> = directory.list().orEmpty().toList()

    private fun AttachmentThumbnail?.size(): List<Int>? = this?.let { listOf(it.width, it.height) }

    @Test
    fun `a JPEG, PNG, WebP or BMP picture gets a JPEG thumbnail in the directory, whatever the type's case`() {
        for (type in listOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/bmp", "IMAGE/PNG")) {
            val made = thumbnail(type)

            assertNotNull(made, type)
            val file = File(made?.path.orEmpty())
            assertEquals(directory, file.parentFile, type)
            assertTrue(file.name.startsWith("thumbnail") && file.name.endsWith(".jpg"), file.name)
            assertEquals(listOf(320, 240), made.size(), type)
        }
    }

    @Test
    fun `a GIF, a HEIF picture, a video, a PDF or an unknown type is neither read nor written`() {
        val types = listOf("image/gif", "image/heic", "image/heif", "video/mp4", "application/pdf", "")

        for (type in types) assertNull(thumbnail(type), type)

        assertTrue(media.imagesRead.isEmpty())
        assertTrue(media.photoWrites.isEmpty())
        assertTrue(left().isEmpty())
    }

    @Test
    fun `the whole of a very tall or wide picture lies within 320 pixels, no side below 1`() {
        val sizes =
            listOf(1440 to 20_000, 20_000 to 1440, 1 to 20_000).map { (width, height) ->
                thumbnail(info = ImageInfo(width, height, Orientation.Normal)).size()
            }

        assertEquals(listOf(listOf(23, 320), listOf(320, 23), listOf(1, 320)), sizes)
    }

    @Test
    fun `a small picture is not enlarged`() {
        assertEquals(listOf(100, 80), thumbnail(info = ImageInfo(100, 80, Orientation.Normal)).size())
    }

    @Test
    fun `a picture turned by EXIF gets an upright thumbnail`() {
        val made = thumbnail(info = ImageInfo(4000, 3000, Orientation.fromExif(6)))

        assertEquals(listOf(240, 320), made.size())
        assertEquals(Orientation.fromExif(6), media.plans.single().orientation)
    }

    @Test
    fun `an unreadable picture gets none and leaves no file`() {
        assertNull(thumbnail(info = null))

        assertTrue(left().isEmpty())
    }

    @Test
    fun `a thumbnail that cannot be written leaves no file`() {
        media.canWritePhotos = false

        assertNull(thumbnail())

        assertEquals(1, media.photoWrites.size)
        assertTrue(left().isEmpty())
    }

    @Test
    fun `a thumbnail of 200,000 bytes or more is deleted`() {
        for (size in listOf(200_000, 200_001)) {
            media.photoBytes = ByteArray(size)

            assertNull(thumbnail(), "$size bytes")
            assertTrue(left().isEmpty(), "$size bytes")
        }
    }

    @Test
    fun `a thumbnail just under 200,000 bytes is kept`() {
        media.photoBytes = ByteArray(199_999)

        val made = thumbnail()

        assertEquals(199_999L, File(made?.path.orEmpty()).length())
    }

    @Test
    fun `an empty thumbnail is deleted`() {
        media.photoBytes = ByteArray(0)

        assertNull(thumbnail())

        assertTrue(left().isEmpty())
    }

    @Test
    fun `a directory that cannot be written into gives none`() {
        val missing = File(root, "missing")

        assertNull(thumbnail(into = missing))

        assertTrue(media.photoWrites.isEmpty())
    }

    private companion object {
        const val PICTURE: Byte = 1
    }
}
