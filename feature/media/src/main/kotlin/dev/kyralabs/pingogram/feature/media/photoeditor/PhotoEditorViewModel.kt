package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Editing the route's photo before it is sent (`docs/adr/0054-photo-editor.md`): crop, ratio, turn, flip, drawing and
 * reset as steps of a [PhotoEditHistory] to undo and redo, all kept across process death ([PhotoEditorSaving]). Nothing
 * here touches the photo: "Done" hands the edit to the screen that opened the editor ([PhotoEditorEffect.Finish]),
 * which applies it; leaving with changes asks first. Lines too long for the saved state are kept in a file
 * ([DrawingKeeper]) while the editor is open; after a process death, what comes in meanwhile waits until they are read
 * back.
 */
@HiltViewModel(assistedFactory = PhotoEditorViewModel.Factory::class)
class PhotoEditorViewModel internal constructor(
    route: PhotoEditorRoute,
    handle: SavedStateHandle,
    drawings: PhotoDrawingRepository,
    started: Bundle?,
) : ViewModel() {
    @AssistedInject
    constructor(
        @Assisted started: Bundle?,
        handle: SavedStateHandle,
        drawings: PhotoDrawingRepository,
    ) : this(handle.toRoute<PhotoEditorRoute>(), handle, drawings, started)

    /** Makes the editor that opens on [started], the photo's previous edit as a [PhotoEditBundle], if it has one. */
    @AssistedFactory
    interface Factory {
        fun create(started: Bundle?): PhotoEditorViewModel
    }

    /** The photo's file, which the screen draws. */
    internal val path = route.path

    /** The edit the editor opened with, the photo's previous one or none: leaving with any other asks first. */
    private val start = PhotoEditBundle.read(started) ?: PhotoEdit()
    private val saving = PhotoEditorSaving(handle, started)
    private var history = saving.history() ?: PhotoEditHistory.startingAt(start)
    private val state = MutableStateFlow(saving.restore(PhotoEditorUiState()).showing(history, start))
    val uiState: StateFlow<PhotoEditorUiState> = state.asStateFlow()

    private val effectChannel = Channel<PhotoEditorEffect>(Channel.BUFFERED)
    val effects: Flow<PhotoEditorEffect> = effectChannel.receiveAsFlow()

    private val keeper = DrawingKeeper(saving, drawings, viewModelScope)

    /** What came in while the lines saved in a file are read back; null once they are. */
    private var held: MutableList<PhotoEditorEvent>? = null

    /** Whether the editor is leaving: a second "Done" or close while it goes does nothing. */
    private var leaving = false

    init {
        addCloseable { keeper.discard() }
        if (saving.drawingInFile) {
            held = mutableListOf()
            viewModelScope.launch {
                keeper.restore(history)?.let(::step)
                val waited = held.orEmpty()
                held = null
                waited.forEach(::apply)
            }
        }
    }

    fun onEvent(event: PhotoEditorEvent) {
        val waiting = held
        if (waiting != null) waiting += event else apply(event)
    }

    private fun apply(event: PhotoEditorEvent) {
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
            PhotoEditorEvent.Close -> leave(PhotoEditorEffect.Close, asking = true)
            PhotoEditorEvent.KeepEditing -> state.update { it.copy(discarding = false) }
            PhotoEditorEvent.Discard -> leave(PhotoEditorEffect.Close)
            PhotoEditorEvent.Done -> leave(PhotoEditorEffect.Finish(history.current))
        }
    }

    /** A new ratio fits the largest such frame around the current one's centre. */
    private fun chooseRatio(ratio: CropRatio) {
        tools { it.copy(ratio = ratio) }
        state.value.fitted(history.current)?.let { push(it) }
    }

    private fun togglePortrait() {
        tools { it.copy(portrait = !it.portrait) }
        if (state.value.ratio.portraitSwaps) state.value.fitted(history.current)?.let { push(it) }
    }

    /** The frame turns with the photo, so a fixed ratio's frame turns from wide to tall, or back ([facingFrame]). */
    private fun rotate() = push(history.current.turnedCounterClockwise(), EditChange.Turned)

    /** Says so only when something was reset. */
    private fun reset() {
        val before = state.value
        tools { it.copy(ratio = CropRatio.Free, portrait = false) }
        step(history.reset())
        if (state.value != before) effectChannel.trySend(PhotoEditorEffect.Announce(EditChange.Reset))
    }

    /**
     * Leaves once, with [effect]; with changes and [asking], asks first instead. Nothing once it is leaving, so a close
     * after "Done" does not show the question while the editor goes.
     */
    private fun leave(
        effect: PhotoEditorEffect,
        asking: Boolean = false,
    ) {
        if (leaving) return
        if (asking && state.value.changed) {
            state.update { it.copy(discarding = true) }
        } else {
            leaving = true
            effectChannel.trySend(effect)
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
        tools { it.showing(next, start).facingFrame() }
    }

    /** Changes what the screen shows of the tools, and keeps it with the history. */
    private inline fun tools(change: (PhotoEditorUiState) -> PhotoEditorUiState) {
        state.update(change)
        keeper.save(history, state.value)
    }
}

/** [edit] with the largest frame of this ratio around its frame's centre; null until the photo is drawn. */
private fun PhotoEditorUiState.fitted(edit: PhotoEdit): PhotoEdit? =
    shownAspect?.let { aspect ->
        CropFrame.showing(edit, CropFrame.fitted(CropFrame.shown(edit), aspect, frameRatio))
    }

/**
 * With a ratio "Portrait" swaps, portrait while the frame shows taller than wide: a turn, an undo or a redo moves the
 * frame, and the toggle follows it, so the next drag keeps the frame's shape.
 */
private fun PhotoEditorUiState.facingFrame(): PhotoEditorUiState {
    val aspect = shownAspect?.takeIf { ratio.portraitSwaps } ?: return this
    val frame = CropFrame.shown(edit)
    return copy(portrait = frame.width * aspect < frame.height)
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
