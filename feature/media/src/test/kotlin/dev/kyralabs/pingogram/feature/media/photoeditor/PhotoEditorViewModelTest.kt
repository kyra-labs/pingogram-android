package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.testing.FakePhotoDrawingRepository
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The photo editor's steps: crop, ratios, turns, flips, lines and reset, undone and redone, kept across process death;
 * leaving at once without changes and asking first with them; "Done" handing the edit back. Robolectric, for the
 * bundles the steps are saved as.
 */
@RunWith(RobolectricTestRunner::class)
class PhotoEditorViewModelTest {
    private val handle = SavedStateHandle()
    private val drawings = FakePhotoDrawingRepository()
    private val attachments = FakeAttachmentRepository()
    private val viewModel = editor()

    @Test
    fun `an editor that changed nothing leaves at once`() =
        runTest {
            val ui = viewModel.uiState.value
            assertEquals(PhotoEdit(), ui.edit)
            assertFalse(ui.canUndo || ui.canRedo || ui.changed)

            viewModel.onEvent(PhotoEditorEvent.Close)

            assertEquals(PhotoEditorEffect.Close, viewModel.effects.first())
            assertFalse(viewModel.uiState.value.discarding)
        }

    @Test
    fun `a crop is a step to undo and redo, and leaving with it asks first`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.Cropped(FRAME))
            assertEquals(FRAME, viewModel.uiState.value.edit.crop)
            assertTrue(viewModel.uiState.value.canUndo)

            viewModel.onEvent(PhotoEditorEvent.Undo)
            assertEquals(CropRect.FULL, viewModel.uiState.value.edit.crop)
            assertTrue(viewModel.uiState.value.canRedo)
            assertFalse(viewModel.uiState.value.changed)

            viewModel.onEvent(PhotoEditorEvent.Redo)
            viewModel.onEvent(PhotoEditorEvent.Close)
            assertTrue(viewModel.uiState.value.discarding)
            viewModel.onEvent(PhotoEditorEvent.KeepEditing)
            assertFalse(viewModel.uiState.value.discarding)
            viewModel.onEvent(PhotoEditorEvent.Close)
            viewModel.onEvent(PhotoEditorEvent.Discard)
            assertEquals(PhotoEditorEffect.Close, viewModel.effects.first())
        }

    @Test
    fun `a ratio fits the largest such frame, and portrait swaps it`() {
        viewModel.onEvent(PhotoEditorEvent.PhotoShown(aspect = 4f / 3f))
        viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.Square))
        assertCrop(CropRect(0.125f, 0f, 0.875f, 1f), viewModel.uiState.value.edit.crop)

        viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.SixteenNine))
        assertCrop(CropRect(0f, 0.125f, 1f, 0.875f), viewModel.uiState.value.edit.crop)

        viewModel.onEvent(PhotoEditorEvent.TogglePortrait)
        assertCrop(CropRect(0.2890625f, 0f, 0.7109375f, 1f), viewModel.uiState.value.edit.crop)
        assertEquals(CropRatio.SixteenNine, viewModel.uiState.value.ratio)
        assertTrue(viewModel.uiState.value.portrait)
    }

    @Test
    fun `turning turns the frame with the photo, from wide to tall, and is announced`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.PhotoShown(aspect = 4f / 3f))
            viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.ThreeTwo))

            viewModel.onEvent(PhotoEditorEvent.Rotate)

            val ui = viewModel.uiState.value
            val frame = CropFrame.shown(ui.edit)
            assertEquals(1, ui.edit.quarterTurns)
            assertTrue(ui.portrait)
            assertEquals(2f / 3f, ui.frameRatio!!, TOLERANCE)
            assertEquals(2f / 3f, frame.width * ui.shownAspect!! / frame.height, TOLERANCE)
            assertEquals(PhotoEditorEffect.Announce(EditChange.Turned), viewModel.effects.first())
        }

    @Test
    fun `flipping mirrors the photo as it shows, and is announced`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.Rotate)
            viewModel.onEvent(PhotoEditorEvent.Flip)

            assertEquals(PhotoEdit(quarterTurns = 1).mirrored(), viewModel.uiState.value.edit)
            assertEquals(PhotoEditorEffect.Announce(EditChange.Turned), viewModel.effects.first())
            assertEquals(PhotoEditorEffect.Announce(EditChange.Flipped), viewModel.effects.first())
        }

    @Test
    fun `reset goes back to the photo as it was, as a step to undo`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.PhotoShown(aspect = 1f))
            viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.FourThree))
            viewModel.onEvent(PhotoEditorEvent.Reset)

            assertEquals(PhotoEdit(), viewModel.uiState.value.edit)
            assertEquals(CropRatio.Free, viewModel.uiState.value.ratio)
            assertEquals(PhotoEditorEffect.Announce(EditChange.Reset), viewModel.effects.first())
            viewModel.onEvent(PhotoEditorEvent.Undo)
            assertCrop(CropRect(0f, 0.125f, 1f, 0.875f), viewModel.uiState.value.edit.crop)
        }

    @Test
    fun `done hands the edit back`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.Cropped(FRAME))
            viewModel.onEvent(PhotoEditorEvent.Done)

            assertEquals(PhotoEditorEffect.Finish(CROPPED), viewModel.effects.first())
        }

    @Test
    fun `the steps, the mode and the ratio come back after process death`() {
        viewModel.onEvent(PhotoEditorEvent.Cropped(FRAME))
        viewModel.onEvent(PhotoEditorEvent.Rotate)
        viewModel.onEvent(PhotoEditorEvent.Undo)
        viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.Original))
        viewModel.onEvent(PhotoEditorEvent.ChooseMode(EditorMode.Draw))

        val restored = editor().uiState.value

        assertEquals(PhotoEdit(crop = FRAME), restored.edit)
        assertTrue(restored.canUndo && restored.canRedo && restored.changed)
        assertEquals(CropRatio.Original, restored.ratio)
        assertEquals(EditorMode.Draw, restored.mode)
        assertNull(restored.sourceAspect)
    }

    @Test
    fun `a photo that cannot be drawn says why`() {
        viewModel.onEvent(PhotoEditorEvent.PhotoFailed(PhotoProblem.Missing))

        assertEquals(PhotoProblem.Missing, viewModel.uiState.value.problem)
    }

    @Test
    fun `lines drawn, erased and cleared are steps to undo, and the drawing settings come back`() {
        viewModel.onEvent(PhotoEditorEvent.ChooseTool(DrawTool.Marker))
        viewModel.onEvent(PhotoEditorEvent.ChooseInk(Ink.Yellow))
        viewModel.onEvent(PhotoEditorEvent.ChooseSize(3))
        viewModel.onEvent(PhotoEditorEvent.Drew(LINE))
        viewModel.onEvent(PhotoEditorEvent.Drew(DOT))
        assertEquals(listOf(LINE, DOT), viewModel.uiState.value.edit.strokes)
        assertTrue(viewModel.uiState.value.changed)

        viewModel.onEvent(PhotoEditorEvent.Erased(setOf(0)))
        assertEquals(listOf(DOT), viewModel.uiState.value.edit.strokes)
        viewModel.onEvent(PhotoEditorEvent.Undo)
        assertEquals(listOf(LINE, DOT), viewModel.uiState.value.edit.strokes)

        viewModel.onEvent(PhotoEditorEvent.ClearDrawing)
        assertEquals(emptyList<PhotoStroke>(), viewModel.uiState.value.edit.strokes)
        viewModel.onEvent(PhotoEditorEvent.Undo)
        assertEquals(listOf(LINE, DOT), viewModel.uiState.value.edit.strokes)

        assertEquals(DrawSettings(DrawTool.Marker, Ink.Yellow, size = 3), editor().uiState.value.drawing)
    }

    @Test
    fun `erasing nothing and clearing no lines are no steps`() {
        viewModel.onEvent(PhotoEditorEvent.Erased(emptySet()))
        viewModel.onEvent(PhotoEditorEvent.ClearDrawing)

        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun `a drawing too long for the saved state comes back from its file after a process death`() {
        repeat(LONG_DRAWING) { viewModel.onEvent(PhotoEditorEvent.Drew(longLine(it, pairs = 100))) }
        idle()
        val drawn = viewModel.uiState.value.edit

        val restored = editor()
        idle()

        assertTrue(savedSize(handle) <= PhotoEditorSaving.BUDGET)
        assertEquals(drawn, restored.uiState.value.edit)
        assertTrue(restored.uiState.value.changed)
    }

    @Test
    fun `what comes in while the drawing is read back waits for it`() {
        repeat(LONG_DRAWING) { viewModel.onEvent(PhotoEditorEvent.Drew(longLine(it, pairs = 100))) }
        idle()
        val drawn = viewModel.uiState.value.edit

        val read = CompletableDeferred<Unit>()
        drawings.beforeRead = { read.await() }

        val restored = editor()
        restored.onEvent(PhotoEditorEvent.Flip)
        idle()
        assertEquals("Nothing happens before the lines are back", PhotoEdit(), restored.uiState.value.edit)
        read.complete(Unit)
        idle()

        assertEquals(drawn.mirrored(), restored.uiState.value.edit)
        assertTrue(restored.uiState.value.canUndo)
    }

    @Test
    fun `a drawing whose file cannot be read comes back without its lines`() {
        viewModel.onEvent(PhotoEditorEvent.Rotate)
        repeat(LONG_DRAWING) { viewModel.onEvent(PhotoEditorEvent.Drew(longLine(it, pairs = 100))) }
        idle()
        drawings.failing = true

        val restored = editor()
        idle()

        assertEquals(PhotoEdit(quarterTurns = 1), restored.uiState.value.edit)
    }

    @Test
    fun `lines drawn while their file is written wait for it, and the file ends with the last of them`() {
        val written = CompletableDeferred<Unit>()
        drawings.beforeKeep = { written.await() }
        repeat(LONG_DRAWING) { viewModel.onEvent(PhotoEditorEvent.Drew(longLine(it, pairs = 100))) }
        idle()
        written.complete(Unit)
        idle()

        assertEquals(1, drawings.mostWriters)
        assertEquals(viewModel.uiState.value.edit.strokes, drawings.kept.values.single())
        val restored = editor()
        idle()
        assertEquals(viewModel.uiState.value.edit, restored.uiState.value.edit)
    }

    @Test
    fun `turning with a fixed ratio, then undoing, keeps the frame's shape for the next drag`() {
        viewModel.onEvent(PhotoEditorEvent.PhotoShown(aspect = 4f / 3f))
        viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.ThreeTwo))
        viewModel.onEvent(PhotoEditorEvent.Rotate)
        assertTrue(viewModel.uiState.value.portrait)

        viewModel.onEvent(PhotoEditorEvent.Undo)
        assertFalse(viewModel.uiState.value.portrait)
        assertEquals(3f / 2f, viewModel.uiState.value.frameRatio!!, TOLERANCE)

        viewModel.onEvent(PhotoEditorEvent.Redo)
        assertTrue(viewModel.uiState.value.portrait)
        assertEquals(2f / 3f, viewModel.uiState.value.frameRatio!!, TOLERANCE)
    }

    @Test
    fun `reset says so only when it resets something`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.Reset)
            viewModel.onEvent(PhotoEditorEvent.Flip)

            assertEquals(PhotoEditorEffect.Announce(EditChange.Flipped), viewModel.effects.first())
        }

    @Test
    fun `done twice, or closing while it leaves, finishes once and asks nothing`() =
        runTest {
            viewModel.onEvent(PhotoEditorEvent.Cropped(FRAME))
            viewModel.onEvent(PhotoEditorEvent.Done)
            viewModel.onEvent(PhotoEditorEvent.Done)
            viewModel.onEvent(PhotoEditorEvent.Discard)
            viewModel.onEvent(PhotoEditorEvent.Close)

            assertEquals(PhotoEditorEffect.Finish(CROPPED), viewModel.effects.first())
            assertNull(withTimeoutOrNull(1_000) { viewModel.effects.first() })
            // The changes are not asked about while the editor goes.
            assertFalse(viewModel.uiState.value.discarding)
        }

    @Test
    fun `the steps come back the same through a real saved state, parcelled as Android does`() {
        viewModel.onEvent(PhotoEditorEvent.PhotoShown(aspect = 4f / 3f))
        viewModel.onEvent(PhotoEditorEvent.ChooseRatio(CropRatio.ThreeTwo))
        viewModel.onEvent(PhotoEditorEvent.Rotate)
        viewModel.onEvent(PhotoEditorEvent.ChooseMode(EditorMode.Draw))
        viewModel.onEvent(PhotoEditorEvent.Drew(LINE))
        viewModel.onEvent(PhotoEditorEvent.Undo)
        val before = viewModel.uiState.value

        val parcel = Parcel.obtain()
        val restored =
            try {
                parcel.writeBundle(handle.savedStateProvider().saveState())
                parcel.setDataPosition(0)
                SavedStateHandle.createHandle(parcel.readBundle(javaClass.classLoader), null)
            } finally {
                parcel.recycle()
            }
        val after = editor(handle = restored).uiState.value

        assertEquals(before.copy(sourceAspect = null), after)
        assertTrue(after.canRedo)
    }

    @Test
    fun `an editor given the photo's last edit opens on it, unchanged, and resets to the photo itself`() {
        val previous = PhotoEdit(crop = FRAME, quarterTurns = 1, strokes = persistentListOf(LINE))

        val editor = editor(PhotoEditBundle.write(previous))
        assertEquals(previous, editor.uiState.value.edit)
        assertFalse(editor.uiState.value.changed || editor.uiState.value.canUndo)

        editor.onEvent(PhotoEditorEvent.Reset)
        assertEquals(PhotoEdit(), editor.uiState.value.edit)
        assertTrue(editor.uiState.value.changed)
    }

    @Test
    fun `the last edit it opened with counts against the saved state's budget`() {
        val lines = List(LONG_DRAWING / 4) { longLine(it, pairs = 100) }
        val started = PhotoEditBundle.write(PhotoEdit(strokes = lines.toPersistentList()))
        val editor = editor(started)

        repeat(LONG_DRAWING / 4) { editor.onEvent(PhotoEditorEvent.Drew(longLine(it + LONG_DRAWING, pairs = 100))) }
        idle()

        val startedSize = savedSize(SavedStateHandle(mapOf(PhotoEditBundle.START_KEY to started)))
        assertTrue(savedSize(handle) + startedSize <= PhotoEditorSaving.BUDGET)
    }

    @Test
    fun `an edit too long for its opener's saved state is handed over in a file, and opens from it`() =
        runTest {
            val editor = editor()
            repeat(LONG_DRAWING) { editor.onEvent(PhotoEditorEvent.Drew(longLine(it, pairs = 100))) }
            val drawn = editor.uiState.value.edit
            editor.onEvent(PhotoEditorEvent.Done)
            idle()

            val handed = (editor.effects.first() as PhotoEditorEffect.Finish).edit
            assertEquals(drawn, attachments.editFiles[(handed as SavedPhotoEdit.InFile).path])

            val again = editor(PhotoEditBundle.writeSaved(handed), SavedStateHandle())
            idle()
            assertEquals(drawn, again.uiState.value.edit)
            assertFalse(again.uiState.value.changed || again.uiState.value.canUndo)

            // Unchanged, it goes back as it came, not into another file.
            again.onEvent(PhotoEditorEvent.Done)
            idle()
            assertEquals(PhotoEditorEffect.Finish(handed), again.effects.first())
            assertEquals(1, attachments.editFiles.size)
        }

    @Test
    fun `an editor whose previous edit's file is gone opens on the photo itself`() =
        runTest {
            val editor = editor(PhotoEditBundle.writeSaved(SavedPhotoEdit.InFile("/uploads/1/gone.bin")))
            idle()
            assertEquals(PhotoEdit(), editor.uiState.value.edit)

            editor.onEvent(PhotoEditorEvent.Done)
            idle()
            assertEquals(PhotoEditorEffect.Finish(SavedPhotoEdit.Whole(PhotoEdit())), editor.effects.first())
        }

    @Test
    fun `after a process death, an editor that opened from a file knows what changed since`() {
        attachments.editFiles[IN_FILE.path] = PhotoEdit(quarterTurns = 1)
        val started = PhotoEditBundle.writeSaved(IN_FILE)
        editor(started).let {
            idle()
            it.onEvent(PhotoEditorEvent.Rotate)
        }

        val restored = editor(started)
        idle()
        assertEquals(PhotoEdit(quarterTurns = 2), restored.uiState.value.edit)
        assertTrue(restored.uiState.value.changed)
        restored.onEvent(PhotoEditorEvent.Undo)
        assertFalse(restored.uiState.value.changed)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun editor(
        started: Bundle? = null,
        handle: SavedStateHandle = this.handle,
    ) = PhotoEditorViewModel(PhotoEditorRoute(PATH, "attach-1"), handle, drawings, attachments, started)

    private fun assertCrop(
        expected: CropRect,
        actual: CropRect,
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE)
        assertEquals(expected.top, actual.top, TOLERANCE)
        assertEquals(expected.right, actual.right, TOLERANCE)
        assertEquals(expected.bottom, actual.bottom, TOLERANCE)
    }

    private companion object {
        val LINE =
            PhotoStroke(StrokeTool.Marker, color = -256, width = 0.03f, points = floatArrayOf(0.1f, 0.1f, 0.5f, 0.6f))
        val DOT = PhotoStroke(StrokeTool.Pen, color = -1, width = 0.01f, points = floatArrayOf(0.4f, 0.4f))
        const val PATH = "/uploads/1/photo.jpg"
        val IN_FILE = SavedPhotoEdit.InFile("/uploads/1/edit1.bin")
        const val TOLERANCE = 1e-4f
        const val LONG_DRAWING = 80
        val FRAME = CropRect(0.1f, 0.2f, 0.8f, 0.9f)
        val CROPPED = SavedPhotoEdit.Whole(PhotoEdit(crop = FRAME))
    }
}
