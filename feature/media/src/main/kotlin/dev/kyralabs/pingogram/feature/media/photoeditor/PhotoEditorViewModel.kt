package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * Editing the route's photo before it is sent (`docs/adr/0054-photo-editor.md`): crop, ratio, turn, flip, drawing and
 * reset as steps of a [PhotoEditHistory] to undo and redo, all kept across process death ([PhotoEditorSaving]). Nothing
 * here touches the photo: "Done" hands the edit to the screen that opened the editor ([PhotoEditorEffect.Finish]),
 * which applies it; leaving with changes asks first.
 */
@HiltViewModel
class PhotoEditorViewModel internal constructor(
    route: PhotoEditorRoute,
    handle: SavedStateHandle,
) : ViewModel() {
    @Inject
    constructor(handle: SavedStateHandle) : this(handle.toRoute<PhotoEditorRoute>(), handle)

    /** The photo's file, which the screen draws. */
    internal val path = route.path

    /** The edit the editor opened with: leaving with any other asks first. */
    private val start = PhotoEdit()
    private val saving = PhotoEditorSaving(handle)
    private var history = saving.history() ?: PhotoEditHistory.startingAt(start)
    private val state = MutableStateFlow(saving.restore(PhotoEditorUiState()).showing(history, start))
    val uiState: StateFlow<PhotoEditorUiState> = state.asStateFlow()

    private val effectChannel = Channel<PhotoEditorEffect>(Channel.BUFFERED)
    val effects: Flow<PhotoEditorEffect> = effectChannel.receiveAsFlow()

    fun onEvent(event: PhotoEditorEvent) {
        when (event) {
            is PhotoEditorEvent.PhotoShown -> state.update { it.copy(sourceAspect = event.aspect, problem = null) }
            is PhotoEditorEvent.PhotoFailed -> state.update { it.copy(problem = event.problem) }
            is PhotoEditorEvent.ChooseMode -> tools { it.copy(mode = event.mode) }
            is PhotoEditorEvent.Cropped -> push(CropFrame.showing(history.current, event.frame))
            is PhotoEditorEvent.ChooseRatio -> chooseRatio(event.ratio)
            PhotoEditorEvent.TogglePortrait -> togglePortrait()
            PhotoEditorEvent.Rotate -> rotate()
            PhotoEditorEvent.Flip -> push(history.current.mirrored(), EditChange.Flipped)
            is PhotoEditorEvent.ChooseTool -> tools { it.copy(drawing = it.drawing.copy(tool = event.tool)) }
            is PhotoEditorEvent.ChooseInk -> tools { it.copy(drawing = it.drawing.copy(ink = event.ink)) }
            is PhotoEditorEvent.ChooseSize -> tools { it.copy(drawing = it.drawing.copy(size = event.size)) }
            is PhotoEditorEvent.Drew -> push(history.current.drawn(history.current.strokes + event.stroke))
            is PhotoEditorEvent.Erased -> push(history.current.erased(event.indices))
            PhotoEditorEvent.ClearDrawing -> push(history.current.drawn(emptyList()))
            PhotoEditorEvent.Reset -> reset()
            PhotoEditorEvent.Undo -> step(history.undo())
            PhotoEditorEvent.Redo -> step(history.redo())
            PhotoEditorEvent.Close -> close()
            PhotoEditorEvent.KeepEditing -> state.update { it.copy(discarding = false) }
            PhotoEditorEvent.Discard -> effectChannel.trySend(PhotoEditorEffect.Close)
            PhotoEditorEvent.Done -> effectChannel.trySend(PhotoEditorEffect.Finish(history.current))
        }
    }

    /** A new ratio fits the largest such frame around the current one's centre. */
    private fun chooseRatio(ratio: CropRatio) {
        tools { it.copy(ratio = ratio) }
        fit()
    }

    private fun togglePortrait() {
        tools { it.copy(portrait = !it.portrait) }
        if (state.value.ratio.portraitSwaps) fit()
    }

    /** The frame turns with the photo, so a fixed ratio's frame turns from wide to tall, or back. */
    private fun rotate() {
        if (state.value.ratio.portraitSwaps) tools { it.copy(portrait = !it.portrait) }
        push(history.current.turnedCounterClockwise(), EditChange.Turned)
    }

    private fun reset() {
        tools { it.copy(ratio = CropRatio.Free, portrait = false) }
        step(history.reset())
        effectChannel.trySend(PhotoEditorEffect.Announce(EditChange.Reset))
    }

    private fun fit() {
        val ui = state.value
        val aspect = ui.shownAspect ?: return
        val frame = CropFrame.fitted(CropFrame.shown(history.current), aspect, ui.frameRatio)
        push(CropFrame.showing(history.current, frame))
    }

    private fun close() {
        if (state.value.changed) {
            state.update { it.copy(discarding = true) }
        } else {
            effectChannel.trySend(PhotoEditorEffect.Close)
        }
    }

    private fun push(
        edit: PhotoEdit,
        change: EditChange? = null,
    ) {
        step(history.push(edit))
        change?.let { effectChannel.trySend(PhotoEditorEffect.Announce(it)) }
    }

    private fun step(next: PhotoEditHistory) {
        history = next
        tools { it.showing(next, start) }
    }

    /** Changes what the screen shows of the tools, and keeps it with the history. */
    private inline fun tools(change: (PhotoEditorUiState) -> PhotoEditorUiState) {
        state.update(change)
        saving.save(history, state.value)
    }
}

/** The edit [history] is at, what it can undo and redo, and whether it differs from [start]. */
private fun PhotoEditorUiState.showing(
    history: PhotoEditHistory,
    start: PhotoEdit,
) = copy(
    edit = history.current,
    canUndo = history.canUndo,
    canRedo = history.canRedo,
    changed = history.current != start,
)

/** This edit with [strokes] as its lines: no step when they are its own (the history drops the same edit). */
private fun PhotoEdit.drawn(strokes: List<PhotoStroke>) = copy(strokes = strokes.toImmutableList())

/** This edit without its lines at [indices]. */
private fun PhotoEdit.erased(indices: Set<Int>) = drawn(strokes.filterIndexed { index, _ -> index !in indices })
