package dev.kyralabs.pingogram.feature.chat.ui.privacy

import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ForwardSource
import dev.kyralabs.pingogram.feature.chat.ui.MessageAlbum
import dev.kyralabs.pingogram.feature.chat.ui.ReactionChip
import dev.kyralabs.pingogram.feature.chat.ui.ReactionLabel
import dev.kyralabs.pingogram.feature.chat.ui.ReplyQuote
import dev.kyralabs.pingogram.feature.chat.ui.ThreadLink
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotButtonsPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.suggested.SuggestedPostPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Kinds

/** Photos, videos, a GIF and an album a group member sent, and messages with everything a tap can act on around them. */
internal object PrivacyActionsFixtures {
    const val ID = Kinds.ID
    const val SENDER_USER = 41L
    const val REPLIED = 12L
    const val PHOTO_FILE = 1

    val source = ForwardSource.Chat(chatId = 77L, messageId = 5L)

    fun photo() = Kinds.bubble(ContentPreviewData.photo(minithumbnail = null, firstFileId = PHOTO_FILE))

    fun video() = Kinds.bubble(ContentPreviewData.video(minithumbnail = null))

    fun gif() = Kinds.bubble(ContentPreviewData.animation(minithumbnail = null))

    /** Two photos and a video, the first with the bubble's id. */
    fun album(): ChatItem.Bubble {
        val items = ContentPreviewData.album(count = 3, minithumbnail = null)
        val ids = items.indices.map { ID + it }.toImmutableList()
        return Kinds.bubble(items.first()).copy(album = MessageAlbum(id = 9L, messageIds = ids, items = items))
    }

    /**
     * [bubble] from a user who can be opened, forwarded, answering another message, with comments, a bot's buttons,
     * more reactions than its badges show and a suggested post to answer.
     */
    fun withEverything(bubble: ChatItem.Bubble): ChatItem.Bubble =
        bubble.copy(
            senderUserId = SENDER_USER,
            forwardedFrom = UiText.Plain("Forwarded from Kotlin Daily"),
            forwardSource = source,
            reply = ReplyQuote(UiText.Plain("Alan"), 42L, UiText.Plain("The pelican quote"), messageId = REPLIED),
            thread = ThreadLink(bubble.id, count = 2, isComments = true),
            keyboard = BotButtonsPreviewData.settingsKeyboard,
            suggestedPost = SuggestedPostPreviewData.free,
            reactions = reactions,
        )

    private val reactions =
        persistentListOf("👍", "🔥", "🎉", "🦆")
            .map { ReactionChip(ReactionLabel.Emoji(it), count = 2, isChosen = false) }
            .toImmutableList()
}
