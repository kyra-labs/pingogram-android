package dev.kyralabs.pingogram.core.ui.photoedit

import android.os.Bundle
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.collections.immutable.toImmutableList

/**
 * A [PhotoEdit] in plain bundle types (`docs/adr/0054-photo-editor.md` §3): how the photo editor keeps its steps across
 * process death, how it hands its result to the screen that opened it, under [resultKey] in that screen's
 * `SavedStateHandle`, and how it is given the edit to start from, under [START_KEY] in its destination's. The strokes
 * are parallel arrays, their points one array, so a bundle stays small; a long edit handed over is the path of the file
 * that holds it ([writeSaved]).
 */
object PhotoEditBundle {
    /** Where the editor's destination keeps the edit it opens with: the photo's previous edit, if it has one. */
    const val START_KEY = "photoEdit.start"

    /** Where the editor opened with [requestKey] leaves its result, in its caller's saved state. */
    fun resultKey(requestKey: String): String = RESULT_PREFIX + requestKey

    /** [edit] as a bundle that [read] turns back into it. */
    fun write(edit: PhotoEdit): Bundle {
        val strokes = edit.strokes
        val points = FloatArray(strokes.sumOf { it.points.size })
        var next = 0
        strokes.forEach { stroke ->
            stroke.points.copyInto(points, next)
            next += stroke.points.size
        }
        return Bundle().apply {
            putFloatArray(CROP, edit.crop.let { floatArrayOf(it.left, it.top, it.right, it.bottom) })
            putInt(TURNS, edit.quarterTurns)
            putBoolean(FLIPPED, edit.flipped)
            putStringArray(TOOLS, Array(strokes.size) { strokes[it].tool.name })
            putIntArray(COLORS, IntArray(strokes.size) { strokes[it].color })
            putFloatArray(WIDTHS, FloatArray(strokes.size) { strokes[it].width })
            putIntArray(POINT_COUNTS, IntArray(strokes.size) { strokes[it].pointCount })
            putFloatArray(POINTS, points)
        }
    }

    /** The edit [bundle] holds; null without one, or when it holds one this version cannot read. */
    fun read(bundle: Bundle?): PhotoEdit? =
        bundle?.let {
            try {
                readOrThrow(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    /** [saved] as a bundle that [readSaved] turns back into it: the edit, as [write] has it, or its file's path. */
    fun writeSaved(saved: SavedPhotoEdit): Bundle =
        when (saved) {
            is SavedPhotoEdit.Whole -> write(saved.edit)
            is SavedPhotoEdit.InFile -> Bundle().apply { putString(FILE, saved.path) }
        }

    /** What [writeSaved] put into [bundle]; null without one, or when this version cannot read it. */
    fun readSaved(bundle: Bundle?): SavedPhotoEdit? =
        bundle?.getString(FILE)?.let(SavedPhotoEdit::InFile) ?: read(bundle)?.let(SavedPhotoEdit::Whole)

    private fun readOrThrow(bundle: Bundle): PhotoEdit {
        val crop = requireNotNull(bundle.getFloatArray(CROP)) { "No crop" }
        require(crop.size == CROP_SIZE) { "A crop is four fractions" }
        val tools = requireNotNull(bundle.getStringArray(TOOLS)) { "No tools" }
        val colors = requireNotNull(bundle.getIntArray(COLORS)) { "No colours" }
        val widths = requireNotNull(bundle.getFloatArray(WIDTHS)) { "No widths" }
        val counts = requireNotNull(bundle.getIntArray(POINT_COUNTS)) { "No point counts" }
        val points = requireNotNull(bundle.getFloatArray(POINTS)) { "No points" }
        require(colors.size == tools.size && widths.size == tools.size && counts.size == tools.size) {
            "One tool, colour, width and point count a stroke"
        }
        require(counts.all { it >= 0 } && counts.sum() * 2 == points.size) { "The points are the strokes' points" }
        var next = 0
        val strokes =
            tools.indices.map { index ->
                val end = next + counts[index] * 2
                val stroke = points.copyOfRange(next, end)
                next = end
                PhotoStroke(StrokeTool.valueOf(tools[index]), colors[index], widths[index], stroke)
            }
        return PhotoEdit(
            crop = CropRect(crop[0], crop[1], crop[2], crop.last()),
            quarterTurns = bundle.getInt(TURNS),
            flipped = bundle.getBoolean(FLIPPED),
            strokes = strokes.toImmutableList(),
        )
    }

    private const val RESULT_PREFIX = "photoEdit."
    private const val FILE = "file"
    private const val CROP = "crop"
    private const val CROP_SIZE = 4
    private const val TURNS = "quarterTurns"
    private const val FLIPPED = "flipped"
    private const val TOOLS = "strokeTools"
    private const val COLORS = "strokeColors"
    private const val WIDTHS = "strokeWidths"
    private const val POINT_COUNTS = "strokePointCounts"
    private const val POINTS = "strokePoints"
}
