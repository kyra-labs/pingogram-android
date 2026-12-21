package dev.kyralabs.pingogram.core.domain.photoedit

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

/**
 * The photo editor's undo and redo: every [PhotoEdit] the user went through, [index] the one shown. Drawing, erasing,
 * turning and resetting are all steps; the oldest are dropped past [MAX_STEPS] undos. Plain values, so the screen can
 * save it across process death and rebuild it with this constructor.
 */
data class PhotoEditHistory(
    val steps: ImmutableList<PhotoEdit>,
    val index: Int,
) {
    init {
        require(index in steps.indices) { "The history's index must name one of its steps" }
    }

    val current: PhotoEdit get() = steps[index]
    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < steps.lastIndex

    /** [edit] as the next step, dropping what could be redone; nothing changes if it is what is shown. */
    fun push(edit: PhotoEdit): PhotoEditHistory {
        if (edit == current) return this
        val next =
            steps
                .toPersistentList()
                .builder()
                .apply {
                    subList(index + 1, size).clear()
                    add(edit)
                    if (size > MAX_STEPS + 1) removeAt(0)
                }.build()
        return PhotoEditHistory(next, next.lastIndex)
    }

    fun undo(): PhotoEditHistory = if (canUndo) copy(index = index - 1) else this

    fun redo(): PhotoEditHistory = if (canRedo) copy(index = index + 1) else this

    /** Back to the unedited photo, as a step that can itself be undone. */
    fun reset(): PhotoEditHistory = push(PhotoEdit())

    companion object {
        const val MAX_STEPS = 100

        /** A history that starts at [edit]: the unedited photo, or the edit it was given last time. */
        fun startingAt(edit: PhotoEdit = PhotoEdit()) = PhotoEditHistory(persistentListOf(edit), 0)
    }
}
