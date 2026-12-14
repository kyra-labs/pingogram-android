package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.content.ClipData
import android.net.Uri
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ComposerContentReceiverTest {
    @Test
    fun `an image content URI is received as media`() {
        val uri = "content://media/external/images/1"
        val clip = clip(arrayOf("image/png"), Uri.parse(uri))

        assertEquals(ReceivedFiles(listOf(uri), isMedia = true), receivedFiles(clip))
    }

    @Test
    fun `a document content URI is received as files`() {
        val uri = "content://com.android.providers.downloads/document/42"
        val clip = clip(arrayOf("application/pdf"), Uri.parse(uri))

        assertEquals(ReceivedFiles(listOf(uri), isMedia = false), receivedFiles(clip))
    }

    @Test
    fun `plain text without a URI returns null`() {
        val clip = ClipData.newPlainText("label", "hello")

        assertNull(receivedFiles(clip))
    }

    @Test
    fun `non-content URIs are ignored`() {
        val clip = clip(arrayOf("image/png"), Uri.parse("file:///sdcard/photo.png"))

        assertNull(receivedFiles(clip))
    }

    @Test
    fun `pasted URIs are capped at MAX_FILES`() {
        val uris = (1..SharedContent.MAX_FILES + 2).map { "content://media/external/images/$it" }
        val clip = clip(arrayOf("image/jpeg"), *uris.map(Uri::parse).toTypedArray())

        assertEquals(
            ReceivedFiles(uris.take(SharedContent.MAX_FILES), isMedia = true),
            receivedFiles(clip),
        )
    }

    @Test
    fun `mixed image and document types are received as files`() {
        val image = "content://media/external/images/1"
        val document = "content://com.android.providers.downloads/document/2"
        val clip = clip(arrayOf("image/jpeg", "application/pdf"), Uri.parse(image), Uri.parse(document))

        assertEquals(ReceivedFiles(listOf(image, document), isMedia = false), receivedFiles(clip))
    }

    private fun clip(
        mimeTypes: Array<String>,
        vararg uris: Uri,
    ): ClipData =
        ClipData("label", mimeTypes, ClipData.Item(uris.first())).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
}
