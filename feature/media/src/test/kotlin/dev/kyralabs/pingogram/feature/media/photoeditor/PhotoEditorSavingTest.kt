package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEditHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The photo editor's history, mode and ratio kept in saved state; nothing, or a step it cannot read, gives none. */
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

        PhotoEditorSaving(handle).save(history, state)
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
        PhotoEditorSaving(handle).save(history, PhotoEditorUiState())
        val steps = requireNotNull(handle.get<ArrayList<Bundle>>("photoEditor.steps"))
        handle["photoEditor.steps"] = ArrayList(steps.take(1) + Bundle())

        assertNull(PhotoEditorSaving(handle).history())
    }
}
