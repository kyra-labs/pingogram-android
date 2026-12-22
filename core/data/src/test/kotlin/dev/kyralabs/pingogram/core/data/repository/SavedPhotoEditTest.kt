package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.attachment.FakeContentSource
import dev.kyralabs.pingogram.core.data.attachment.FakeMediaProcessor
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** How [TdlibAttachmentRepository] keeps a photo's edit for a saved state (ADR 0054 §3). */
class SavedPhotoEditTest {
    @TempDir
    lateinit var cacheDir: File

    private val files by lazy { UploadFiles { cacheDir } }
    private val path by lazy { File(files.newUploadDirectory(), "photo.jpg").apply { writeText("data") }.path }

    private fun TestScope.repository() =
        TdlibAttachmentRepository(
            client = FakeTdlibClient(),
            files = files,
            content = FakeContentSource(),
            media = FakeMediaProcessor(),
            io = StandardTestDispatcher(testScheduler),
            scope = backgroundScope,
        )

    @Test
    fun `an edit is kept whole while there is room, and in a file beside its photo past it`() =
        runTest {
            assertEquals(SavedPhotoEdit.Whole(EDIT), repository().savedEdit(path, EDIT, room = EDIT.savedSize))
            val saved = repository().savedEdit(path, EDIT, room = EDIT.savedSize - 1)

            assertEquals(File(path).parent, File((saved as SavedPhotoEdit.InFile).path).parent)
            assertEquals(Outcome.Success(EDIT), repository().readEdit(saved))
            assertEquals(Outcome.Success(EDIT), repository().readEdit(SavedPhotoEdit.Whole(EDIT)))
        }

    @Test
    fun `without its photo an edit's file is gone, and a new one stays whole rather than being lost`() =
        runTest {
            val saved = repository().savedEdit(path, EDIT, room = 0)
            files.delete(listOf(Attachment.Photo(path, 4, width = 1280, height = 960)))

            assertEquals(Outcome.Failure(DomainError.FileUnavailable), repository().readEdit(saved))
            assertEquals(SavedPhotoEdit.Whole(EDIT), repository().savedEdit(path, EDIT, room = 0))
        }

    private companion object {
        val EDIT = PhotoEdit(strokes = persistentListOf(PhotoStroke(StrokeTool.Pen, 0, 0.01f, FloatArray(100))))
    }
}
