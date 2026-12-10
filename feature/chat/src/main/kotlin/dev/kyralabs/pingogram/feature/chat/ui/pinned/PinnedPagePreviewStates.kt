package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.LinkPreviewCard
import dev.kyralabs.pingogram.feature.chat.ui.SenderAvatar
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf

/** The page's states for previews and goldens: the newest pins, loading, none, none the search finds and an error. */
internal class PinnedPagePreviewStates : PreviewParameterProvider<PinnedPageUiState> {
    override val values =
        sequenceOf(
            PinnedPagePreviewData.content,
            PinnedPagePreviewData.content.copy(content = PinnedPageContent.Loading),
            PinnedPagePreviewData.content.copy(total = 0, content = PinnedPageContent.Empty(filtered = false)),
            PinnedPagePreviewData.content.copy(
                searching = true,
                query = "nightly",
                content = PinnedPageContent.Empty(filtered = true),
            ),
            PinnedPagePreviewData.content.copy(content = PinnedPageContent.Error(DomainError.Network)),
        )
}

/** Made-up pins of a beta group: the conversation's bubbles under their days, and (until they go) the old cards. */
internal object PinnedPagePreviewData {
    private val riya = UiText.Plain("Riya Sharma")
    private val owen = UiText.Plain("Owen Park")
    private val sahil = UiText.Plain("Sahil Rao")
    private val apk =
        ContentPreviewData.document(
            "pingogram-2.2.0-arm64-v8a.apk",
            "application/vnd.android.package-archive",
        )

    /** The pins, newest first, as the list's reverse layout takes them; each its own group. */
    val items =
        persistentListOf(
            ChatPreviewData.bubble(
                23,
                RELEASE_NOTES,
                time = "9:41 PM",
                sender = riya,
                senderId = RIYA,
                groupChat = true,
                entities = listOf(TextEntity(0, RELEASE_NOTES.indexOf(':'), TextEntityType.Bold)),
                date = UiText.Plain("November 14"),
            ),
            ChatItem.DateSeparator(NOVEMBER_14, UiText.Plain("November 14")),
            ChatPreviewData.bubble(
                22,
                "",
                time = "6:05 PM",
                sender = owen,
                senderId = OWEN,
                groupChat = true,
                content = apk,
                contentLabel = UiText.Plain(apk.document.fileName),
                date = UiText.Plain("November 12"),
            ),
            ChatItem.DateSeparator(NOVEMBER_14 - 2, UiText.Plain("November 12")),
            ChatPreviewData.bubble(
                21,
                GUIDE,
                time = "11:20 AM",
                sender = sahil,
                senderId = SAHIL,
                groupChat = true,
                entities = listOf(TextEntity(GUIDE.indexOf(GUIDE_LINK), GUIDE_LINK.length, TextEntityType.Url)),
                linkPreview =
                    LinkPreviewCard(
                        siteName = "GitHub",
                        title = "Testing guide",
                        description = "How to send feedback from the app, with the crash report and the log.",
                    ),
                date = UiText.Plain("November 3"),
            ),
            ChatItem.DateSeparator(NOVEMBER_14 - 11, UiText.Plain("November 3")),
        )

    @Suppress("LongParameterList") // A made-up card's fields, named at each call.
    private fun card(
        id: Long,
        number: Int,
        name: String,
        hue: Int,
        time: String,
        text: String,
        file: PinnedFile? = null,
        link: PinnedLink? = null,
        clip: PinnedClip? = null,
        bold: Int = 0,
    ) = PinnedCard(
        messageId = id,
        number = number,
        name = UiText.Plain(name),
        avatar = SenderAvatar(id, UiText.Plain(name), null, null),
        avatarShape = AvatarShape.Circle,
        senderHue = hue,
        dateTime = UiText.Plain(time),
        text =
            FormattedText(
                text,
                if (bold >
                    0
                ) {
                    persistentListOf(TextEntity(0, bold, TextEntityType.Bold))
                } else {
                    persistentListOf()
                },
            ),
        file = file,
        link = link,
        clip = clip,
    )

    val cards =
        persistentListOf(
            card(
                23,
                23,
                "Riya Sharma",
                1,
                "Nov 14, 9:41 PM",
                "Release notes for 2.2.0: the floating folder bar, sticker search and Start a call. " +
                    "Please test on your phones.",
                bold = 13,
            ),
            card(
                22,
                22,
                "Owen Park",
                4,
                "Nov 12, 6:05 PM",
                "Debug build for testers",
                file = PinnedFile("pingogram-2.2.0-arm64-v8a.apk", 52_000_000, "APK"),
            ),
            card(
                20,
                20,
                "Riya Sharma",
                1,
                "Nov 8, 4:12 PM",
                "How the floating folder bar moves",
                clip = PinnedClip(fileId = 0, width = 1280, height = 720, duration = 42),
            ),
            card(
                21,
                21,
                "Sahil Rao",
                6,
                "Nov 3, 11:20 AM",
                "Read this before reporting a bug",
                link =
                    PinnedLink(
                        "github.com",
                        "Testing guide",
                        "How to send feedback from the app, with the crash report and the log.",
                    ),
            ),
        )

    val content =
        PinnedPageUiState(
            chatTitle = "Pingogram Beta",
            total = 23,
            // The newest of 23: older ones load as the list scrolls up.
            reachedOldest = false,
            content = PinnedPageContent.Content(items),
            canUnpin = true,
        )

    private const val RIYA = 201L
    private const val OWEN = 202L
    private const val SAHIL = 203L
    private const val NOVEMBER_14 = 20_406L
    private const val RELEASE_NOTES =
        "Release notes for 2.2.0: the floating folder bar, sticker search and Start a call. Please test on your phones."
    private const val GUIDE_LINK = "github.com/kyra-labs/pingogram-android/wiki/Testing"
    private const val GUIDE = "Read this before reporting a bug: $GUIDE_LINK"
}
