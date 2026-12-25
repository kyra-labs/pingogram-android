package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.chat.ui.attach.EditedPhoto
import dev.kyralabs.pingogram.feature.chat.ui.attach.PreviewItem
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Editing a photo of the attach preview (`docs/adr/0054-photo-editor.md`), in [ChatViewModel]: the editor opens on the
 * unedited copy with the previous edit, what it hands back is applied as a new photo, failures, sending, the copies
 * deleted, and process death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatPhotoEditsTest : ChatViewModelHarness() {
    private fun TestScope.privateChat(handle: SavedStateHandle = savedState): ChatViewModel {
        chats.setChats(chat())
        messages.setHistory(ADA, history(message(1)))
        return viewModel(handle = handle)
    }

    private val ChatViewModel.preview get() = state.attachPreview

    private val ChatViewModel.previewItems get() = preview?.items.orEmpty().map { it as PreviewItem.Ready }

    /** Picks photos a and b and opens the editor on a, which hands back [edit]. */
    private suspend fun TestScope.editedA(
        viewModel: ChatViewModel,
        edit: SavedPhotoEdit = TURNED,
    ) {
        send(viewModel, ChatEvent.AttachMedia(listOf("content://a", "content://b")))
        send(viewModel, ChatEvent.EditPhoto(viewModel.previewItems.first().key))
        send(viewModel, ChatEvent.PhotoEdited(KEY_A, edit))
    }

    @Test
    fun `edit opens the editor on the photo, and what it hands back shows as the edited photo`() =
        runViewModelTest {
            val viewModel = privateChat()
            send(viewModel, ChatEvent.AttachMedia(listOf("content://a", "content://b")))

            viewModel.effects.test {
                send(viewModel, ChatEvent.EditPhoto(viewModel.previewItems.first().key))
                assertEquals(ChatEffect.OpenPhotoEditor(photo("a").path, KEY_A, null), awaitItem())
            }
            assertEquals(KEY_A, viewModel.preview?.editing)

            send(viewModel, ChatEvent.PhotoEdited(KEY_A, TURNED))

            assertEquals(listOf(photo("a") to TURNED.edit), attachments.edits)
            val edited = viewModel.previewItems.first()
            assertEquals(photo("a").copy(path = "/cache/uploads/a.edited1.jpg"), edited.attachment)
            assertEquals(EditedPhoto(photo("a"), TURNED), edited.edited)
            assertEquals(photo("b"), viewModel.previewItems.last().attachment)
            assertNull(viewModel.preview?.editing)
        }

    @Test
    fun `editing again starts from the unedited copy with the last edit, and the new photo replaces the last`() =
        runViewModelTest {
            val viewModel = privateChat()
            editedA(viewModel)
            val first = viewModel.previewItems.first()

            viewModel.effects.test {
                send(viewModel, ChatEvent.EditPhoto(first.key))
                // After the first opening's.
                assertEquals(ChatEffect.OpenPhotoEditor(photo("a").path, KEY_A, TURNED), expectMostRecentItem())
            }
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, FLIPPED))

            assertEquals(photo("a") to FLIPPED.edit, attachments.edits.last())
            assertEquals(listOf(first.attachment), attachments.discarded)
            assertEquals(EditedPhoto(photo("a"), FLIPPED), viewModel.previewItems.first().edited)
        }

    @Test
    fun `an edit that changes nothing takes the photo back to its copy, and the same edit changes nothing`() =
        runViewModelTest {
            val viewModel = privateChat()
            editedA(viewModel)
            val first = viewModel.previewItems.first()

            send(viewModel, ChatEvent.EditPhoto(first.key))
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, TURNED))
            assertEquals(first, viewModel.previewItems.first())

            send(viewModel, ChatEvent.EditPhoto(first.key))
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, UNEDITED))

            assertEquals(1, attachments.edits.size)
            assertEquals(PreviewItem.Ready(first.key, photo("a")), viewModel.previewItems.first())
            assertEquals(listOf(first.attachment), attachments.discarded)
        }

    @Test
    fun `the preview waits while an edit is applied, and goes on waiting once it failed, the edit kept`() =
        runViewModelTest {
            val applied = CompletableDeferred<Outcome<Attachment.Photo>>()
            attachments.onEdit = { _, _ -> applied.await() }
            val viewModel = privateChat()

            viewModel.effects.test {
                editedA(viewModel)
                assertTrue(viewModel.previewItems.first().isApplying)
                assertFalse(viewModel.preview!!.isReady)
                send(viewModel, ChatEvent.SendAttachments())
                assertTrue(attachments.sent.isEmpty())
                // The editor's opening.
                expectMostRecentItem()

                applied.complete(Outcome.Failure(DomainError.PhotoEditFailed))
                runCurrent()

                // The preview says it itself: a snackbar would be behind it.
                expectNoEvents()
            }
            assertEquals(
                PreviewItem.Ready(viewModel.previewItems.first().key, photo("a"), unapplied = TURNED),
                viewModel.previewItems.first(),
            )
            assertFalse(viewModel.preview!!.isReady)
            send(viewModel, ChatEvent.SendAttachments())
            assertTrue(attachments.sent.isEmpty())
        }

    @Test
    fun `a photo whose edit failed is not sent without it once the preview is restored either`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            attachments.onEdit = { _, _ -> Outcome.Failure(DomainError.PhotoEditFailed) }
            editedA(privateChat(handle = handle))

            val restored = privateChat(handle = handle)
            send(restored, ChatEvent.SendAttachments())

            assertEquals(TURNED, restored.previewItems.first().unapplied)
            assertFalse(restored.preview!!.isReady)
            assertTrue(attachments.sent.isEmpty())
        }

    @Test
    fun `after an edit that could not be applied, edit opens on it again, and done tries it again`() =
        runViewModelTest {
            val viewModel = privateChat()
            editedA(viewModel)
            val first = viewModel.previewItems.first()
            val applying = attachments.onEdit
            attachments.onEdit = { _, _ -> Outcome.Failure(DomainError.PhotoEditFailed) }
            send(viewModel, ChatEvent.EditPhoto(first.key))
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, FLIPPED))
            assertEquals(first.copy(unapplied = FLIPPED), viewModel.previewItems.first())

            attachments.onEdit = applying
            viewModel.effects.test {
                send(viewModel, ChatEvent.EditPhoto(first.key))
                assertEquals(ChatEffect.OpenPhotoEditor(photo("a").path, KEY_A, FLIPPED), expectMostRecentItem())
            }
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, FLIPPED))

            val again = viewModel.previewItems.first()
            assertEquals(EditedPhoto(photo("a"), FLIPPED), again.edited)
            assertNull(again.unapplied)
            assertTrue(viewModel.preview!!.isReady)
            assertEquals(listOf(first.attachment), attachments.discarded)
        }

    @Test
    fun `undoing the edit that could not be applied lets the photo go as it was`() =
        runViewModelTest {
            attachments.onEdit = { _, _ -> Outcome.Failure(DomainError.PhotoEditFailed) }
            val viewModel = privateChat()
            editedA(viewModel)
            val key = viewModel.previewItems.first().key
            assertFalse(viewModel.preview!!.isReady)

            send(viewModel, ChatEvent.EditPhoto(key))
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, UNEDITED))

            assertEquals(PreviewItem.Ready(key, photo("a")), viewModel.previewItems.first())
            assertTrue(attachments.discarded.isEmpty())
            assertTrue(viewModel.preview!!.isReady)
        }

    @Test
    fun `an edit that fails for a photo removed meanwhile says nothing`() =
        runViewModelTest {
            val applied = CompletableDeferred<Outcome<Attachment.Photo>>()
            attachments.onEdit = { _, _ -> applied.await() }
            val viewModel = privateChat()
            editedA(viewModel)

            viewModel.effects.test {
                // The editor's opening.
                expectMostRecentItem()
                send(viewModel, ChatEvent.RemoveAttachment(viewModel.previewItems.first().key))
                applied.complete(Outcome.Failure(DomainError.PhotoInvalid))
                runCurrent()

                expectNoEvents()
            }
            assertEquals(listOf(photo("b")), viewModel.previewItems.map { it.attachment })
        }

    @Test
    fun `what an editor the preview did not open hands back changes nothing`() =
        runViewModelTest {
            val viewModel = privateChat()
            send(viewModel, ChatEvent.AttachMedia(listOf("content://a")))

            send(viewModel, ChatEvent.PhotoEdited(KEY_A, TURNED))
            send(viewModel, ChatEvent.EditPhoto(viewModel.previewItems.first().key))
            send(viewModel, ChatEvent.PhotoEdited("attach:/cache/uploads/b.jpg", TURNED))

            assertTrue(attachments.edits.isEmpty())
            assertEquals(listOf(photo("a")), viewModel.preview?.attachments)
        }

    @Test
    fun `sending sends the edited photo and deletes its unedited copy`() =
        runViewModelTest {
            val viewModel = privateChat()
            editedA(viewModel)
            val edited = viewModel.previewItems.first().attachment

            send(viewModel, ChatEvent.SendAttachments())

            assertEquals(listOf(edited, photo("b")), attachments.sent.single().attachments)
            assertEquals(listOf(photo("a")), attachments.discarded)
        }

    @Test
    fun `without compression, the original is prepared again with the same edit`() =
        runViewModelTest {
            val viewModel = privateChat()
            editedA(viewModel)
            val edited = viewModel.previewItems.first().attachment
            send(viewModel, ChatEvent.SetOriginalQuality(true))
            attachments.onPrepare = { uri, kind -> Outcome.Success(photo(uri.removePrefix("content://") + kind.name)) }

            send(viewModel, ChatEvent.SendAttachments())

            assertEquals(listOf("content://a" to TURNED.edit), attachments.preparedEdits)
            assertEquals(listOf(photo("aOriginal"), photo("bOriginal")), attachments.sent.single().attachments)
            assertEquals(setOf(photo("a"), edited, photo("b")), attachments.discarded.toSet())
        }

    @Test
    fun `removing an edited photo deletes both its copies, as leaving the conversation does`() =
        runViewModelTest {
            val viewModel = privateChat()
            editedA(viewModel)
            val (first, second) = viewModel.previewItems

            send(viewModel, ChatEvent.RemoveAttachment(first.key))
            assertEquals(listOf(first.attachment, photo("a")), attachments.discarded)

            send(viewModel, ChatEvent.EditPhoto(second.key))
            send(viewModel, ChatEvent.PhotoEdited("attach:" + photo("b").path, FLIPPED))
            val edited = viewModel.previewItems.single().attachment
            clear(viewModel)
            assertEquals(listOf(edited, photo("b")), attachments.discarded.drop(2))
        }

    @Test
    fun `an edited photo whose unedited copy is gone is dropped, and its other copy deleted`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            editedA(viewModel)
            val edited = viewModel.previewItems.first().attachment
            attachments.missingPaths += photo("a").path

            val restored = privateChat(handle = handle)

            assertEquals(listOf(photo("b")), restored.previewItems.map { it.attachment })
            assertTrue(edited in attachments.discarded)
        }

    @Test
    fun `after a process death an edited photo comes back with its edit, and so does an open editor`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            editedA(viewModel)
            send(viewModel, ChatEvent.EditPhoto(viewModel.previewItems.last().key))

            val restored = privateChat(handle = handle)

            assertEquals(viewModel.previewItems.first().attachment, restored.previewItems.first().attachment)
            assertEquals(EditedPhoto(photo("a"), TURNED), restored.previewItems.first().edited)
            assertNull(restored.previewItems.last().edited)
            assertEquals("attach:" + photo("b").path, restored.preview?.editing)
        }

    @Test
    fun `after a process death an edit that was being applied is there to edit again`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            attachments.onEdit = { _, _ -> awaitCancellation() }
            editedA(privateChat(handle = handle))

            val restored = privateChat(handle = handle)

            assertEquals(PreviewItem.Ready(0, photo("a"), unapplied = TURNED), restored.previewItems.first())
            assertFalse(restored.preview!!.isReady)
        }

    @Test
    fun `a long edit goes to a file beside the photo, which editing it and a process death both find`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            editedA(viewModel, LONG)

            val restored = privateChat(handle = handle)

            val inFile = EditedPhoto(photo("a"), SavedPhotoEdit.InFile(photo("a").path + ".edit0"))
            assertEquals(inFile, restored.previewItems.first().edited)
            assertEquals(listOf(LONG.edit), attachments.editFiles.values.toList())
            restored.effects.test {
                send(restored, ChatEvent.EditPhoto(restored.previewItems.first().key))
                assertEquals(ChatEffect.OpenPhotoEditor(photo("a").path, KEY_A, inFile.edit), awaitItem())
            }
        }

    @Test
    fun `a long edit the editor hands back in a file is applied from it, and kept there`() =
        runViewModelTest {
            val viewModel = privateChat()
            val inFile = SavedPhotoEdit.InFile("/cache/uploads/a.edit")
            attachments.editFiles[inFile.path] = LONG.edit

            editedA(viewModel, inFile)
            assertEquals(listOf(photo("a") to LONG.edit), attachments.edits)
            assertEquals(EditedPhoto(photo("a"), inFile), viewModel.previewItems.first().edited)

            send(viewModel, ChatEvent.SetOriginalQuality(true))
            send(viewModel, ChatEvent.SendAttachments())
            assertEquals(listOf("content://a" to LONG.edit), attachments.preparedEdits)
        }

    @Test
    fun `an edit whose file is gone cannot be applied`() =
        runViewModelTest {
            val viewModel = privateChat()

            editedA(viewModel, SavedPhotoEdit.InFile("/cache/uploads/gone.edit"))

            assertEquals(photo("a"), viewModel.previewItems.first().attachment)
            assertFalse(viewModel.previewItems.first().isApplying)
            assertFalse(viewModel.preview!!.isReady)
            assertTrue(attachments.edits.isEmpty())
        }

    @Test
    fun `a long edit no file can hold comes back as a plain photo, its unedited copy deleted`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            attachments.editFilesFail = true
            editedA(viewModel, LONG)

            val restored = privateChat(handle = handle)

            assertEquals(PreviewItem.Ready(0, viewModel.previewItems.first().attachment), restored.previewItems.first())
            assertEquals(listOf(photo("a")), attachments.discarded)
        }

    @Test
    fun `an edit that failed after it goes with the unedited copy, but still holds the preview`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            val viewModel = privateChat(handle = handle)
            attachments.editFilesFail = true
            editedA(viewModel, LONG)
            attachments.onEdit = { _, _ -> Outcome.Failure(DomainError.PhotoEditFailed) }
            send(viewModel, ChatEvent.EditPhoto(viewModel.previewItems.first().key))
            send(viewModel, ChatEvent.PhotoEdited(KEY_A, TURNED))

            val restored = privateChat(handle = handle)

            val shown = viewModel.previewItems.first().attachment
            assertEquals(PreviewItem.Ready(0, shown, isEditLost = true), restored.previewItems.first())
            assertFalse(restored.preview!!.isReady)
            assertEquals(listOf(photo("a")), attachments.discarded)
        }

    @Test
    fun `an edit neither applied nor kept still holds the preview after a process death, and starts anew`() =
        runViewModelTest {
            val handle = SavedStateHandle()
            attachments.editFilesFail = true
            attachments.onEdit = { _, _ -> Outcome.Failure(DomainError.PhotoEditFailed) }
            editedA(privateChat(handle = handle), LONG)

            // Twice, as what is restored is saved again.
            send(privateChat(handle = handle), ChatEvent.EditPhoto(1))
            val restored = privateChat(handle = handle)

            val lost = restored.previewItems.first()
            assertEquals(listOf(photo("a"), photo("b")), restored.preview?.attachments)
            assertTrue(lost.editFailed)
            assertNull(lost.lastEdit)
            send(restored, ChatEvent.SendAttachments())
            assertTrue(attachments.sent.isEmpty())

            send(restored, ChatEvent.EditPhoto(lost.key), ChatEvent.PhotoEdited(KEY_A, UNEDITED))
            assertTrue(restored.preview!!.isReady)
            send(restored, ChatEvent.SendAttachments())
            assertEquals(listOf(photo("a"), photo("b")), attachments.sent.single().attachments)
        }

    @Test
    fun `a video, or a replacement's photo, offers no edit`() =
        runViewModelTest {
            val viewModel = privateChat()
            val video = Attachment.Video("/cache/uploads/v.mp4", 9, 1080, 1920, 12, null)
            attachments.onPrepare = { _, _ -> Outcome.Success(video) }
            send(viewModel, ChatEvent.AttachMedia(listOf("content://v")))

            viewModel.effects.test {
                send(viewModel, ChatEvent.EditPhoto(viewModel.previewItems.single().key))
                expectNoEvents()
            }
            assertNull(viewModel.preview?.editing)
            assertEquals(AttachmentKind.Media, viewModel.preview?.kind)
        }

    private companion object {
        val KEY_A = "attach:" + photo("a").path
        val TURNED = SavedPhotoEdit.Whole(PhotoEdit(quarterTurns = 1))
        val FLIPPED = SavedPhotoEdit.Whole(PhotoEdit(flipped = true))
        val UNEDITED = SavedPhotoEdit.Whole(PhotoEdit())

        /** Over what the preview's saved state has room for. */
        val LONG =
            SavedPhotoEdit.Whole(
                PhotoEdit(strokes = persistentListOf(PhotoStroke(StrokeTool.Pen, 0, 0.01f, FloatArray(8_200)))),
            )
    }
}
