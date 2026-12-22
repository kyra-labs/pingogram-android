package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit

/**
 * The photo editor (`docs/adr/0054-photo-editor.md`): the [edit] shown, whether there is a step to undo or redo, the
 * tools' [mode], the crop's [ratio] ([portrait] swapping it), how the next line is drawn ([drawing]), the photo's own
 * shape once it is drawn ([sourceAspect]), why it cannot be, and whether leaving asks first ([discarding]). [changed]
 * while the edit is not the one it opened with, which leaving would lose.
 */
@Immutable
data class PhotoEditorUiState(
    val edit: PhotoEdit = PhotoEdit(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val changed: Boolean = false,
    val mode: EditorMode = EditorMode.Crop,
    val ratio: CropRatio = CropRatio.Free,
    val portrait: Boolean = false,
    val drawing: DrawSettings = DrawSettings(),
    val sourceAspect: Float? = null,
    val problem: PhotoProblem? = null,
    val discarding: Boolean = false,
) {
    /** How many times wider than tall the photo shows, turned; null until it is drawn. */
    internal val shownAspect: Float? get() = sourceAspect?.let { CropFrame.shownAspect(it, edit) }

    /** The crop frame's ratio, its width over its height as shown; null when free or before the photo is drawn. */
    internal val frameRatio: Float? get() = shownAspect?.let { ratio.aspect(it, portrait) }
}

/** The editor's tools: cropping, turning and flipping, or drawing. */
enum class EditorMode {
    Crop,
    Draw,
}

/** Why the photo cannot be edited: its file is gone (the cache was cleared), or Android cannot decode it. */
enum class PhotoProblem {
    Missing,
    Unreadable,
}

/** What the user does in the photo editor. */
sealed interface PhotoEditorEvent {
    /** The photo was drawn: it is [aspect] times wider than tall, as stored and upright. */
    data class PhotoShown(
        val aspect: Float,
    ) : PhotoEditorEvent

    /** The photo cannot be drawn, for [problem]. */
    data class PhotoFailed(
        val problem: PhotoProblem,
    ) : PhotoEditorEvent

    data class ChooseMode(
        val mode: EditorMode,
    ) : PhotoEditorEvent

    /** The crop frame, fractions of the photo as shown, once a drag, pinch or screen reader action ends. */
    data class Cropped(
        val frame: CropRect,
    ) : PhotoEditorEvent

    data class ChooseRatio(
        val ratio: CropRatio,
    ) : PhotoEditorEvent

    data object TogglePortrait : PhotoEditorEvent

    /** Turns the photo 90° counter-clockwise. */
    data object Rotate : PhotoEditorEvent

    /** Mirrors the photo left to right, as it shows. */
    data object Flip : PhotoEditorEvent

    data class ChooseTool(
        val tool: DrawTool,
    ) : PhotoEditorEvent

    data class ChooseInk(
        val ink: Ink,
    ) : PhotoEditorEvent

    /** One of the five sizes, 0 the thinnest. */
    data class ChooseSize(
        val size: Int,
    ) : PhotoEditorEvent

    /** A line was drawn, once the finger lifted. */
    data class Drew(
        val stroke: PhotoStroke,
    ) : PhotoEditorEvent

    /** The eraser touched the lines at [indices] of the edit's strokes, which go, once the finger lifted. */
    data class Erased(
        val indices: Set<Int>,
    ) : PhotoEditorEvent

    /** Removes every line, itself a step to undo. */
    data object ClearDrawing : PhotoEditorEvent

    /** Back to the photo as it was, itself a step to undo. */
    data object Reset : PhotoEditorEvent

    data object Undo : PhotoEditorEvent

    data object Redo : PhotoEditorEvent

    /** Close or back: leaves at once without changes, asks first with them. */
    data object Close : PhotoEditorEvent

    data object KeepEditing : PhotoEditorEvent

    data object Discard : PhotoEditorEvent

    data object Done : PhotoEditorEvent
}

/** What the photo editor's screen does once. */
sealed interface PhotoEditorEffect {
    /** Leaves, the photo as it was. */
    data object Close : PhotoEditorEffect

    /** Hands [edit] to the screen that opened the editor, and leaves. */
    data class Finish(
        val edit: SavedPhotoEdit,
    ) : PhotoEditorEffect

    /** Says, politely, what a tap did that the photo alone may not show: a turn or a flip, or the reset. */
    data class Announce(
        val change: EditChange,
    ) : PhotoEditorEffect
}

/** A change a screen reader hears ("Turned 90°"). */
enum class EditChange {
    Turned,
    Flipped,
    Reset,
}
