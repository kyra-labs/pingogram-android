package dev.kyralabs.pingogram.feature.chat.ui.privacy

import dev.kyralabs.pingogram.core.domain.model.ExpiredMedia
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.ServiceAction
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.content.PaidPostSamples
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChecklistPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What the privacy screen holds back by itself, without a caption (`REQUIREMENTS.md` FR-X25), for every kind of
 * content. [expected] has no `else`: a new kind does not compile until this test decides.
 */
@RunWith(RobolectricTestRunner::class)
class PrivacyHasContentTest {
    @Test
    fun `text is private only through the bubble's words`() = check(textContent())

    @Test
    fun `a photo is private`() = check(ContentPreviewData.photo(null))

    @Test
    fun `a video is private`() = check(ContentPreviewData.video(null))

    @Test
    fun `a GIF is private`() = check(ContentPreviewData.animation(null))

    @Test
    fun `a sticker is not private`() = check(ContentPreviewData.sticker(StickerFormat.Webp))

    @Test
    fun `a voice message without a transcript is not private`() = check(voice(), transcript = null)

    @Test
    fun `a voice message being transcribed is not private`() = check(voice(), BubbleTranscript.Transcribing)

    @Test
    fun `a voice message with no words heard is not private`() = check(voice(), BubbleTranscript.Shown(""))

    @Test
    fun `a voice message whose language is unavailable is not private`() =
        check(voice(), BubbleTranscript.LanguageUnavailable)

    @Test
    fun `a voice message that could not be transcribed is not private`() = check(voice(), BubbleTranscript.Failed)

    @Test
    fun `a voice message with a transcript is private`() = check(voice(), BubbleTranscript.Shown("Hello"))

    @Test
    fun `a round video is private`() = check(ContentPreviewData.videoNote(null, isViewed = false))

    @Test
    fun `a song is private`() = check(ContentPreviewData.audio)

    @Test
    fun `a file is private`() = check(ContentPreviewData.document("notes.pdf", "application/pdf"))

    @Test
    fun `a location is private`() = check(ContentPreviewData.location(livePeriod = 0))

    @Test
    fun `a venue is private`() = check(ContentPreviewData.venue)

    @Test
    fun `a contact is private`() = check(ContentPreviewData.contact)

    @Test
    fun `a poll is private`() = check(ContentPreviewData.poll(voted = false))

    @Test
    fun `a checklist is private`() = check(ChecklistPreviewData.checklist(done = 0))

    @Test
    fun `a die is not private`() = check(MessageContent.Dice("🎲", value = 4))

    @Test
    fun `an animated emoji is not private`() = check(MessageContent.AnimatedEmoji("🎉", sticker = null))

    @Test
    fun `a game with a title is private`() = check(MessageContent.Game("Kazoo Quest"))

    @Test
    fun `a game without a title is not private`() = check(MessageContent.Game(""))

    @Test
    fun `a game with a blank title is not private`() = check(MessageContent.Game("  "))

    @Test
    fun `an invoice with a title is private`() = check(MessageContent.Invoice("Heliotrope"))

    @Test
    fun `an invoice without a title is not private`() = check(MessageContent.Invoice(""))

    @Test
    fun `an invoice with a blank title is not private`() = check(MessageContent.Invoice("  "))

    @Test
    fun `a story is not private`() = check(MessageContent.Story(storyPosterChatId = 1, storyId = 2))

    @Test
    fun `expired media is not private`() = check(MessageContent.Expired(ExpiredMedia.Photo))

    @Test
    fun `a service message is not private`() =
        check(MessageContent.Service(ServiceAction.SupergroupCreated("Kazoo club")))

    @Test
    fun `paid media is private`() = check(PaidPostSamples.paidMedia(unlocked = false))

    @Test
    fun `a giveaway is private`() = check(PaidPostSamples.giveaway())

    @Test
    fun `giveaway winners are private`() = check(PaidPostSamples.giveawayWinners())

    @Test
    fun `a rich message is private`() = check(requireNotNull(PrivacyKindsFixtures.rich().content))

    @Test
    fun `unsupported content is not private`() = check(MessageContent.Unsupported)

    private fun voice() = ContentPreviewData.voiceNote(isListened = true)

    private fun textContent() = MessageContent.Text(FormattedText.Empty, linkPreview = null)

    private fun check(
        content: MessageContent,
        transcript: BubbleTranscript? = null,
    ) {
        val bubble =
            ChatPreviewData
                .bubble(id = 1, text = "", time = "8:45 PM", content = content)
                .copy(transcript = transcript)

        assertEquals(content.javaClass.simpleName, expected(content, transcript), bubble.hasPrivateContent)
    }

    private fun expected(
        content: MessageContent,
        transcript: BubbleTranscript?,
    ): Boolean =
        when (content) {
            is MessageContent.Photo,
            is MessageContent.Video,
            is MessageContent.Animation,
            is MessageContent.PaidMedia,
            is MessageContent.RichMessage,
            is MessageContent.Poll,
            is MessageContent.Checklist,
            is MessageContent.Contact,
            is MessageContent.Venue,
            is MessageContent.Location,
            is MessageContent.Document,
            is MessageContent.Audio,
            is MessageContent.VideoNote,
            is MessageContent.Giveaway,
            is MessageContent.GiveawayWinners,
            -> true

            is MessageContent.VoiceNote -> !(transcript as? BubbleTranscript.Shown)?.text.isNullOrEmpty()

            is MessageContent.Game -> content.title.isNotBlank()

            is MessageContent.Invoice -> content.title.isNotBlank()

            is MessageContent.Text,
            is MessageContent.Sticker,
            is MessageContent.Dice,
            is MessageContent.AnimatedEmoji,
            is MessageContent.Story,
            is MessageContent.Expired,
            is MessageContent.Service,
            MessageContent.Unsupported,
            -> false
        }
}
