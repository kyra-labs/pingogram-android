package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DocumentPictureTest {
    private fun document(
        mimeType: String,
        thumbnail: Thumbnail? = null,
    ) = Document("file", mimeType, null, thumbnail, FileRef(1, 4))

    private fun thumbnail(
        width: Int,
        height: Int,
    ) = Thumbnail(ThumbnailFormat.Jpeg, width, height, FileRef(2, 4))

    @Test
    fun `an image type Android decodes is a viewable picture, with a thumbnail or without one`() {
        listOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif", "image/bmp", "IMAGE/PNG")
            .forEach { type ->
                assertTrue(document(type).isViewableImage, type)
                assertTrue(document(type, thumbnail(320, 180)).isViewableImage, type)
            }
    }

    @Test
    fun `other types are not viewable pictures, whatever their thumbnail`() {
        listOf("image/heic", "image/svg+xml", "application/pdf", "video/mp4", "").forEach { type ->
            assertFalse(document(type).isViewableImage, type)
            assertFalse(document(type, thumbnail(320, 180)).isViewableImage, type)
        }
    }

    @Test
    fun `a thumbnail with a size gives the picture's shape`() {
        val thumbnail = thumbnail(29, 320)

        assertEquals(thumbnail, document("image/png", thumbnail).shapeThumbnail)
    }

    @Test
    fun `a missing or empty thumbnail gives no shape`() {
        assertNull(document("image/png").shapeThumbnail)
        assertNull(document("image/png", thumbnail(0, 320)).shapeThumbnail)
        assertNull(document("image/png", thumbnail(320, 0)).shapeThumbnail)
    }
}
