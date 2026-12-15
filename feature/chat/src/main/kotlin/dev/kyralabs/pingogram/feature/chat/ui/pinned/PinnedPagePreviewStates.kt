package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.LinkPreviewCard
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

/** Made-up pins of a beta group, as the conversation's bubbles under their days. */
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
                        url = "https://github.com/kyra-labs/pingogram-android",
                        siteName = "GitHub",
                        title = "Testing guide",
                        description = "How to send feedback from the app, with the crash report and the log.",
                    ),
                date = UiText.Plain("November 3"),
            ),
            ChatItem.DateSeparator(NOVEMBER_14 - 11, UiText.Plain("November 3")),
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
