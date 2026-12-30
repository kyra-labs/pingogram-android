package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.ThumbnailFormat
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A picture sent as a file in the viewer: its own file as the photo, in its thumbnail's shape, and the thumbnail. */
class DocumentImageTest {
    @Test
    fun `a picture sent as a file shows as an image of its file, shaped like its thumbnail`() {
        val media =
            file(
                "image/png",
                thumbnail = Thumbnail(ThumbnailFormat.Jpeg, 320, 180, FileRef(2, 900)),
            ).toViewerMedia()

        val image = media as ViewerMedia.Image
        assertEquals(FILE_ID, image.full.file.id)
        assertEquals(320f / 180f, image.width.toFloat() / image.height, 0.01f)
    }

    @Test
    fun `its thumbnail is a smaller size of it, also once its shape was read from the file`() {
        val image =
            file(
                "image/png",
                thumbnail = Thumbnail(ThumbnailFormat.Jpeg, 320, 180, FileRef(THUMBNAIL_ID, 900)),
            ).toViewerMedia() as ViewerMedia.Image

        listOf(image, image.shaped(1920, 1080)).forEach { shown ->
            assertEquals(listOf(FILE_ID, THUMBNAIL_ID), shown.followedFileIds)
            val smaller = shown.photo.sizes.single { it != shown.full }
            assertEquals(listOf(320, 180), listOf(smaller.width, smaller.height))
        }
    }

    @Test
    fun `a moving thumbnail gives the shape only`() {
        val image =
            file(
                "image/gif",
                thumbnail = Thumbnail(ThumbnailFormat.Mpeg4, 320, 180, FileRef(THUMBNAIL_ID, 900)),
            ).toViewerMedia() as ViewerMedia.Image

        assertTrue(image.hasShape)
        assertEquals(listOf(FILE_ID), image.followedFileIds)
    }

    @Test
    fun `a picture sent as a file without a thumbnail shows as an image of its file with no shape yet`() {
        val image = file("image/jpeg", thumbnail = null).toViewerMedia() as ViewerMedia.Image

        assertFalse(image.hasShape)
        assertEquals(listOf(0, 0), listOf(image.width, image.height))
        assertEquals(FILE_ID, image.full.file.id)
        assertEquals(listOf(FILE_ID), image.followedFileIds)
    }

    @Test
    fun `a shape read from the file keeps its proportions with the longest side at 8192`() {
        val image = file("image/png", thumbnail = null).toViewerMedia() as ViewerMedia.Image

        val shaped = image.shaped(1440, 20_000)

        assertTrue(shaped.hasShape)
        assertEquals(listOf(589, 8192), listOf(shaped.width, shaped.height))
        assertEquals(image.full.file, shaped.full.file)
        assertTrue(shaped.isFilePicture)
    }

    @Test
    fun `no side of a shape is below 1, however thin the picture`() {
        val image = file("image/png", thumbnail = null).toViewerMedia() as ViewerMedia.Image

        val tall = image.shaped(1, 20_000)
        val wide = image.shaped(20_000, 1)

        assertEquals(listOf(1, 8192), listOf(tall.width, tall.height))
        assertEquals(listOf(8192, 1), listOf(wide.width, wide.height))
    }

    @Test
    fun `other files are not shown`() {
        assertNull(file("application/pdf", Thumbnail(ThumbnailFormat.Jpeg, 320, 180, FileRef(2, 900))).toViewerMedia())
        assertNull(file("application/pdf", thumbnail = null).toViewerMedia())
        assertNull(file("image/heic", Thumbnail(ThumbnailFormat.Jpeg, 320, 180, FileRef(2, 900))).toViewerMedia())
    }

    private fun file(
        mimeType: String,
        thumbnail: Thumbnail?,
    ) = MessageContent.Document(
        document = Document("picture", mimeType, null, thumbnail, FileRef(FILE_ID, 4_000_000)),
        caption = FormattedText("", persistentListOf()),
    )

    private companion object {
        const val FILE_ID = 9
        const val THUMBNAIL_ID = 2
    }
}
