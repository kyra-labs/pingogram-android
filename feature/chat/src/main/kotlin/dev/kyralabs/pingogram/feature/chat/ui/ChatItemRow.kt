package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.feature.chat.ui.birthday.BirthdaySuggestionRow
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.content.downloadableFileId
import dev.kyralabs.pingogram.feature.chat.ui.content.isBare
import dev.kyralabs.pingogram.feature.chat.ui.content.isEdgeToEdge
import dev.kyralabs.pingogram.feature.chat.ui.muted.MutedMessageRow

/**
 * One entry of the list: a message with the state of its file and the uploads of its messages being sent, each read
 * from [transfers] by the bubble alone, and its playback (only the message in the player has one), a service message,
 * a date, the unread divider or a sponsored message. In selection mode ([RowChecks.selectedIds] not null) a bubble
 * shows whether it is selected: an album's when any of its items is.
 */
@Suppress("LongParameterList") // The entry, the states that change apart from it, and what the bubbles share.
@Composable
internal fun ChatItemRow(
    item: ChatItem,
    transfers: TransferStates,
    playback: MessagePlayback?,
    bubbleResources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
    checks: RowChecks? = null,
) {
    val selectedIds = checks?.selectedIds
    when (item) {
        // A message with a muted word shows as a line until tapped (REQUIREMENTS.md FR-X21).
        is ChatItem.Bubble if item.isMuted -> {
            MutedMessageRow(item, onShow = { onEvent(MutedMessageEvent.Show(item.id)) }, modifier)
        }

        is ChatItem.Bubble -> {
            val fileState = transfers.fileState(item.content.downloadableFileId)
            val bubblePlayback = playback?.takeIf { it.messageId == item.id }?.playback ?: Playback.Stopped
            MessageBubbleRow(
                bubble = item,
                fileState = fileState,
                playback = bubblePlayback,
                resources = bubbleResources,
                onEvent = onEvent,
                modifier = modifier,
                uploads = transfers.uploadsOf(item),
                selection = selectedIds?.let { ids -> item.selectionIn(ids) },
                check = checks?.checkedIds?.let { ids -> item.selectionIn(ids) },
                reveal = checks?.reveal,
            )
        }

        is ChatItem.Service -> {
            ServiceItemRow(item, canAct = selectedIds == null, bubbleResources, onEvent, modifier)
        }

        is ChatItem.DateSeparator -> {
            DateSeparatorRow(item, modifier)
        }

        is ChatItem.UnreadDivider -> {
            UnreadDividerRow(modifier, item)
        }

        is ChatItem.Sponsored -> {
            SponsoredMessageCard(item.card, onEvent, modifier)
        }
    }
}

/**
 * An entry of the list: [top] above it, animating as the list changes on the [motionScheme]'s springs. It [glides] to a
 * new place, or while a bubble's size moves ([BubbleChanges.areRunning]) is where the list puts it in every frame, so
 * the two never overlap. A new one [fadesIn] at its place, or not where it fades in on its way there ([RisingRows]).
 */
internal fun Modifier.entry(
    scope: LazyItemScope,
    motionScheme: MotionScheme,
    top: Dp,
    glides: Boolean = true,
    fadesIn: Boolean = true,
): Modifier =
    with(scope) {
        this@entry
            .padding(top = top)
            .animateItem(
                fadeInSpec = if (fadesIn) motionScheme.defaultEffectsSpec() else null,
                placementSpec = if (glides) motionScheme.defaultSpatialSpec() else null,
                fadeOutSpec = motionScheme.fastEffectsSpec(),
            )
    }

/** The space above an entry: less between the bubbles of a group, which then read as one stack. */
internal fun ChatItem.topSpacing(
    between: Dp,
    withinGroup: Dp,
): Dp = if (this is ChatItem.Bubble && position.joinsPrevious) withinGroup else between

/** The content type of an entry, so the list reuses its compositions among entries of one kind. */
internal val ChatItem.contentType: Any
    get() =
        when (this) {
            is ChatItem.Bubble -> {
                if (isMuted) MUTED else BubbleContentType.of(this)
            }

            is ChatItem.Service -> {
                when {
                    call != null -> CALL
                    birthday != null -> BIRTHDAY
                    else -> SERVICE
                }
            }

            is ChatItem.DateSeparator -> {
                DATE
            }

            is ChatItem.UnreadDivider -> {
                UNREAD
            }

            is ChatItem.Sponsored -> {
                SPONSORED
            }
        }

/** The content types of bubbles: their side and their frame, whose layouts differ the most. */
private enum class BubbleContentType {
    IncomingPadded,
    OutgoingPadded,
    IncomingMedia,
    OutgoingMedia,
    IncomingBare,
    OutgoingBare,
    IncomingEmoji,
    OutgoingEmoji,
    ;

    companion object {
        fun of(bubble: ChatItem.Bubble): BubbleContentType {
            val content = bubble.content
            val outgoing = bubble.isOutgoing
            return when {
                bubble.isEmojiOnly -> if (outgoing) OutgoingEmoji else IncomingEmoji
                bubble.album == null && content.isBare -> if (outgoing) OutgoingBare else IncomingBare
                bubble.album != null || content.isEdgeToEdge -> if (outgoing) OutgoingMedia else IncomingMedia
                else -> if (outgoing) OutgoingPadded else IncomingPadded
            }
        }
    }
}

/**
 * A service message: a call of a private chat as its bubble, a birthday suggestion as its card, anything else as the
 * pill. [canAct] is false while messages are selected: no call back and no "Wave".
 */
@Composable
private fun ServiceItemRow(
    item: ChatItem.Service,
    canAct: Boolean,
    bubbleResources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier,
) {
    when {
        item.call != null -> {
            CallBubbleRow(item, item.call, bubbleResources.theme, modifier, canCallBack = canAct)
        }

        item.birthday != null -> {
            BirthdaySuggestionRow(item.id, item.birthday, modifier)
        }

        else -> {
            // "Wave", where the user can write and nothing is being selected (§13.6).
            val canWave = item.canWave && canAct && bubbleResources.shortcuts.canReply
            ServiceMessageRow(
                item,
                modifier,
                canCallBack = canAct,
                onWave = if (canWave) ({ onEvent(ChatEvent.Wave(item.id)) }) else null,
            )
        }
    }
}

private const val SERVICE = "service"
private const val MUTED = "muted"
private const val BIRTHDAY = "birthday"
private const val CALL = "call"
private const val DATE = "date"
private const val UNREAD = "unread"
private const val SPONSORED = "sponsored"
