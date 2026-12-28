package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** What screen readers can do with a bubble's content, which they hear as one with the bubble. */
class ContentActionsTest {
    private fun bubble(
        content: MessageContent,
        album: MessageAlbum? = null,
    ) = ChatItem.Bubble(
        id = MESSAGE,
        isOutgoing = false,
        position = GroupPosition.Single,
        sender = UiText.Plain("Ada"),
        senderId = 2,
        showsSenderName = false,
        avatar = null,
        hasAvatarColumn = false,
        time = "9:41 AM",
        isEdited = false,
        status = null,
        forwardedFrom = null,
        reply = null,
        content = content,
        contentLabel = null,
        text = FormattedText.Empty,
        spoilersRevealed = false,
        linkPreview = null,
        reactions = persistentListOf(),
        date = UiText.Plain("Today"),
        album = album,
    )

    private val document = ContentPreviewData.document("report.pdf", "application/pdf")
    private val documentFile = document.document.file.id

    @Test
    fun `a forwarded message's source opens through a custom action, none without one`() {
        val photo = ContentPreviewData.photo(minithumbnail = null)
        val source = ForwardSource.Profile(7)

        assertEquals(
            ContentAction(R.string.chat_forward_open_source, ChatEvent.OpenForwardSource(source)),
            forwardSourceAction(bubble(photo).copy(forwardSource = source)),
        )
        assertEquals(null, forwardSourceAction(bubble(photo)))
    }

    @Test
    fun `a failed message is sent again through a custom action, not while it must wait`() {
        val failed =
            bubble(
                ContentPreviewData.photo(minithumbnail = null),
            ).copy(status = OutgoingStatus.Failed, canResend = true)
        val time = TestTimeSource()
        val waiting = failed.copy(resendWait = ResendWait(time.markNow() + 45.seconds))
        val resend = ContentAction(R.string.message_action_resend, ChatEvent.Resend(MESSAGE))

        fun actions(bubble: ChatItem.Bubble) = messageShortcuts(bubble, MessageShortcuts())

        assertTrue(resend in actions(failed))
        assertTrue(resend !in actions(waiting))
        time += 45.seconds
        assertTrue(resend in actions(waiting))
    }

    @Test
    fun `a failed message that cannot be sent again offers no custom action for it`() {
        val failed = bubble(ContentPreviewData.photo(minithumbnail = null)).copy(status = OutgoingStatus.Failed)
        val resend = ContentAction(R.string.message_action_resend, ChatEvent.Resend(MESSAGE))

        assertTrue(resend !in messageShortcuts(failed.copy(canResend = false), MessageShortcuts()))
        assertTrue(resend in messageShortcuts(failed.copy(canResend = true), MessageShortcuts()))
    }

    @Test
    fun `screen readers copy a message's code blocks at once, where the message may be copied`() {
        val code =
            FormattedText(
                "a = 1\nand b = 2",
                persistentListOf(TextEntity(0, 5, TextEntityType.Pre), TextEntity(10, 5, TextEntityType.PreCode(""))),
            )
        val message = bubble(MessageContent.Text(code, linkPreview = null)).copy(text = code)
        val copyCode = ContentAction(R.string.message_action_copy_code, ReplyEvent.CopyCode(MESSAGE, "a = 1\n\nb = 2"))
        val shortcuts = MessageShortcuts(canCopy = true)

        assertTrue(copyCode in messageShortcuts(message, shortcuts))
        assertTrue(copyCode !in messageShortcuts(message.copy(canBeSaved = false), shortcuts))
        assertTrue(copyCode !in messageShortcuts(message, MessageShortcuts(canCopy = false)))
    }

    @Test
    fun `media opens in the viewer`() {
        val photo = ContentPreviewData.photo(minithumbnail = null)

        assertEquals(
            listOf(ContentAction(R.string.content_open, ChatEvent.OpenMedia(MESSAGE))),
            contentActions(bubble(photo), null),
        )
    }

    @Test
    fun `an album opens at its first item`() {
        val items = ContentPreviewData.album(count = 3, minithumbnail = null)
        val album = MessageAlbum(id = 5, messageIds = listOf(10L, 11L, 12L).toImmutableList(), items = items)

        assertEquals(
            listOf(ContentAction(R.string.content_open, ChatEvent.OpenMedia(10))),
            contentActions(bubble(items.first(), album), null),
        )
    }

    @Test
    fun `a voice message plays`() {
        val voice = ContentPreviewData.voiceNote(isListened = true)

        assertEquals(
            listOf(ContentAction(R.string.content_play, ChatEvent.PlayPause(MESSAGE, voice.voiceNote.file.id))),
            contentActions(bubble(voice), null),
        )
    }

    @Test
    fun `a voice message that plays pauses`() {
        val voice = ContentPreviewData.voiceNote(isListened = true)

        assertEquals(
            listOf(ContentAction(R.string.content_pause, ChatEvent.PlayPause(MESSAGE, voice.voiceNote.file.id))),
            contentActions(bubble(voice), null, isPlaying = true),
        )
    }

    @Test
    fun `a document downloads, pauses, resumes or opens as far as it is downloaded`() {
        val download = ContentAction(R.string.content_download, ChatEvent.DownloadFile(documentFile))

        assertEquals(listOf(download), contentActions(bubble(document), null))
        assertEquals(
            listOf(download),
            contentActions(bubble(document), FileState.NotDownloaded(size = 1, canBeDownloaded = true)),
        )
        assertEquals(
            listOf(ContentAction(R.string.content_pause_download, ChatEvent.CancelDownload(documentFile))),
            contentActions(bubble(document), FileState.Downloading(downloadedSize = 1, size = 2, isActive = true)),
        )
        assertEquals(
            listOf(ContentAction(R.string.content_resume_download, ChatEvent.DownloadFile(documentFile))),
            contentActions(bubble(document), FileState.Downloading(downloadedSize = 1, size = 2, isActive = false)),
        )
        assertEquals(
            listOf(ContentAction(R.string.content_open, ChatEvent.OpenFile(MESSAGE, documentFile))),
            contentActions(bubble(document), FileState.Downloaded(path = "/report.pdf", size = 2)),
        )
    }

    @Test
    fun `a document TDLib cannot download offers nothing`() {
        val state = FileState.NotDownloaded(size = 1, canBeDownloaded = false)

        assertTrue(contentActions(bubble(document), state).isEmpty())
    }

    @Test
    fun `a location opens in a maps app`() {
        assertEquals(
            listOf(ContentAction(R.string.content_open, ChatEvent.OpenLocation(MESSAGE))),
            contentActions(bubble(ContentPreviewData.venue), null),
        )
    }

    @Test
    fun `text and polls offer nothing`() {
        val text = MessageContent.Text(FormattedText.Empty, linkPreview = null)

        assertTrue(contentActions(bubble(text), null).isEmpty())
        assertTrue(contentActions(bubble(ContentPreviewData.poll(voted = true)), null).isEmpty())
    }

    private companion object {
        const val MESSAGE = 42L
    }
}
