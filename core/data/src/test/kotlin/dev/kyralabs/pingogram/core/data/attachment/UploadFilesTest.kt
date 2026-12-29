package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The cache directories of [UploadFiles]: what counts as a copy, and that nothing else is ever deleted. */
class UploadFilesTest {
    @TempDir
    lateinit var cacheDir: File

    private val files by lazy { UploadFiles { cacheDir } }

    private fun copyIn(directory: File = files.newUploadDirectory()) =
        File(directory, "copy.pdf").apply { writeText("copy") }

    @Test
    fun `copies are files in the upload directories, also by a path with dots`() {
        val copy = copyIn()

        assertTrue(files.isUpload(copy.path))
        assertTrue(files.isUpload("${copy.parentFile!!.path}/../${copy.parentFile!!.name}/copy.pdf"))
        assertFalse(files.isUpload(File(cacheDir, "other.pdf").path))
        assertFalse(files.isUpload("${copy.parentFile!!.path}/../../other.pdf"))
        assertFalse(files.isUpload(""))
    }

    @Test
    fun `deleting a copy deletes the directory it was prepared in`() {
        val copy = copyIn()
        val sibling = File(copy.parentFile, "thumbnail.jpg").apply { writeText("still") }

        files.delete(listOf(Attachment.Document(copy.path, 4, "copy.pdf", "application/pdf")))

        assertFalse(copy.exists())
        assertFalse(sibling.exists())
        assertFalse(copy.parentFile!!.exists())
    }

    @Test
    fun `files outside the upload directories are never deleted`() {
        val outside = File(cacheDir, "tdlib.db").apply { writeText("keep") }
        val camera = files.newCameraFile()

        files.deleteUploads(listOf(outside.path, camera.path, cacheDir.path))

        assertTrue(outside.exists())
        assertTrue(camera.exists())
    }

    @Test
    fun `deleting a file in a directory inside an upload directory deletes all of it, and no other`() {
        val directory = files.newUploadDirectory()
        val original = copyIn(File(directory, "original").apply { mkdirs() })
        val thumbnail = File(directory, "thumbnail.jpg").apply { writeText("small") }
        val other = copyIn()

        files.deleteUploads(listOf(original.path))

        assertFalse(original.exists())
        assertFalse(thumbnail.exists())
        assertFalse(directory.exists())
        assertTrue(other.exists())
    }

    @Test
    fun `discarding a picture sent without compression leaves nothing of its upload directory`() {
        val directory = files.newUploadDirectory()
        val original = copyIn(File(directory, "original").apply { mkdirs() })
        val small = File(directory, "thumbnail.jpg").apply { writeText("small") }
        val thumbnail = AttachmentThumbnail(small.path, 320, 240)

        files.delete(listOf(Attachment.Document(original.path, 4, "copy.pdf", "image/jpeg", thumbnail)))

        assertFalse(directory.exists())
        assertTrue(directory.parentFile!!.exists())
    }

    @Test
    fun `a file lying directly in the uploads directory is deleted alone`() {
        val other = copyIn()
        val loose = File(other.parentFile!!.parentFile, "loose.txt").apply { writeText("loose") }

        files.deleteUploads(listOf(loose.path))

        assertFalse(loose.exists())
        assertTrue(other.exists())
    }

    @Test
    fun `a file that lies nowhere below a directory has no entry in it, so nothing is deleted for it`() {
        val root = File("/cache/uploads")

        assertNull(File("/cache/other/id/original/photo.jpg").entryOf(root))
        assertNull(File("/cache/uploads").entryOf(root))
        assertNull(File("/").entryOf(root))
    }

    @Test
    fun `a file's entry is the one directly in the directory, however deep the file lies`() {
        val root = File("/cache/uploads")

        assertEquals(File("/cache/uploads/id"), File("/cache/uploads/id/original/photo.jpg").entryOf(root))
        assertEquals(File("/cache/uploads/id"), File("/cache/uploads/id/photo.jpg").entryOf(root))
        assertEquals(File("/cache/uploads/loose.txt"), File("/cache/uploads/loose.txt").entryOf(root))
    }

    @Test
    fun `the upload of a copy is the directory it was prepared in, and none for another file`() {
        val directory = files.newUploadDirectory()
        val original = copyIn(File(directory, "original").apply { mkdirs() })
        val thumbnail = File(directory, "thumbnail.jpg")

        assertEquals(directory.canonicalFile, files.uploadOf(original.path))
        assertEquals(directory.canonicalFile, files.uploadOf(thumbnail.path))
        assertNull(files.uploadOf(File(cacheDir, "other.pdf").path))
        assertNull(files.uploadOf(""))
    }

    @Test
    fun `camera files are found by their path, and only in the camera directory`() {
        val camera = files.newCameraFile()

        assertEquals(camera.canonicalPath, files.cameraFile(camera.path)?.canonicalPath)
        assertNull(files.cameraFile(copyIn().path))
        assertNull(files.cameraFile(File(camera.parentFile, "../uploads").path))
    }

    @Test
    fun `old leftovers are deleted, recent ones kept`() {
        val now = 1_000_000_000_000L
        val old = copyIn().parentFile!!.apply { setLastModified(now - 8 * DAY) }
        val recent = copyIn().parentFile!!.apply { setLastModified(now - DAY) }
        val oldShot = files.newCameraFile().apply { setLastModified(now - 8 * DAY) }

        files.deleteOlderThan(7 * DAY, nowMillis = now)

        assertFalse(old.exists())
        assertFalse(oldShot.exists())
        assertTrue(recent.exists())
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
