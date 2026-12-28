package dev.kyralabs.pingogram.core.data.mapper

import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** What an attached file is sent as: its thumbnail, if it has one, goes with it. */
class AttachmentMappersTest {
    private fun Attachment.Document.input() =
        (toInputMessageContent(caption = null) as TdApi.InputMessageDocument).document

    @Test
    fun `a picture file goes with its thumbnail, its path and its size`() {
        val small = AttachmentThumbnail("/cache/uploads/x/thumbnail.jpg", 23, 320)

        val input = Attachment.Document("/cache/uploads/x/long.png", 4, "long.png", "image/png", small).input()

        val thumbnail = input.thumbnail
        assertEquals(
            listOf<Any?>("/cache/uploads/x/thumbnail.jpg", 23, 320),
            listOf((thumbnail.thumbnail as TdApi.InputFileLocal).path, thumbnail.width, thumbnail.height),
        )
        assertEquals("/cache/uploads/x/long.png", (input.document as TdApi.InputFileLocal).path)
        assertFalse(input.disableContentTypeDetection)
    }

    @Test
    fun `a file without a thumbnail goes without one`() {
        val input = Attachment.Document("/cache/uploads/x/a.pdf", 4, "a.pdf", "application/pdf").input()

        assertNull(input.thumbnail)
        assertFalse(input.disableContentTypeDetection)
    }
}
