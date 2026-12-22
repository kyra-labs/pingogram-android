package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * The editor in [handle], across process death (`docs/adr/0054-photo-editor.md` §8): the mode, the ratio, how the next
 * line is drawn, and as much of the history as fits [BUDGET] bytes with them and with [started] (the edit it opened
 * with, which the editor's destination keeps), each step a [PhotoEditBundle]. The step shown comes first, then those
 * undo goes back to, newest first, then those redo goes to, so a restored editor loses only its oldest steps. When the step shown does not fit on its own, its lines go to a file under [drawingName]
 * ([PhotoDrawingRepository]) and the saved state keeps that step alone, without them. A step this version cannot read
 * drops the history.
 */
internal class PhotoEditorSaving(
    private val handle: SavedStateHandle,
    started: Bundle? = null,
) {
    /** The name this editor's lines are kept in a file under, when they are; the same after a process death. */
    val drawingName: String = handle[DRAWING] ?: PhotoDrawingRepository.newName().also { handle[DRAWING] = it }

    /** What [started], the edit the editor opened with, takes of the same saved state, where its opener keeps it. */
    private val startSize = started?.let(::parcelled) ?: 0

    /** Whether the saved step's lines are in [drawingName]'s file rather than in the saved state. */
    val drawingInFile: Boolean get() = handle[IN_FILE] ?: false

    /** The history as it was saved; null when nothing was. */
    fun history(): PhotoEditHistory? {
        val steps = handle.get<ArrayList<Bundle>>(STEPS)?.map { PhotoEditBundle.read(it) }
        val index = handle.get<Int>(INDEX) ?: 0
        return steps
            ?.takeIf { it.isNotEmpty() && null !in it && index in it.indices }
            ?.let { PhotoEditHistory(it.filterNotNull().toImmutableList(), index) }
    }

    /** [state]'s mode, ratio and drawing settings as they were saved, or as [state] has them when nothing was. */
    fun restore(state: PhotoEditorUiState): PhotoEditorUiState =
        state.copy(
            mode = EditorMode.entries.firstOrNull { it.name == handle.get<String>(MODE) } ?: state.mode,
            ratio = CropRatio.entries.firstOrNull { it.name == handle.get<String>(RATIO) } ?: state.ratio,
            portrait = handle[PORTRAIT] ?: state.portrait,
            drawing =
                DrawSettings(
                    tool = DrawTool.entries.firstOrNull { it.name == handle.get<String>(TOOL) } ?: state.drawing.tool,
                    ink = Ink.entries.firstOrNull { it.name == handle.get<String>(INK) } ?: state.drawing.ink,
                    size = handle.get<Int>(SIZE)?.takeIf { it in 0 until DrawSettings.SIZES } ?: state.drawing.size,
                ),
        )

    /**
     * Keeps what [state] shows of the tools and as much of [history] as fits. Returns the lines to keep in the file
     * first when the step shown does not fit and [filed], the lines the file holds, are not its own: the history saved
     * before stays until they are kept.
     */
    fun save(
        history: PhotoEditHistory,
        state: PhotoEditorUiState,
        filed: List<PhotoStroke>?,
    ): List<PhotoStroke>? {
        saveTools(state)
        val shown = history.current
        val room = BUDGET - TOOLS_ROOM - startSize
        val measured = measure(shown, room)
        return when {
            measured != null -> {
                saveSteps(history, measured, room)
                null
            }

            filed === shown.strokes -> {
                keep(listOf(PhotoEditBundle.write(shown.copy(strokes = persistentListOf()))), index = 0, inFile = true)
                null
            }

            else -> {
                shown.strokes
            }
        }
    }

    /** The step shown, the steps undo goes back to while they fit, then those redo goes to. */
    private fun saveSteps(
        history: PhotoEditHistory,
        shown: Measured,
        room: Int,
    ) {
        val steps = ArrayDeque(listOf(shown.bundle))
        var left = room - shown.size
        var first = history.index
        var last = history.index
        while (first > 0) {
            val step = measure(history.steps[first - 1], left) ?: break
            steps.addFirst(step.bundle)
            left -= step.size
            first--
        }
        while (first == 0 && last < history.steps.lastIndex) {
            val step = measure(history.steps[last + 1], left) ?: break
            steps.addLast(step.bundle)
            left -= step.size
            last++
        }
        keep(steps, index = history.index - first, inFile = false)
    }

    private fun keep(
        steps: List<Bundle>,
        index: Int,
        inFile: Boolean,
    ) {
        handle[STEPS] = ArrayList(steps)
        handle[INDEX] = index
        handle[IN_FILE] = inFile
    }

    private fun saveTools(state: PhotoEditorUiState) {
        handle[MODE] = state.mode.name
        handle[RATIO] = state.ratio.name
        handle[PORTRAIT] = state.portrait
        handle[TOOL] = state.drawing.tool.name
        handle[INK] = state.drawing.ink.name
        handle[SIZE] = state.drawing.size
    }

    /** [edit] as a bundle with its size in a parcel; null when it takes more than [room] bytes. */
    private fun measure(
        edit: PhotoEdit,
        room: Int,
    ): Measured? {
        // Its points alone take this much: no need to write out a step that cannot fit.
        if (edit.strokes.sumOf { it.points.size } * Float.SIZE_BYTES > room) return null
        val bundle = PhotoEditBundle.write(edit)
        val size = parcelled(bundle)
        return Measured(bundle, size).takeIf { size <= room }
    }

    /** How many bytes [bundle] takes in a parcel. */
    private fun parcelled(bundle: Bundle): Int {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(bundle)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    private class Measured(
        val bundle: Bundle,
        val size: Int,
    )

    companion object {
        /**
         * The most bytes the editor's saved state takes: well under the 50 KB Android advises for a screen's saved
         * state, as a `TransactionTooLargeException` comes near 1 MB for the whole app.
         */
        const val BUDGET = 40 * 1024

        /** What the tools, the position and the drawing's name take at most, kept from the steps' room. */
        private const val TOOLS_ROOM = 1024
        private const val STEPS = "photoEditor.steps"
        private const val INDEX = "photoEditor.index"
        private const val MODE = "photoEditor.mode"
        private const val RATIO = "photoEditor.ratio"
        private const val PORTRAIT = "photoEditor.portrait"
        private const val TOOL = "photoEditor.tool"
        private const val INK = "photoEditor.ink"
        private const val SIZE = "photoEditor.size"
        private const val DRAWING = "photoEditor.drawing"
        private const val IN_FILE = "photoEditor.drawingInFile"
    }
}
