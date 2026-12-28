package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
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
    fun `a picture file keeps its thumbnail across saving`() {
        val picture =
            Attachment.Document(
                "/cache/uploads/e/original/long.jpg",
                90_000,
                "long.jpg",
                "image/jpeg",
                AttachmentThumbnail("/cache/uploads/e/thumbnail.jpg", 23, 320),
            )

        assertEquals(picture, restoredAttachment(picture.saved()))
    }

    @Test
    fun `a document saved without thumbnail fields reads back without a thumbnail`() {
        val saved = "document\u0000/cache/uploads/f/a.png\u000012\u0000a.png\u0000image/png"

        assertEquals(
            Attachment.Document("/cache/uploads/f/a.png", 12, "a.png", "image/png", thumbnail = null),
            restoredAttachment(saved),
        )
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

        val items = attachments.mapIndexed { key, attachment -> PreviewItem.Ready(key.toLong(), attachment) }
        handle.savePreview(AttachmentKind.Media, items)
        assertEquals(AttachmentKind.Media to items, handle.restoredPreview())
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
