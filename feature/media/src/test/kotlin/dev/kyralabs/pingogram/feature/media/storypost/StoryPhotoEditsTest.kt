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
    fun `Next and Edit wait while an edit is being applied, and one that fails is said and kept`() =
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
                assertEquals(NewStoryEffect.Failed(DomainError.PhotoEditFailed), awaitItem())
                assertTrue(viewModel.uiState.value.canGoNext)
                assertEquals(listOf(photo("a.jpg")), viewModel.picked)

                viewModel.onEvent(NewStoryEvent.Edit("a.jpg"))
                assertEquals(NewStoryEffect.OpenPhotoEditor("a.jpg", KEY_A, previous = TURNED), awaitItem())
            }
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

            val after = viewModel(SavedStateHandle(savedState.keys().associateWith { savedState.get<Any>(it) }))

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

    private companion object {
        const val KEY_A = "story:a.jpg"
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
