package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The photo editor's history, mode and ratio kept in saved state, within its budget; nothing, or a step it cannot
 * read, gives none.
 */
@RunWith(RobolectricTestRunner::class)
class PhotoEditorSavingTest {
    private val handle = SavedStateHandle()

    @Test
    fun `the history, its position, the mode, the ratio and the drawing settings come back`() {
        val history =
            PhotoEditHistory
                .startingAt()
                .push(PhotoEdit(crop = CropRect(0.1f, 0.2f, 0.8f, 0.9f)))
                .push(PhotoEdit(crop = CropRect(0.1f, 0.2f, 0.8f, 0.9f), quarterTurns = 1))
                .undo()
        val state =
            PhotoEditorUiState(
                mode = EditorMode.Draw,
                ratio = CropRatio.SixteenNine,
                portrait = true,
                drawing = DrawSettings(DrawTool.Eraser, Ink.Tertiary, size = 4),
            )

        PhotoEditorSaving(handle).save(history, state, filed = null)
        val saving = PhotoEditorSaving(handle)

        assertEquals(history, saving.history())
        assertEquals(state, saving.restore(PhotoEditorUiState()))
    }

    @Test
    fun `nothing saved gives no history and leaves the tools as they are`() {
        val saving = PhotoEditorSaving(handle)

        assertNull(saving.history())
        assertEquals(PhotoEditorUiState(), saving.restore(PhotoEditorUiState()))
    }

    @Test
    fun `a step this version cannot read drops the history`() {
        val history = PhotoEditHistory.startingAt().push(PhotoEdit(flipped = true))
        PhotoEditorSaving(handle).save(history, PhotoEditorUiState(), filed = null)
        val steps = requireNotNull(handle.get<ArrayList<Bundle>>("photoEditor.steps"))
        handle["photoEditor.steps"] = ArrayList(steps.take(1) + Bundle())

        assertNull(PhotoEditorSaving(handle).history())
    }

    @Test
    fun `a long history keeps the step shown and the newest undos within the budget`() {
        val lines = List(LINES) { longLine(it, pairs = 20) }
        val drawn =
            lines.indices.fold(PhotoEditHistory.startingAt()) { history, index ->
                history.push(PhotoEdit(strokes = lines.take(index + 1).toImmutableList()))
            }
        val history = drawn.undo().undo()

        PhotoEditorSaving(handle).save(history, PhotoEditorUiState(), filed = null)
        val restored = requireNotNull(PhotoEditorSaving(handle).history())

        assertTrue(savedSize(handle) <= PhotoEditorSaving.BUDGET)
        assertEquals(history.current, restored.current)
        assertTrue("Some undos come back", restored.canUndo)
        assertTrue("Only the oldest are left out", restored.steps.size < history.steps.size)
        val first = history.index - restored.index
        assertEquals(history.steps.subList(first, history.index + 1), restored.steps)
    }

    @Test
    fun `a drawing too long for the budget goes to a file, and the step keeps the rest without it`() {
        val lines = List(LINES * 2) { longLine(it, pairs = 100) }.toImmutableList()
        val edit = PhotoEdit(crop = CropRect(0.1f, 0.2f, 0.8f, 0.9f), quarterTurns = 1, strokes = lines)
        val history = PhotoEditHistory.startingAt().push(edit)
        val saving = PhotoEditorSaving(handle)

        val toFile = saving.save(history, PhotoEditorUiState(), filed = null)

        assertSame(lines, toFile)
        assertNull("Nothing is saved until the lines are in their file", saving.history())

        assertNull(saving.save(history, PhotoEditorUiState(), filed = lines))
        val restored = PhotoEditorSaving(handle)

        assertTrue(savedSize(handle) <= PhotoEditorSaving.BUDGET)
        assertTrue(restored.drawingInFile)
        assertEquals(saving.drawingName, restored.drawingName)
        assertEquals(PhotoEditHistory.startingAt(edit.copy(strokes = persistentListOf())), restored.history())
    }

    private companion object {
        const val LINES = 40
    }
}
