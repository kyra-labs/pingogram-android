package dev.kyralabs.pingogram.feature.media.storypost

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.ui.photoedit.EDITS_ROOM
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository.Companion.video
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A new story's picks with photos edited in the photo editor (`docs/adr/0054-photo-editor.md` §3): the key an edited
 * photo keeps, its two copies, and what a process death leaves of it.
 */
class StoryPicksTest {
    private val repository = FakeAttachmentRepository()
    private val savedState = SavedStateHandle()
    private val picks = StoryPicks(savedState, repository)

    @Test
    fun `an edited photo keeps its key, its place and that it is shown`() {
        listOf("a.jpg", "b.jpg", "c.jpg").forEach { picks.add(photo(it)) }
        picks.select("b.jpg")

        picks.update("b.jpg") { PickedItem(photo("b2.jpg"), source = photo("b.jpg"), edit = TURNED) }

        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), picks.items.value.map { it.key })
        assertEquals("b.jpg", picks.selected.value)
        assertEquals(photo("b2.jpg"), picks.item("b.jpg")?.attachment)
        assertEquals(photo("b.jpg"), picks.item("b.jpg")?.unedited)
    }

    @Test
    fun `removing an edited photo, or closing, deletes both its copies`() {
        listOf("a.jpg", "b.jpg").forEach { path ->
            picks.add(photo(path))
            picks.update(path) { PickedItem(photo("$path.edited"), source = photo(path), edit = TURNED) }
        }

        picks.remove("a.jpg")
        assertEquals(listOf(photo("a.jpg.edited"), photo("a.jpg")), repository.discarded)

        repository.discarded.clear()
        picks.discardAll()
        assertEquals(listOf(photo("b.jpg.edited"), photo("b.jpg")), repository.discarded)
    }

    @Test
    fun `edits outlive a process death with their photos, applied or not`() {
        listOf(photo("a.jpg"), video("b.mp4"), photo("c.jpg")).forEach(picks::add)
        val inFile = SavedPhotoEdit.InFile("a.jpg.edit0")
        picks.update(
            "a.jpg",
        ) { PickedItem(photo("a2.jpg"), photo("a.jpg"), edit = inFile, unapplied = TURNED, editFailed = true) }
        picks.update("c.jpg") { it.copy(unapplied = TURNED, editFailed = true) }

        val restored = restored()

        assertEquals(picks.items.value, restored.items.value)
        assertEquals("c.jpg", restored.selected.value)
        assertTrue(repository.discarded.isEmpty())
    }

    @Test
    fun `a photo whose edit was too long to keep stays as it was edited, its unedited copy deleted`() {
        listOf("a.jpg", "b.jpg").forEach { picks.add(photo(it)) }
        picks.update("a.jpg") { PickedItem(photo("a2.jpg"), source = photo("a.jpg"), edit = LONG) }
        picks.update("b.jpg") {
            PickedItem(photo("b2.jpg"), photo("b.jpg"), edit = LONG, unapplied = TURNED, editFailed = true)
        }

        // The edit not applied to the second is lost with its unedited copy, but not that there was one.
        val kept = listOf(PickedItem(photo("a2.jpg")), PickedItem(photo("b2.jpg"), editFailed = true))
        assertEquals(kept, restored().items.value)
        assertEquals(listOf(photo("a.jpg"), photo("b.jpg")), repository.discarded)
    }

    @Test
    fun `an edited photo goes with either of its copies, the other one deleted`() =
        runTest {
            listOf("a.jpg", "b.jpg", "c.jpg").forEach { path ->
                picks.add(photo(path))
                picks.update(path) { PickedItem(photo("$path.edited"), source = photo(path), edit = TURNED) }
            }
            repository.missingPaths += listOf("a.jpg", "b.jpg.edited")

            assertTrue(picks.dropMissing())

            assertEquals(listOf("c.jpg"), picks.items.value.map { it.key })
            assertTrue(repository.discarded.containsAll(listOf(photo("a.jpg.edited"), photo("b.jpg"))))
            assertFalse(picks.dropMissing(), "nothing else is gone")
        }

    private fun restored() =
        StoryPicks(SavedStateHandle(savedState.keys().associateWith { savedState.get<Any>(it) }), repository)

    private companion object {
        val TURNED = SavedPhotoEdit.Whole(PhotoEdit(quarterTurns = 1))

        /** An edit with more lines than the saved state takes, which no file could be written for. */
        val LONG =
            SavedPhotoEdit.Whole(
                PhotoEdit(
                    strokes =
                        persistentListOf(
                            PhotoStroke(StrokeTool.Pen, color = 0, width = 0.01f, FloatArray(EDITS_ROOM / 2)),
                        ),
                ),
            )
    }
}
