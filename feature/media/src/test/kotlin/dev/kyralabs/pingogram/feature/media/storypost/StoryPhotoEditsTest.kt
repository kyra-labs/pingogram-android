package dev.kyralabs.pingogram.feature.media.storypost

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.ui.photoedit.EDITS_ROOM
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository.Companion.video
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Editing a story's photos in the photo editor (`docs/adr/0054-photo-editor.md` §4): what the editor opens with, the
 * edit it hands back applied to the unedited copy, one that fails, and who deletes which copy, also once the story is
 * posted and after a process death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoryPhotoEditsTest {
    private val repository = FakeAttachmentRepository()
    private val posts = FakeStoryPostRepository()
    private val savedState = SavedStateHandle(mapOf("newStory.started" to true))

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an edit takes the photo's place, its key, order and selection kept`() =
        runTest {
            val viewModel = picking("a.jpg", "b.jpg")
            viewModel.onEvent(NewStoryEvent.Select("a.jpg"))
            viewModel.effects.test {
                viewModel.onEvent(NewStoryEvent.Edit("a.jpg"))
                assertEquals(NewStoryEffect.OpenPhotoEditor("a.jpg", KEY_A, previous = null), awaitItem())
            }
            assertEquals(KEY_A, viewModel.uiState.value.editing)

            viewModel.onEvent(NewStoryEvent.PhotoEdited(KEY_A, TURNED))

            val state = viewModel.uiState.value
            assertEquals(StoryPick("a.jpg", "a.jpg.edited1", isVideo = false, isEdited = true), state.shown)
            assertEquals(listOf("a.jpg", "b.jpg"), state.items.map { it.key })
            assertEquals(listOf(photo("a.jpg.edited1"), photo("b.jpg")), viewModel.picked)
            assertNull(state.editing)
            assertTrue(repository.discarded.isEmpty(), "the unedited copy is kept")
        }

    @Test
    fun `editing again starts from the unedited copy and the last edit, and deletes the photo it replaces`() =
        runTest {
            val viewModel = picking("a.jpg")
            viewModel.edit("a.jpg", TURNED)
            viewModel.effects.test {
                viewModel.onEvent(NewStoryEvent.Edit("a.jpg"))
                assertEquals(NewStoryEffect.OpenPhotoEditor("a.jpg", KEY_A, previous = TURNED), awaitItem())
            }

            viewModel.onEvent(NewStoryEvent.PhotoEdited(KEY_A, FLIPPED))

            assertEquals(listOf(photo("a.jpg") to TURNED.edit, photo("a.jpg") to FLIPPED.edit), repository.edited)
            assertEquals(listOf(photo("a.jpg.edited2")), viewModel.picked)
            assertEquals(listOf(photo("a.jpg.edited1")), repository.discarded)
        }

    @Test
    fun `an edit that changes nothing takes the photo back to its copy, and the one it shows does nothing`() =
        runTest {
            val viewModel = picking("a.jpg")
            viewModel.edit("a.jpg", TURNED)

            viewModel.edit("a.jpg", TURNED)
            assertEquals(listOf(photo("a.jpg.edited1")), viewModel.picked)

            viewModel.edit("a.jpg", SavedPhotoEdit.Whole(PhotoEdit()))
            assertEquals(listOf(photo("a.jpg")), viewModel.picked)
            assertFalse(
                viewModel.uiState.value.items
                    .single()
                    .isEdited,
            )
            assertEquals(1, repository.edited.size)
            assertEquals(listOf(photo("a.jpg.edited1")), repository.discarded)
        }

    @Test
    fun `Next and Edit wait while an edit is being applied, and Next goes on waiting for one that failed`() =
        runTest {
            val result = CompletableDeferred<Outcome<Attachment.Photo>>()
            repository.onEdit = { result.await() }
            val viewModel = picking("a.jpg")
            viewModel.edit("a.jpg", TURNED)

            assertFalse(viewModel.uiState.value.canGoNext)
            viewModel.effects.test {
                viewModel.onEvent(NewStoryEvent.Edit("a.jpg"))
                expectNoEvents()

                result.complete(Outcome.Failure(DomainError.PhotoEditFailed))
                // The screen says it itself for as long as Next waits, not a snackbar.
                expectNoEvents()
                assertFalse(viewModel.uiState.value.canGoNext)
                assertEquals(listOf(photo("a.jpg")), viewModel.picked)
                viewModel.onEvent(NewStoryEvent.Next)
                assertEquals(NewStoryStep.Pick, viewModel.uiState.value.step)

                viewModel.onEvent(NewStoryEvent.Edit("a.jpg"))
                assertEquals(NewStoryEffect.OpenPhotoEditor("a.jpg", KEY_A, previous = TURNED), awaitItem())
            }
        }

    @Test
    fun `a failed edit lets the story go on once it is applied, undone, or its photo removed`() =
        runTest {
            val viewModel = picking("a.jpg", "b.jpg")
            val works = repository.onEdit

            fun failed(): Boolean {
                repository.onEdit = { Outcome.Failure(DomainError.PhotoEditFailed) }
                viewModel.handBack("a.jpg", TURNED)
                return !viewModel.uiState.value.canGoNext
            }
            assertTrue(failed())
            repository.onEdit = works
            viewModel.handBack("a.jpg", TURNED)
            assertTrue(viewModel.uiState.value.canGoNext, "applied")
            viewModel.handBack("a.jpg", UNEDITED)

            assertTrue(failed())
            viewModel.handBack("a.jpg", UNEDITED)
            assertTrue(viewModel.uiState.value.canGoNext, "undone")
            assertEquals(listOf(photo("a.jpg"), photo("b.jpg")), viewModel.picked)

            assertTrue(failed())
            viewModel.onEvent(NewStoryEvent.Remove("a.jpg"))
            assertTrue(viewModel.uiState.value.canGoNext, "removed")
        }

    @Test
    fun `an edit handed back once the story is composed goes back to picking, and nothing is posted without it`() =
        runTest {
            val result = CompletableDeferred<Outcome<Attachment.Photo>>()
            repository.onEdit = { result.await() }
            val viewModel = picking("a.jpg")
            viewModel.onEvent(NewStoryEvent.Edit("a.jpg"))
            viewModel.onEvent(NewStoryEvent.Next)

            viewModel.onEvent(NewStoryEvent.PhotoEdited(KEY_A, TURNED))
            assertEquals(NewStoryStep.Pick, viewModel.uiState.value.step)
            // From the step still sliding away.
            viewModel.onEvent(NewStoryEvent.Post)
            result.complete(Outcome.Failure(DomainError.PhotoEditFailed))
            viewModel.onEvent(NewStoryEvent.Post)

            assertTrue(posts.posts.isEmpty())
        }

    @Test
    fun `after a process death a photo whose edit failed still holds the story, out of the composing step`() =
        runTest {
            repository.onEdit = { Outcome.Failure(DomainError.PhotoEditFailed) }
            picking("a.jpg", "b.jpg").handBack("a.jpg", TURNED)
            // As a version that let such a photo go on kept it.
            savedState["newStory.step"] = NewStoryStep.Compose.name

            val after = viewModel(restored())
            assertEquals(NewStoryStep.Pick, after.uiState.value.step)
            assertFalse(after.uiState.value.canGoNext)
            after.onEvent(NewStoryEvent.Post)
            assertTrue(posts.posts.isEmpty())

            after.handBack("a.jpg", UNEDITED)
            assertTrue(after.uiState.value.canGoNext)
        }

    @Test
    fun `an edit being applied as the app was ended holds the story too`() =
        runTest {
            repository.onEdit = { awaitCancellation() }
            picking("a.jpg").handBack("a.jpg", TURNED)

            assertFalse(viewModel(restored()).uiState.value.canGoNext)
        }

    @Test
    fun `a failed edit too long to keep, with no file for it, holds the story after a process death`() =
        runTest {
            repository.editFilesFail = true
            repository.onEdit = { Outcome.Failure(DomainError.PhotoEditFailed) }
            picking("a.jpg").handBack("a.jpg", LONG)

            val after = viewModel(restored())
            assertFalse(after.uiState.value.canGoNext)

            after.effects.test {
                after.onEvent(NewStoryEvent.Edit("a.jpg"))
                assertEquals(NewStoryEffect.OpenPhotoEditor("a.jpg", KEY_A, previous = null), awaitItem())
            }
            after.onEvent(NewStoryEvent.PhotoEdited(KEY_A, UNEDITED))
            assertTrue(after.uiState.value.canGoNext)
        }

    @Test
    fun `a failed edit holds the story after a process death that lost the edit before it`() =
        runTest {
            repository.editFilesFail = true
            val before = picking("a.jpg")
            before.handBack("a.jpg", LONG)
            repository.onEdit = { Outcome.Failure(DomainError.PhotoEditFailed) }
            before.handBack("a.jpg", TURNED)

            val after = viewModel(restored())

            assertEquals(listOf(photo("a.jpg.edited1")), after.picked)
            assertFalse(after.uiState.value.canGoNext)
        }

    @Test
    fun `a photo removed while its edit is applied deletes the new one, and says nothing of a failure`() =
        runTest {
            val results = listOf("a.jpg", "b.jpg").map { CompletableDeferred<Outcome<Attachment.Photo>>() }
            repository.onEdit = { results[repository.edited.size - 1].await() }
            val viewModel = picking("a.jpg", "b.jpg")
            viewModel.edit("a.jpg", TURNED)
            viewModel.edit("b.jpg", TURNED)
            viewModel.onEvent(NewStoryEvent.Remove("a.jpg"))
            viewModel.onEvent(NewStoryEvent.Remove("b.jpg"))
            repository.discarded.clear()

            viewModel.effects.test {
                results[0].complete(Outcome.Success(photo("a.jpg.edited1")))
                results[1].complete(Outcome.Failure(DomainError.PhotoInvalid))
                expectNoEvents()
            }
            assertEquals(listOf(photo("a.jpg.edited1")), repository.discarded)
            assertTrue(viewModel.picked.isEmpty())
        }

    @Test
    fun `a video is not edited`() =
        runTest {
            repository.onPrepare = { uri -> Outcome.Success(video(uri)) }
            val viewModel = picking("a.mp4")
            viewModel.effects.test {
                viewModel.onEvent(NewStoryEvent.Edit("a.mp4"))
                expectNoEvents()
            }
        }

    @Test
    fun `posts the edited photo, then deletes only its unedited copy`() =
        runTest {
            val viewModel = picking("a.jpg", "b.jpg")
            viewModel.edit("a.jpg", TURNED)
            viewModel.onEvent(NewStoryEvent.Next)
            viewModel.effects.test {
                viewModel.onEvent(NewStoryEvent.Post)
                assertEquals(NewStoryEffect.Posted, awaitItem())
            }

            assertEquals(listOf(photo("a.jpg.edited1"), photo("b.jpg")), posts.posts.single().items)
            assertTrue(repository.discarded.isEmpty())
            clear(viewModel)
            assertEquals(listOf(photo("a.jpg")), repository.discarded)
        }

    @Test
    fun `the photos' edits, a long one in its file, and the open editor outlive a process death`() =
        runTest {
            val before = picking("a.jpg", "b.jpg")
            before.edit("a.jpg", LONG)
            repository.onEdit = { Outcome.Failure(DomainError.PhotoEditFailed) }
            before.edit("b.jpg", TURNED)
            before.onEvent(NewStoryEvent.Edit("a.jpg"))

            val after = viewModel(restored())

            assertEquals(before.uiState.value, after.uiState.value)
            assertEquals(KEY_A, after.uiState.value.editing)
            after.effects.test {
                after.onEvent(NewStoryEvent.Edit("b.jpg"))
                assertEquals(NewStoryEffect.OpenPhotoEditor("b.jpg", "story:b.jpg", TURNED), awaitItem())
                after.onEvent(NewStoryEvent.Edit("a.jpg"))
                val inFile = SavedPhotoEdit.InFile(repository.editFiles.keys.single())
                assertEquals(NewStoryEffect.OpenPhotoEditor("a.jpg", KEY_A, inFile), awaitItem())
            }
            assertEquals(LONG.edit, repository.editFiles.values.single())
        }

    private fun TestScope.viewModel(savedState: SavedStateHandle = this@StoryPhotoEditsTest.savedState) =
        NewStoryViewModel(savedState, repository, posts, backgroundScope)

    /** What [savedState] holds, in a new handle, as after a process death. */
    private fun restored() = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any>(it) })

    private fun TestScope.picking(vararg uris: String) =
        viewModel().apply { onEvent(NewStoryEvent.Picked(uris.toList())) }

    /** Opens the editor on photo [key], which hands back [edit]. */
    private suspend fun NewStoryViewModel.edit(
        key: String,
        edit: SavedPhotoEdit,
    ) {
        onEvent(NewStoryEvent.Edit(key))
        val opened = effects.first() as NewStoryEffect.OpenPhotoEditor
        onEvent(NewStoryEvent.PhotoEdited(opened.requestKey, edit))
    }

    /** The editor opened on photo [key] hands back [edit]; what the screen would open is not read. */
    private fun NewStoryViewModel.handBack(
        key: String,
        edit: SavedPhotoEdit,
    ) {
        onEvent(NewStoryEvent.Edit(key))
        onEvent(NewStoryEvent.PhotoEdited("story:$key", edit))
    }

    private companion object {
        const val KEY_A = "story:a.jpg"
        val UNEDITED = SavedPhotoEdit.Whole(PhotoEdit())
        val TURNED = SavedPhotoEdit.Whole(PhotoEdit(quarterTurns = 1))
        val FLIPPED = SavedPhotoEdit.Whole(PhotoEdit(flipped = true))

        /** An edit with more lines than the saved state takes. */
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
