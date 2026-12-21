package dev.kyralabs.pingogram.core.domain.photoedit

import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** [PhotoEditHistory]: undo, redo and reset over the editor's steps. */
class PhotoEditHistoryTest {
    private val turned = PhotoEdit(quarterTurns = 1)
    private val flipped = PhotoEdit(flipped = true)
    private val cropped = PhotoEdit(crop = CropRect(0f, 0f, 0.5f, 0.5f))

    @Test
    fun `undo and redo walk the steps and stop at either end`() {
        val history = PhotoEditHistory.startingAt().push(turned).push(flipped)
        assertEquals(turned, history.undo().current)
        assertEquals(PhotoEdit(), history.undo().undo().current)
        assertFalse(history.undo().undo().canUndo)
        assertEquals(history.undo().undo(), history.undo().undo().undo())
        assertEquals(
            flipped,
            history
                .undo()
                .undo()
                .redo()
                .redo()
                .current,
        )
        assertFalse(history.canRedo)
        assertSame(history, history.redo())
    }

    @Test
    fun `a new step after an undo drops what could be redone`() {
        val history =
            PhotoEditHistory
                .startingAt()
                .push(turned)
                .push(flipped)
                .undo()
                .push(cropped)
        assertEquals(persistentListOf(PhotoEdit(), turned, cropped), history.steps)
        assertFalse(history.canRedo)
    }

    @Test
    fun `pushing what is shown adds no step`() {
        val history = PhotoEditHistory.startingAt(turned)
        assertSame(history, history.push(turned))
    }

    @Test
    fun `reset goes back to the unedited photo and can itself be undone`() {
        val history = PhotoEditHistory.startingAt(cropped).push(turned).reset()
        assertTrue(history.current.isIdentity)
        assertEquals(turned, history.undo().current)
        assertSame(history, history.reset())
    }

    @Test
    fun `past a hundred undos the oldest steps go`() {
        var history = PhotoEditHistory.startingAt()
        // 150 pushes after the start: the oldest 50 and the start go, the 51st push (i = 49) is the earliest left.
        repeat(150) { i -> history = history.push(PhotoEdit(crop = CropRect(0f, 0f, 1f - (i + 1) / 1000f, 1f))) }
        assertEquals(PhotoEditHistory.MAX_STEPS + 1, history.steps.size)
        repeat(PhotoEditHistory.MAX_STEPS) { history = history.undo() }
        assertFalse(history.canUndo)
        assertEquals(CropRect(0f, 0f, 1f - 50 / 1000f, 1f), history.current.crop)
    }

    @Test
    fun `a restored history must point at one of its steps`() {
        assertEquals(turned, PhotoEditHistory(persistentListOf(PhotoEdit(), turned), 1).current)
        assertThrows<IllegalArgumentException> { PhotoEditHistory(persistentListOf(turned), 1) }
    }
}
