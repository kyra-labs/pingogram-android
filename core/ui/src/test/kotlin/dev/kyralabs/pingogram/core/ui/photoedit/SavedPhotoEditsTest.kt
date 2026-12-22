package dev.kyralabs.pingogram.core.ui.photoedit

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Photos' edits in a `SavedStateHandle`, read back as they were, whole or by their file's path. */
class SavedPhotoEditsTest {
    @Test
    fun `photo edits read back as they were saved, by item`() {
        val edits =
            listOf(
                PhotoEdit(CropRect(0.1f, 0.2f, 0.9f, 0.7f), quarterTurns = 3, flipped = true),
                null,
                PhotoEdit(
                    strokes =
                        persistentListOf(
                            PhotoStroke(StrokeTool.Pen, 0xFF00FF00.toInt(), 0.01f, floatArrayOf(0.1f, 0.1f)),
                            PhotoStroke(StrokeTool.Marker, -1, 0.03f, floatArrayOf(0.2f, 0.3f, 0.4f, 0.5f)),
                        ),
                ),
            )
        val saved = SavedEdits.of(edits)

        assertEquals(edits, SavedEdits(saved.ints, saved.floats).read(edits.size))
    }

    @Test
    fun `saved edits that are cut short or name no tool read as no edits`() {
        val saved =
            SavedEdits.of(
                listOf(
                    PhotoEdit(strokes = persistentListOf(PhotoStroke(StrokeTool.Pen, 0, 0.01f, floatArrayOf(0f, 0f)))),
                ),
            )

        assertEquals(listOf(null), SavedEdits(saved.ints, saved.floats.copyOf(saved.floats.size - 1)).read(1))
        assertEquals(listOf(null), SavedEdits(saved.ints.copyOf().also { it[4] = 99 }, saved.floats).read(1))
    }

    @Test
    fun `edits come back by item, whole or by their file, and only as many as there is room for`() {
        val turned = SavedPhotoEdit.Whole(PhotoEdit(quarterTurns = 1))
        val inFile = SavedPhotoEdit.InFile("/cache/uploads/a/edit1.bin")
        val drawn = SavedPhotoEdit.Whole(drawn(points = EDITS_ROOM / 2 / BYTES_A_POINT))
        val handle = SavedStateHandle()

        handle.savePhotoEdits("key", listOf(turned, null, inFile, drawn, drawn))

        assertEquals(listOf(turned, null, inFile, drawn, null), handle.restoredPhotoEdits("key", count = 5))
        assertEquals(List(2) { null }, handle.restoredPhotoEdits("other", count = 2))
    }

    @Test
    fun `whole edits take room, those in files none`() {
        val drawn = drawn(points = 100)
        val inFile = SavedPhotoEdit.InFile("/cache/uploads/a/edit1.bin")

        assertEquals(EDITS_ROOM, photoEditsRoom(listOf(null, inFile)))
        assertEquals(EDITS_ROOM - drawn.savedSize, photoEditsRoom(listOf(SavedPhotoEdit.Whole(drawn), inFile)))
    }

    private fun drawn(points: Int) =
        PhotoEdit(strokes = persistentListOf(PhotoStroke(StrokeTool.Pen, 0, 0.01f, FloatArray(points * 2))))

    private companion object {
        const val BYTES_A_POINT = 2 * Float.SIZE_BYTES
    }
}
