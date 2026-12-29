package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarkCard
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarkItem
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarksPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarksUiState
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTagChips
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTagEvent
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTagScreen
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTagsUiState
import dev.kyralabs.pingogram.feature.chat.ui.saved.TaggedItem
import dev.kyralabs.pingogram.feature.chat.ui.saved.TaggedResults
import dev.kyralabs.pingogram.feature.chat.ui.saved.savedTagPreview
import dev.kyralabs.pingogram.feature.chat.ui.saved.savedTagsPreview
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * The bookmark cards and Saved Messages by tag (`REQUIREMENTS.md` FR-X25), with messages whose [TEXT_WORD],
 * [NOTE_WORD] and [PREVIEW_WORD] appear nowhere else in them.
 */
internal object PrivacyBookmarkScenes {
    const val TEXT_WORD = "turquoise"
    const val NOTE_WORD = "marzipan"
    const val PREVIEW_WORD = "periwinkle"
    const val TAG = "Trips"
    const val DATE = "9:41 AM"

    /** 1 November 2025, noon UTC: the same day in every time zone the tests run in. */
    private const val SAVED_AT = 1_761_998_400L

    val card: BookmarkItem =
        BookmarksPreviewData.content.items.first().copy(
            text =
                "The turquoise lighthouse opens on Thursday, and the ferry leaves at nine from the old pier " +
                    "behind the market, so bring the tickets and a warm jacket for the way back.",
            note = "Ask Meera about the marzipan before we go",
            date = DATE,
        )

    val cardWithoutNoteOrSender = card.copy(sender = "", note = "")

    /** The Bookmarks page with [card] and a second one whose message and note have the words too. */
    val page: BookmarksUiState.Content =
        BookmarksPreviewData.content.copy(
            items =
                persistentListOf(
                    card,
                    cardWithoutNoteOrSender.copy(chatId = 2, messageId = 20, note = "marzipan"),
                ),
        )

    val tagged: SavedTagsUiState =
        savedTagsPreview.copy(
            results =
                TaggedResults(
                    items =
                        listOf(
                            "The periwinkle folders swipe like a pager, the neighbours loaded ahead.",
                            "Use periwinkle for the button that morphs on scroll.",
                            "periwinkle shapes are built in now.",
                        ).mapIndexed { index, words ->
                            TaggedItem(3L - index, UiText.Plain(words), SAVED_AT - index * DAY)
                        }.toImmutableList(),
                    total = 3,
                ),
        )

    private const val DAY = 86_400L

    @Composable
    fun CardScene(
        item: BookmarkItem = card,
        onOpen: () -> Unit = {},
        onRemove: () -> Unit = {},
        onEdit: () -> Unit = {},
    ) = Surface(color = MaterialTheme.colorScheme.surface) {
        BookmarkCard(item, onOpen, onRemove, Modifier.padding(MaterialTheme.spacing.small), onEdit)
    }

    @Composable
    fun TaggedScene(
        state: SavedTagsUiState = tagged,
        onEvent: (SavedTagEvent) -> Unit = {},
    ) = SavedTagScreen(state, savedTagPreview, chips = { SavedTagChips(state, {}, {}) }, onEvent = onEvent)
}
