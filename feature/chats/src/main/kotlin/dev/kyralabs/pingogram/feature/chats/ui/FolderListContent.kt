package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.feature.chats.R

/**
 * What a folder's list is drawn with: its [state], [listState] and [contentPadding], the story rings, the open chat,
 * the screen's events, whether it is the list shown ([active]: the companion asks for nothing), and its [modifier].
 */
internal data class FolderListArgs(
    val state: ChatListUiState,
    val listState: LazyListState,
    val contentPadding: PaddingValues,
    val stories: (@Composable (Modifier) -> Unit)?,
    val openChatId: Long?,
    val onEvent: (ChatListEvent) -> Unit,
    val active: Boolean,
    val modifier: Modifier,
)

/** Each folder's list as movable content (`null` for "All chats"), made the first time the folder shows. */
internal class FolderLists {
    private val lists = HashMap<Int?, @Composable (FolderListArgs) -> Unit>()

    fun of(folderId: Int?): @Composable (FolderListArgs) -> Unit =
        lists.getOrPut(folderId) { movableContentOf { args: FolderListArgs -> FolderListContent(args) } }
}

/**
 * What a folder's list shows: its indicator while loading, its empty state or error, or its chats. The crossfade
 * between them is given only what it tells apart: one value for any list of chats ([ShownChats]), so a change within
 * the list (a row, the archive row, a forum's topics) reaches the list through [args] read inside, and the crossfade
 * composes again only when the kind of content changes.
 */
@Composable
private fun FolderListContent(args: FolderListArgs) {
    val content = args.state.content
    FolderListCrossfade(if (content is ChatListContent.Content) ShownChats else content, rememberUpdatedState(args))
}

/**
 * [FolderListContent]'s crossfade to [shown], each content reading [current] as it composes: given the same [shown]
 * and the same [current], it skips, and only the content that reads what changed composes again.
 */
@Composable
private fun FolderListCrossfade(
    shown: Any,
    current: State<FolderListArgs>,
) {
    // Loading, empty, error and the chats crossfade into each other (audit MM-06); new chats in the list do not. The
    // rows have no container at rest, or a pinned one's, close to the screen's own color, so they fade alike without a
    // buffer (folderSlide); the drawings of an empty or failed list's illustration would show through each other.
    ListCrossfade(
        targetState = shown,
        contentKey = { it::class },
        fadesAsOne = { it is ChatListContent.Empty || it is ChatListContent.Error },
        label = "chatListContent",
    ) { shown, fade ->
        val args = current.value
        val state = args.state
        val onEvent = args.onEvent
        val modifier = fade.then(args.modifier)
        val contentPadding = args.contentPadding
        when (shown) {
            ChatListContent.Loading -> {
                ChatListLoading(modifier.padding(contentPadding))
            }

            is ChatListContent.Empty -> {
                ChatListEmptyWithArchive(
                    archive = state.archive,
                    kind = state.kind,
                    isFolder = shown.isFolder,
                    onEvent = onEvent,
                    modifier = modifier.padding(contentPadding),
                ) { if (state.hasLockedChats) LockedChatsRow(enabled = true) }
            }

            is ChatListContent.Error -> {
                ChatListError(
                    content = shown,
                    onRetry = { onEvent(ChatListEvent.Retry) },
                    modifier = modifier.padding(contentPadding),
                )
            }

            else -> {
                // The chats as they are now; while they leave for another kind of content, as they last were.
                val last = remember { LastChats() }
                val content = (state.content as? ChatListContent.Content)?.also { last.content = it } ?: last.content
                if (content != null) {
                    ChatList(
                        items = content.items,
                        pinnedCount = content.pinnedCount,
                        refusedPinnedOrders = state.refusedPinnedOrders,
                        communities = content.communities,
                        archive = if (state.archive != null) ({ current.value.state.archive }) else null,
                        hasLockedChats = state.hasLockedChats,
                        selection = state.selection,
                        folderId = state.selectedFolderId,
                        stories = args.stories,
                        listState = args.listState,
                        contentPadding = contentPadding,
                        openChatId = args.openChatId,
                        active = args.active,
                        onEvent = onEvent,
                        modifier = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatListLoading(modifier: Modifier) {
    val loading = stringResource(R.string.chat_list_loading)
    Box(modifier, contentAlignment = Alignment.Center) {
        // Longer than TDLib takes to open at a start, so the screen stays still until the chats come.
        DelayedLoadingIndicator(
            Modifier.semantics { contentDescription = loading },
            delay = ChatListLoadingDelay,
        )
    }
}

/** The one state of the crossfade for any list of chats ([FolderListContent]); the other contents as they are. */
private data object ShownChats

/** The chats a list last showed, for the frames it leaves them in for another kind of content. */
private class LastChats {
    var content: ChatListContent.Content? = null
}
