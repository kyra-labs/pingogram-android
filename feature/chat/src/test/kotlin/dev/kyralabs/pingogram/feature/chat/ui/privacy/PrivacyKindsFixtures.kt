package dev.kyralabs.pingogram.feature.chat.ui.privacy

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.domain.model.PollMedia
import dev.kyralabs.pingogram.core.domain.model.RichBlock
import dev.kyralabs.pingogram.core.domain.model.RichCaption
import dev.kyralabs.pingogram.core.domain.model.RichMessage
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.contentKindText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChecklistPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** A rich message, a poll and a checklist a group member sent, in words that appear nowhere else in a bubble. */
internal object PrivacyKindsFixtures {
    const val SENDER = "Grace Hopper"

    const val RICH_TITLE = "Quarterly heliotrope"
    const val RICH_LINK = "Read the walrus figures"
    const val RICH_SECTION = "Marmalade appendix"
    const val RICH_FOLDED = "Pelican footnote"
    val richWords = listOf(RICH_TITLE, RICH_LINK, RICH_SECTION, RICH_FOLDED)

    const val QUESTION = "Which kazoo wins?"
    const val DESCRIPTION = "Choose before Tangerine day"
    const val FIRST_OPTION = "Marmalade"
    const val LAST_OPTION = "Heliotrope"
    val pollWords = listOf(QUESTION, DESCRIPTION, FIRST_OPTION, "Pelican", LAST_OPTION)

    const val CHECKLIST_TITLE = "Tangerine picnic"
    const val FIRST_TASK = "Pack the kazoo"
    const val LAST_TASK = "Water the ficus"
    val checklistWords = listOf(CHECKLIST_TITLE, FIRST_TASK, LAST_TASK)

    const val PLAIN_TEXT = "Bring the zeppelin harmonica\nbeside the turquoise lighthouse"

    const val RICH_PHOTO_FILE = 70
    const val RICH_VIDEO_STILL = 80
    const val POLL_PHOTO_FILE = 90
    const val POLL_VIDEO_STILL = 95

    /** `ContentPreviewData.animation`'s still. */
    const val GIF_STILL = 300

    /** The files of a sample photo's three sizes, whose first is [first]. */
    fun photoFiles(first: Int) = first..first + 2

    private fun text(
        value: String,
        vararg entities: TextEntity,
    ) = FormattedText(value, entities.toList().toImmutableList())

    /** Two lines of ordinary text, without media. */
    fun plainText(): ChatItem.Bubble =
        ChatPreviewData.bubble(
            id = TEXT_ID,
            text = PLAIN_TEXT,
            time = "8:45 PM",
            sender = UiText.Plain(SENDER),
            senderId = SENDER_ID,
            groupChat = true,
        )

    fun richPhoto(minithumbnail: Minithumbnail? = null) =
        RichBlock.Photo(
            index = 0,
            photo = ContentPreviewData.photo(minithumbnail, firstFileId = RICH_PHOTO_FILE).photo,
            caption = RichCaption(FormattedText.Empty, FormattedText.Empty),
            url = "",
            hasSpoiler = false,
        )

    fun richVideo() =
        RichBlock.Video(
            index = 0,
            video = ContentPreviewData.video(null, fileId = RICH_VIDEO_STILL).video,
            caption = RichCaption(FormattedText.Empty, FormattedText.Empty),
            hasSpoiler = false,
        )

    fun richGif() =
        RichBlock.Animation(
            index = 0,
            animation = ContentPreviewData.animation(null).animation,
            caption = RichCaption(FormattedText.Empty, FormattedText.Empty),
            hasSpoiler = false,
        )

    /** A title, a link, a closed section and [media]; only its start was sent, so it offers "Show full message". */
    fun rich(media: RichBlock = richPhoto()): ChatItem.Bubble {
        val link = TextEntity(0, RICH_LINK.length, TextEntityType.TextUrl("https://example.org/figures"))
        val message =
            RichMessage(
                blocks =
                    persistentListOf(
                        RichBlock.Title(text(RICH_TITLE)),
                        RichBlock.Paragraph(text(RICH_LINK, link)),
                        RichBlock.Details(
                            id = 0,
                            header = text(RICH_SECTION),
                            blocks = persistentListOf(RichBlock.Paragraph(text(RICH_FOLDED))),
                            isOpen = false,
                        ),
                        media,
                    ),
                isRtl = false,
                isFull = false,
            )
        return bubble(RICH_ID, MessageContent.RichMessage(message))
    }

    fun pollPhoto(minithumbnail: Minithumbnail? = null): PollMedia =
        PollMedia.Photo(ContentPreviewData.photo(minithumbnail, firstFileId = POLL_PHOTO_FILE).photo)

    fun pollVideo(): PollMedia = PollMedia.Video(ContentPreviewData.video(null, fileId = POLL_VIDEO_STILL).video)

    /** A poll the user can still vote in, with a description, [media] and room for another answer. */
    fun poll(media: PollMedia = pollPhoto()): ChatItem.Bubble {
        val base = ContentPreviewData.poll(voted = false)
        val answers = listOf(FIRST_OPTION, "Pelican", LAST_OPTION)
        val options = answers.mapIndexed { index, answer -> base.poll.options[index].copy(text = text(answer)) }
        val content =
            base.copy(
                poll = base.poll.copy(question = text(QUESTION), options = options.toImmutableList()),
                description = text(DESCRIPTION),
                media = media,
                canAddOption = true,
            )
        return bubble(POLL_ID, content)
    }

    /** A checklist whose tasks the user may mark and add to. */
    fun checklist(): ChatItem.Bubble {
        val base = ChecklistPreviewData.checklist(done = 0)
        val tasks =
            listOf(FIRST_TASK, LAST_TASK).mapIndexed { index, task -> base.list.tasks[index].copy(text = text(task)) }
        val list = base.list.copy(title = text(CHECKLIST_TITLE), tasks = tasks.toImmutableList())
        return bubble(CHECKLIST_ID, MessageContent.Checklist(list))
    }

    /** An incoming bubble of a group as `BubbleMapping` makes it: a rich message describes itself. */
    private fun bubble(
        id: Long,
        content: MessageContent,
    ): ChatItem.Bubble =
        ChatPreviewData.bubble(
            id = id,
            text = "",
            time = "8:45 PM",
            sender = UiText.Plain(SENDER),
            senderId = SENDER_ID,
            groupChat = true,
            content = content,
            contentLabel = if (content is MessageContent.RichMessage) null else contentKindText(content),
        )

    private const val SENDER_ID = 41L
    private const val RICH_ID = 61L
    private const val POLL_ID = 62L
    private const val CHECKLIST_ID = 63L
    private const val TEXT_ID = 64L
}
