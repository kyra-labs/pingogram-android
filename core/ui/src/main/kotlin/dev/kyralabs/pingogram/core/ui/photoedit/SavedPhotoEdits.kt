package dev.kyralabs.pingogram.core.ui.photoedit

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize
import kotlinx.collections.immutable.toImmutableList

/**
 * Keeps [edits], a screen's photos' by item, null for none, under [key] in this saved state, for process death
 * (`docs/adr/0054-photo-editor.md` §3): whole as long as they take at most [EDITS_ROOM] bytes in all, past that by the
 * path of their file ([SavedPhotoEdit.InFile]). An edit no file could be written for is not kept.
 */
fun SavedStateHandle.savePhotoEdits(
    key: String,
    edits: List<SavedPhotoEdit?>,
) {
    var room = EDITS_ROOM
    val whole =
        edits.map { saved ->
            val edit = (saved as? SavedPhotoEdit.Whole)?.edit?.takeIf { it.savedSize <= room }
            edit?.also { room -= it.savedSize }
        }
    val arrays = SavedEdits.of(whole)
    this[key + INTS] = arrays.ints
    this[key + FLOATS] = arrays.floats
    this[key + FILES] = edits.mapTo(ArrayList()) { (it as? SavedPhotoEdit.InFile)?.path.orEmpty() }
}

/** The [count] edits [savePhotoEdits] kept under [key], by item, null for none. */
fun SavedStateHandle.restoredPhotoEdits(
    key: String,
    count: Int,
): List<SavedPhotoEdit?> {
    val ints = get<IntArray>(key + INTS)
    val floats = get<FloatArray>(key + FLOATS)
    val whole = if (ints != null && floats != null) SavedEdits(ints, floats).read(count) else emptyList()
    val files = get<ArrayList<String>>(key + FILES).orEmpty()
    return List(count) { index ->
        val file = files.getOrNull(index)?.ifEmpty { null }
        file?.let(SavedPhotoEdit::InFile) ?: whole.getOrNull(index)?.let(SavedPhotoEdit::Whole)
    }
}

/** How many bytes [edits] leave of [EDITS_ROOM] for another whole one, those in files taking none. */
fun photoEditsRoom(edits: List<SavedPhotoEdit?>): Int =
    EDITS_ROOM - edits.sumOf { (it as? SavedPhotoEdit.Whole)?.edit?.savedSize ?: 0 }

/** How many bytes a screen's whole edits may take in its saved state, all photos together. */
const val EDITS_ROOM = 16 * 1024

/**
 * Photos' edits as two flat arrays, which a `SavedStateHandle` holds as they are. Per item, [ints] holds 0 for a photo
 * without an edit, or 1 then its quarter turns, 1 if flipped, its number of lines, and per line its tool, colour and
 * number of points; [floats] holds, per edit, the crop's four fractions, then per line its width and points.
 */
internal class SavedEdits(
    val ints: IntArray,
    val floats: FloatArray,
) {
    /** The [count] edits these arrays hold, by item, null for none; all null when they hold something else. */
    fun read(count: Int): List<PhotoEdit?> =
        try {
            Reader().run { List(count) { edit() } }
        } catch (_: IndexOutOfBoundsException) {
            List(count) { null }
        } catch (_: IllegalArgumentException) {
            List(count) { null }
        }

    private inner class Reader {
        private var int = 0
        private var float = 0

        fun edit(): PhotoEdit? {
            if (ints[int++] == 0) return null
            val turns = ints[int++]
            val flipped = ints[int++] == 1
            val crop = CropRect(floats[float++], floats[float++], floats[float++], floats[float++])
            val strokes = List(ints[int++]) { stroke() }
            return PhotoEdit(crop, turns, flipped, strokes.toImmutableList())
        }

        private fun stroke(): PhotoStroke {
            val tool = StrokeTool.entries[ints[int++]]
            val color = ints[int++]
            val size = ints[int++] * 2
            val width = floats[float++]
            val points = floats.copyOfRange(float, float + size).also { float += size }
            return PhotoStroke(tool, color, width, points)
        }
    }

    companion object {
        /** [edits], by item, null for a photo without one. */
        fun of(edits: List<PhotoEdit?>): SavedEdits {
            val ints = ArrayList<Int>()
            val floats = ArrayList<Float>()
            edits.forEach { edit ->
                ints += if (edit == null) 0 else 1
                if (edit == null) return@forEach
                ints += listOf(edit.quarterTurns, if (edit.flipped) 1 else 0, edit.strokes.size)
                edit.crop.let { floats += listOf(it.left, it.top, it.right, it.bottom) }
                edit.strokes.forEach { stroke ->
                    ints += listOf(stroke.tool.ordinal, stroke.color, stroke.pointCount)
                    floats += stroke.width
                    floats.addAll(stroke.points.asList())
                }
            }
            return SavedEdits(ints.toIntArray(), floats.toFloatArray())
        }
    }
}

// What follows a key of savePhotoEdits.
private const val INTS = "Ints"
private const val FLOATS = "Floats"
private const val FILES = "Files"
