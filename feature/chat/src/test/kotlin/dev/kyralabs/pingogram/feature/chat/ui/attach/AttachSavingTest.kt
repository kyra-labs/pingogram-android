package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The attach preview and the poll form in a `SavedStateHandle`, read back as they were. */
class AttachSavingTest {
    private val attachments =
        listOf(
            Attachment.Photo("/cache/uploads/a/photo.jpg", 812_000, 2560, 1920),
            Attachment.Video(
                "/cache/uploads/b/clip.mp4",
                12_400_000,
                1080,
                1920,
                42,
                AttachmentThumbnail("/cache/uploads/b/thumbnail.jpg", 180, 320),
            ),
            Attachment.Video("/cache/uploads/c/still-less.mp4", 3_000, 640, 480, 3, thumbnail = null),
            Attachment.Document("/cache/uploads/d/Q3 | final.pdf", 2_450, "Q3 | final.pdf", ""),
        )

    @Test
    fun `every kind of attachment reads back as it was saved, names with separators too`() {
        assertEquals(attachments, attachments.map { restoredAttachment(it.saved()) })
    }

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
    fun `strings that are no saved attachment read as nothing`() {
        assertNull(restoredAttachment(""))
        assertNull(restoredAttachment("photo\u0000/path\u0000not-a-size\u00001\u00001"))
        assertNull(restoredAttachment("sticker\u0000/path\u00001"))
    }

    @Test
    fun `the preview reads back with its kind, and an empty one as none`() {
        val handle = SavedStateHandle()

        handle.savePreview(
            AttachmentKind.Media,
            attachments.mapIndexed { key, attachment -> PreviewItem.Ready(key.toLong(), attachment) },
        )
        assertEquals(AttachmentKind.Media to attachments.map { it to null }, handle.restoredPreview())
        handle.savePreview(null, emptyList())

        assertNull(handle.restoredPreview())
    }

    @Test
    fun `the poll form reads back open, with its options and correct answer`() {
        val handle = SavedStateHandle()
        val draft =
            PollDraft(
                "Largest?",
                listOf("Mars", "Jupiter"),
                links = listOf(null, "https://example.org"),
                description = "Planets",
                explanation = "Jupiter is the largest",
                photo = Attachment.Photo("/uploads/a/photo.jpg", 1_000, 640, 480),
                isAnonymous = false,
                hidesResults = true,
                isQuiz = true,
                correctOptionIndexes = listOf(0, 1),
                closing = PollClosing.Custom,
                customCloseDate = 1_796_580_000,
                voters = PollVoters.Countries,
                countries = listOf("DE", "FR"),
            )

        handle.savePoll(open = true, draft = draft)

        assertEquals(true, handle.restoredPollOpen())
        assertEquals(draft, handle.restoredPoll())
        assertEquals(PollDraft(), SavedStateHandle().restoredPoll())
    }
}
