package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import kotlinx.collections.immutable.toImmutableList
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Photo edits too long for a saved state (`docs/adr/0054-photo-editor.md` §3), each in a new file beside the photo it
 * is of, in the photo's own directory of [uploads], so it is deleted with it: a version, the crop, the turns, the flip,
 * then the strokes ([writeStrokes]). Only files in `uploads/` are ever written or read. Blocking IO: call it off the
 * main thread.
 */
internal class PhotoEditFiles(
    private val uploads: UploadFiles,
) {
    /** Writes [edit] beside the photo at [photoPath]: the new file's path, or null when it cannot be written. */
    fun write(
        photoPath: String,
        edit: PhotoEdit,
    ): String? {
        if (!uploads.isUpload(photoPath)) return null
        var file: File? = null
        return try {
            file = File.createTempFile(PREFIX, SUFFIX, File(photoPath).parentFile)
            DataOutputStream(BufferedOutputStream(file.outputStream())).use { it.write(edit) }
            file.path
        } catch (_: IOException) {
            file?.delete()
            null
        }
    }

    /**
     * Deletes the edit [write] wrote to [path], and its photo's directory only if nothing is left in it, as when the
     * photo was deleted while the edit was written.
     */
    fun delete(path: String) {
        val file = File(path).takeIf { uploads.isUpload(path) } ?: return
        file.delete()
        file.parentFile?.delete()
    }

    /** The edit [write] wrote to [path]; null when it is gone, damaged or in another version. */
    fun read(path: String): PhotoEdit? =
        try {
            val file = File(path).takeIf { uploads.isUpload(path) } ?: throw IOException("Not an upload")
            DataInputStream(BufferedInputStream(file.inputStream())).use { it.readEdit(file.length()) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun DataOutputStream.write(edit: PhotoEdit) {
        writeInt(VERSION)
        edit.crop.let { crop -> listOf(crop.left, crop.top, crop.right, crop.bottom).forEach(::writeFloat) }
        writeInt(edit.quarterTurns)
        writeBoolean(edit.flipped)
        writeStrokes(edit.strokes)
    }

    private fun DataInputStream.readEdit(length: Long): PhotoEdit {
        require(readInt() == VERSION) { "Another version" }
        return PhotoEdit(
            crop = CropRect(readFloat(), readFloat(), readFloat(), readFloat()),
            quarterTurns = readInt(),
            flipped = readBoolean(),
            strokes = readStrokes(length).toImmutableList(),
        )
    }

    private companion object {
        const val PREFIX = "edit"
        const val SUFFIX = ".bin"
        const val VERSION = 1
    }
}
