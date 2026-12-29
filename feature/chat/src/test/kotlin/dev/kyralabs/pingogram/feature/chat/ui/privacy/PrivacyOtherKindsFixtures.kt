package dev.kyralabs.pingogram.feature.chat.ui.privacy

import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.contentKindText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.SenderAvatar
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.content.PaidPostSamples
import dev.kyralabs.pingogram.feature.chat.ui.giveaway.GiveawayUi
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import kotlinx.collections.immutable.toImmutableList

/** A person, a place, a file, sound, pictures and a giveaway a group member sent, each naming what must not show. */
internal object PrivacyOtherKindsFixtures {
    const val SENDER = PrivacyKindsFixtures.SENDER
    const val ID = 71L

    const val FILE_NAME = "zeppelin-ledger.pdf"
    const val TRANSCRIPT = "Meet me behind the turquoise lighthouse at noon"
    const val VIDEO_TRANSCRIPT = "The marmalade is under the pelican"
    const val PRIZE_DESCRIPTION = "a signed harmonica"
    const val GAME_TITLE = "Kazoo Quest"
    const val INVOICE_TITLE = "Heliotrope subscription"
    const val CAPTION = "Listen to the walrus part"

    val contactWords = listOf("Ada", "Lovelace", "555")
    val venueWords = listOf("Brandenburger", "Pariser")
    val locationWords = listOf("52.5", "13.3")
    val documentWords = listOf("zeppelin", "ledger")
    val songWords = listOf("Clair de lune", "Debussy")
    val transcriptWords = listOf("turquoise", "lighthouse")
    val videoTranscriptWords = listOf("marmalade", "pelican")
    val channelNames = listOf("Android Devs Weekly", "Kotlin Daily")
    val winnerNames = listOf("Ravi K", "Meera", "Jonas")

    /** The files of the channels' pictures and of the winners' pictures. */
    val channelPhotoFiles = 901..902
    val winnerPhotoFiles = 911..913

    /** `ContentPreviewData.imageDocument`'s thumbnail and `ContentPreviewData.videoNote`'s still. */
    const val DOCUMENT_THUMBNAIL_FILE = 801
    const val VIDEO_NOTE_STILL_FILE = 600
    const val DOCUMENT_FILE = 800
    const val VOICE_FILE = 500
    const val SONG_FILE = 700
    const val VIDEO_NOTE_FILE = 601

    fun contact() = bubble(ContentPreviewData.contact)

    fun venue() = bubble(ContentPreviewData.venue)

    fun location() = bubble(ContentPreviewData.location(livePeriod = 0))

    fun document(fileName: String = FILE_NAME) = bubble(ContentPreviewData.document(fileName, "application/pdf"))

    fun pictureDocument(minithumbnail: Minithumbnail? = null): ChatItem.Bubble {
        val content = ContentPreviewData.imageDocument
        return bubble(content.copy(document = content.document.copy(minithumbnail = minithumbnail)))
    }

    fun downloaded() = FileState.Downloaded(path = "/files/document", size = 4_520_000L)

    fun song(caption: String = "") = bubble(ContentPreviewData.audio, caption)

    fun voice(
        transcript: BubbleTranscript? = BubbleTranscript.Shown(TRANSCRIPT),
        caption: String = "",
    ) = bubble(ContentPreviewData.voiceNote(isListened = true), caption).copy(transcript = transcript)

    fun videoNote(
        minithumbnail: Minithumbnail? = null,
        transcript: BubbleTranscript? = null,
    ) = bubble(ContentPreviewData.videoNote(minithumbnail, isViewed = true)).copy(transcript = transcript)

    fun giveaway(withPhotos: Boolean = false) =
        bubble(PaidPostSamples.giveaway(prizeDescription = PRIZE_DESCRIPTION))
            .copy(giveaway = giveawayUi(withPhotos))

    fun winners(withPhotos: Boolean = false) =
        bubble(PaidPostSamples.giveawayWinners()).copy(giveaway = giveawayUi(withPhotos))

    fun game(title: String = GAME_TITLE) = bubble(MessageContent.Game(title))

    fun invoice(title: String = INVOICE_TITLE) = bubble(MessageContent.Invoice(title))

    private fun giveawayUi(withPhotos: Boolean): GiveawayUi {
        val ui = PaidPostSamples.giveawayUi()
        if (!withPhotos) return ui
        return GiveawayUi(
            channels = ui.channels.withPhotos(channelPhotoFiles),
            winners = ui.winners.withPhotos(winnerPhotoFiles),
        )
    }

    private fun List<SenderAvatar>.withPhotos(files: IntRange) =
        mapIndexed { index, avatar ->
            val file = FileRef(files.first + index, 0)
            avatar.copy(photo = ProfilePhoto(file, file, minithumbnail = null))
        }.toImmutableList()

    private fun bubble(
        content: MessageContent,
        caption: String = "",
    ): ChatItem.Bubble =
        ChatPreviewData.bubble(
            id = ID,
            text = caption,
            time = "8:45 PM",
            sender = UiText.Plain(SENDER),
            senderId = SENDER_ID,
            groupChat = true,
            content = content,
            contentLabel = contentKindText(content),
        )

    private const val SENDER_ID = 41L
}
