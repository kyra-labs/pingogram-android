package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import kotlinx.collections.immutable.toImmutableList

/**
 * The editor in [handle], across process death (`docs/adr/0054-photo-editor.md` §8): every step of its history as a
 * [PhotoEditBundle], the one shown, the mode, the ratio and how the next line is drawn. A step this version cannot read
 * drops the history.
 */
internal class PhotoEditorSaving(
    private val handle: SavedStateHandle,
) {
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

    /** Keeps [history] and what [state] shows of the tools. */
    fun save(
        history: PhotoEditHistory,
        state: PhotoEditorUiState,
    ) {
        handle[STEPS] = ArrayList(history.steps.map(PhotoEditBundle::write))
        handle[INDEX] = history.index
        handle[MODE] = state.mode.name
        handle[RATIO] = state.ratio.name
        handle[PORTRAIT] = state.portrait
        handle[TOOL] = state.drawing.tool.name
        handle[INK] = state.drawing.ink.name
        handle[SIZE] = state.drawing.size
    }

    private companion object {
        const val STEPS = "photoEditor.steps"
        const val INDEX = "photoEditor.index"
        const val MODE = "photoEditor.mode"
        const val RATIO = "photoEditor.ratio"
        const val PORTRAIT = "photoEditor.portrait"
        const val TOOL = "photoEditor.tool"
        const val INK = "photoEditor.ink"
        const val SIZE = "photoEditor.size"
    }
}
