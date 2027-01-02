package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.BubbleResources
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatItemRow
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.MessageLiftState
import dev.kyralabs.pingogram.feature.chat.ui.MessageShortcuts
import dev.kyralabs.pingogram.feature.chat.ui.PollEvent
import dev.kyralabs.pingogram.feature.chat.ui.collect
import dev.kyralabs.pingogram.feature.chat.ui.contentType
import dev.kyralabs.pingogram.feature.chat.ui.endsTextSelection
import dev.kyralabs.pingogram.feature.chat.ui.entry
import dev.kyralabs.pingogram.feature.chat.ui.inset
import dev.kyralabs.pingogram.feature.chat.ui.keepsMessageAboveSheet
import dev.kyralabs.pingogram.feature.chat.ui.liftViewport
import dev.kyralabs.pingogram.feature.chat.ui.rememberBubbleResources
import dev.kyralabs.pingogram.feature.chat.ui.rememberJumpButtonStyle
import dev.kyralabs.pingogram.feature.chat.ui.rememberMessageJumpState
import dev.kyralabs.pingogram.feature.chat.ui.topSpacing
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * The page's one list, the conversation's own (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"): the pins as its
 * bubbles under their days ([items], newest first, or [states], the loading, empty and error states, in their place),
 * drawn by the conversation's entry row ([ChatItemRow]) with its spacing and motion, from the bottom up: it opens at
 * the newest pin, and the oldest is at the top. Nearing the oldest pin loaded asks for older ones
 * ([PinnedPageEvent.LoadOlder]) until [PinnedPageUiState.reachedOldest]. The bubbles' events reach the page as its own
 * ([toPinnedEvent]); they are drawn with [resources], whose lift a long press sets for the message menu.
 */
@Composable
internal fun PinnedPageList(
    state: PinnedPageUiState,
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onEvent: (PinnedPageEvent) -> Unit,
    transfers: ChatTransfers = ChatTransfers.None,
    states: (LazyListScope.() -> Unit)? = null,
    resources: BubbleResources = rememberPinnedBubbleResources(state),
) {
    val spacing = MaterialTheme.spacing
    val motionScheme = MaterialTheme.motionScheme
    val currentOnEvent by rememberUpdatedState(onEvent)
    val onBubbleEvent: (ChatEvent) -> Unit = remember { { event -> currentOnEvent(event.toPinnedEvent()) } }
    val transferStates = transfers.collect()
    val listPadding =
        remember(contentPadding, spacing) { contentPadding.inset(horizontal = spacing.medium, bottom = spacing.small) }
    if (!state.reachedOldest && items.isNotEmpty()) LoadOlderNearTop(listState, onEvent)
    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .liftViewport(resources.lift, listState, contentPadding)
                .keepsMessageAboveSheet(resources.lift, listState)
                .endsTextSelection(resources.lift.textSelection),
        state = listState,
        contentPadding = listPadding,
        // From the bottom up: the first item, the newest pin, sits at the bottom, where the list opens.
        reverseLayout = true,
    ) {
        states?.invoke(this)
        items(items, key = { it.key }, contentType = { it.contentType }) { item ->
            val itemModifier = Modifier.entry(this, motionScheme, item.topSpacing(spacing.small, spacing.extraSmall))
            ChatItemRow(item, transferStates, state.playback, resources, onBubbleEvent, itemModifier)
        }
    }
}

/**
 * The conversation's bubble resources as the page draws its pins: "Copy" and "Update Pingogram" where [state] offers
 * them, group bubbles as Appearance's "Group bubbles" says, as in the chat, the jump button in the share button's
 * place, and the long press lifting its message for the menu ([lift]).
 */
@Composable
internal fun rememberPinnedBubbleResources(
    state: PinnedPageUiState,
    lift: MessageLiftState = remember { MessageLiftState() },
): BubbleResources =
    rememberBubbleResources(
        rememberMessageJumpState(),
        remember(state.canCopy) { MessageShortcuts(canCopy = state.canCopy) },
        lift = lift,
        groupBubbles = MaterialTheme.chatStyle.groupBubbles,
        showsUpdateLink = state.showsUpdateLink,
        share = rememberJumpButtonStyle(),
    )

/**
 * The bubbles' events as the page takes them: tapped media opens in the viewer, tapped spoilers show, a reply's quote
 * jumps to the replied message in the conversation, documents download, stop and open, voice messages, songs and
 * round videos play, names open (senders, mentions, chats, where forwards come from), as do threads, locations and
 * "Update Pingogram", and polls take votes. The rest go to the conversation's message menu ([PinnedPageEvent.Menu]): a
 * long press opens it, reaction badges add or take back the user's reaction, a screen reader's actions act as its
 * items do, and it leaves what it does not take, such as the tap that would show a bubble's time: each pin is a group
 * of its own and shows its time.
 */
private fun ChatEvent.toPinnedEvent(): PinnedPageEvent =
    when (this) {
        is ChatEvent.OpenMedia -> PinnedPageEvent.OpenMedia(messageId)
        is ChatEvent.RevealSpoilers -> PinnedPageEvent.RevealSpoilers(messageId)
        is ChatEvent.DownloadFile -> PinnedPageEvent.DownloadFile(fileId)
        is ChatEvent.CancelDownload -> PinnedPageEvent.CancelDownload(fileId)
        is ChatEvent.OpenFile -> PinnedPageEvent.OpenFile(messageId, fileId)
        is ChatEvent.PlayPause -> PinnedPageEvent.PlayPause(messageId)
        is ChatEvent.Seek -> PinnedPageEvent.Seek(messageId, fraction)
        ChatEvent.ChangePlaybackSpeed -> PinnedPageEvent.ChangePlaybackSpeed
        is ChatEvent.OpenProfile -> PinnedPageEvent.OpenProfile(userId)
        is ChatEvent.OpenChat -> PinnedPageEvent.OpenChat(chatId)
        is ChatEvent.OpenMention -> PinnedPageEvent.OpenMention(target)
        is ChatEvent.OpenForwardSource -> PinnedPageEvent.OpenForwardSource(source)
        is ChatEvent.OpenThread -> PinnedPageEvent.OpenThread(messageId)
        is ChatEvent.OpenLocation -> PinnedPageEvent.OpenLocation(messageId)
        ChatEvent.OpenUpdatePage -> PinnedPageEvent.OpenUpdatePage
        is PollEvent.RetractVote, is PollEvent.StopPoll, is PollEvent.OpenStatistics -> PinnedPageEvent.Menu(this)
        is PollEvent -> PinnedPageEvent.Poll(this)
        is ChatEvent.OpenReply -> PinnedPageEvent.Jump(messageId)
        is ChatEvent.JumpToMessage -> PinnedPageEvent.Jump(messageId)
        else -> PinnedPageEvent.Menu(this)
    }

/**
 * Asks for the next older page while the top of the list, its last items, is within [LOAD_OLDER_THRESHOLD] items of
 * the viewport, and again each time a page grows the list while it still is, as the conversation's history does.
 */
@Composable
private fun LoadOlderNearTop(
    listState: LazyListState,
    onEvent: (PinnedPageEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            val near = layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 1 - LOAD_OLDER_THRESHOLD
            near to layout.totalItemsCount
        }.distinctUntilChanged()
            .filter { (near, _) -> near }
            .collect { currentOnEvent(PinnedPageEvent.LoadOlder) }
    }
}

/** How many items from the top of the list the next older page is asked for. */
private const val LOAD_OLDER_THRESHOLD = 8
