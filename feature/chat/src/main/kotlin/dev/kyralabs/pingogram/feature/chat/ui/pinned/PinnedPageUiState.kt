package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.MessagePlayback
import dev.kyralabs.pingogram.feature.chat.ui.OverlayCopies
import dev.kyralabs.pingogram.feature.chat.ui.poll.withPollChoices
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.PersistentSet

/**
 * The pinned messages page (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"): the chat's title ([chatTitle], null
 * until known) and how many messages are pinned, Telegram's total ([total]); whether the oldest is loaded
 * ([reachedOldest]), or the list asks for older ones as it nears them; the search's [query] while it is open
 * ([searching]); the [content]; whether the user may unpin the chat's messages ([canUnpin], which "Unpin all" needs),
 * and the question before unpinning them all ([confirmUnpinAll]); whether the chat lets its messages be copied
 * ([canCopy]); the pin in the player, playing or paused ([playback]), null when none is; the group's size, which picks
 * vivid or tinted bubbles as in the conversation ([groupMemberCount], null for other chats and while unknown).
 */
@Immutable
data class PinnedPageUiState(
    val chatTitle: String? = null,
    val total: Int = 0,
    val reachedOldest: Boolean = true,
    val searching: Boolean = false,
    val query: String = "",
    val content: PinnedPageContent = PinnedPageContent.Loading,
    val canUnpin: Boolean = false,
    val confirmUnpinAll: Boolean = false,
    val canCopy: Boolean = true,
    val playback: MessagePlayback? = null,
    val groupMemberCount: Int? = null,
)

/** What the page's list shows. */
sealed interface PinnedPageContent {
    data object Loading : PinnedPageContent

    /** No pinned message at all ([filtered] false), or none the search finds. */
    data class Empty(
        val filtered: Boolean,
    ) : PinnedPageContent

    data class Error(
        val error: DomainError,
    ) : PinnedPageContent

    /**
     * The pins loaded as the conversation's bubbles under their days ([items]), newest first: the list shows them from
     * the bottom up.
     */
    data class Content(
        val items: ImmutableList<ChatItem>,
    ) : PinnedPageContent
}

/** The state with the answers checked in polls in their bubbles ([withPollChoices]); as it is while none is checked. */
internal fun PinnedPageUiState.withPollChoices(
    choices: PersistentMap<Long, PersistentSet<Int>>,
    copies: OverlayCopies,
): PinnedPageUiState {
    val content = content as? PinnedPageContent.Content ?: return this
    return content.items.withPollChoices(choices, copies)?.let { copy(content = PinnedPageContent.Content(it)) } ?: this
}
