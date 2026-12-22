package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.DataOutputStream
import java.io.File

/** Photo edits too long for a saved state, in files beside their photo (ADR 0054 §3). */
class PhotoEditFilesTest {
    @TempDir
    lateinit var cache: File

    private val uploads by lazy { UploadFiles { cache } }
    private val edits by lazy { PhotoEditFiles(uploads) }
    private val photo by lazy { uploads.newUploadDirectory().resolve("photo.jpg").apply { writeText("a photo") } }

    @Test
    fun `reads back the edit it wrote beside the photo, another one in a file of its own`() {
        val path = edits.write(photo.path, EDIT)!!
        val other = edits.write(photo.path, PhotoEdit(quarterTurns = 1))!!

        assertEquals(photo.parentFile, File(path).parentFile)
        assertNotEquals(path, other)
        assertEquals(EDIT, edits.read(path))
        assertEquals(PhotoEdit(quarterTurns = 1), edits.read(other))
    }

    @Test
    fun `an edit goes with its photo`() {
        val path = edits.write(photo.path, EDIT)!!

        uploads.delete(listOf(Attachment.Photo(photo.path, 7, 4, 3)))

        assertFalse(File(path).exists())
        assertNull(edits.read(path))
    }

    @Test
    fun `an edit that is damaged or in another version reads as none`() {
        val file = File(edits.write(photo.path, EDIT)!!)
        file.writeBytes(file.readBytes().copyOf(file.length().toInt() - 2))
        assertNull(edits.read(file.path))

        DataOutputStream(file.outputStream()).use { it.writeInt(2) }
        assertNull(edits.read(file.path))
    }

    @Test
    fun `nothing is written beside, or read from, a file that is not an upload`() {
        val outside = cache.resolve("photo.jpg").apply { writeText("a photo") }

        assertNull(edits.write(outside.path, EDIT))
        assertEquals(listOf("photo.jpg"), cache.list()?.toList())
        File(edits.write(photo.path, EDIT)!!).copyTo(cache.resolve("edit.bin"))
        assertNull(edits.read(cache.resolve("edit.bin").path))
    }

    @Test
    fun `an edit that cannot be written leaves nothing behind`() {
        val gone = photo.path
        assertTrue(photo.parentFile!!.deleteRecursively())

        assertNull(edits.write(gone, EDIT))
        assertTrue(cache.resolve("uploads").list().isNullOrEmpty())
    }

    private companion object {
        val EDIT =
            PhotoEdit(
                crop = CropRect(0.1f, 0.2f, 0.8f, 0.9f),
                quarterTurns = 3,
                flipped = true,
                strokes =
                    persistentListOf(
                        PhotoStroke(StrokeTool.Pen, 0xFFE53935.toInt(), 0.01f, floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)),
                        PhotoStroke(StrokeTool.Marker, -1, 0.05f, floatArrayOf(0.5f, 0.5f)),
                    ),
            )
    }
}
