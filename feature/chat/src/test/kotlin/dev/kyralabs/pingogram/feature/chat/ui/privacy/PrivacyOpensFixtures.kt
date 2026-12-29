package dev.kyralabs.pingogram.feature.chat.ui.privacy

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.LinkPreviewCard
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf

/** Messages that can open the poll's voters, "Open this link?" or a link's menu. */
internal object PrivacyOpensFixtures {
    const val ID = 71L
    const val URL = "https://example.org/walrus"
    const val LINK_TEXT = "Read the walrus figures"
    const val PREVIEW_TITLE = "Heliotrope report"

    /** A public poll the user voted in, whose voters can be listed: it offers "View votes". */
    fun poll(): ChatItem.Bubble {
        val base = ContentPreviewData.poll(voted = true, publicVoters = true)
        return bubble("").copy(content = base.copy(poll = base.poll.copy(canGetVoters = true)))
    }

    /** A message that is all one link. */
    fun link(): ChatItem.Bubble = bubble("").copy(text = linkText())

    /** A message with a link preview under its words. */
    fun preview(): ChatItem.Bubble = bubble(LINK_TEXT, LinkPreviewCard(URL, "Example", PREVIEW_TITLE, "Figures"))

    /** A voice message, whose covered parts take the tap, with a caption that is a link. */
    fun voiceCaption(): ChatItem.Bubble = PrivacyOtherKindsFixtures.voice(transcript = null).copy(text = linkText())

    private fun linkText() =
        FormattedText(LINK_TEXT, persistentListOf(TextEntity(0, LINK_TEXT.length, TextEntityType.TextUrl(URL))))

    private fun bubble(
        text: String,
        preview: LinkPreviewCard? = null,
    ) = ChatPreviewData.bubble(
        id = ID,
        text = text,
        time = "8:45 PM",
        sender = UiText.Plain(PrivacyKindsFixtures.SENDER),
        senderId = 41,
        groupChat = true,
        linkPreview = preview,
    )
}
