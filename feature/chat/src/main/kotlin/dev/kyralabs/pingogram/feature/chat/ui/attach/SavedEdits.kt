package dev.kyralabs.pingogram.feature.chat.ui.attach

import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.collections.immutable.toImmutableList

/**
 * The edits of the attach preview's photos (`docs/adr/0054-photo-editor.md`) as two flat arrays, which a
 * `SavedStateHandle` holds as they are, for process death. Per item, [ints] holds 0 for a photo without an edit, or 1
 * then its quarter turns, 1 if flipped, its number of lines, and per line its tool, colour and number of points;
 * [floats] holds, per edit, the crop's four fractions, then per line its width and points.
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
