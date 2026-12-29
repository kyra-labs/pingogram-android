package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet

/**
 * What a message's menu shows of its actions (`REQUIREMENTS.md` FR-C6): those [shown] at once, and [underMore] those
 * the user switched off; without any, the menu has no "More".
 */
@Immutable
internal data class MenuActions(
    val shown: ImmutableList<MessageAction>,
    val underMore: ImmutableList<MessageAction> = persistentListOf(),
)

/** The menu's actions while [switchedOff] is: "React" first where the user can but has the quick reactions off. */
internal fun MessageActionsSheet.offeredActions(switchedOff: Set<MessageMenuItem>): ImmutableList<MessageAction> =
    if (canReact && MessageMenuItem.Reactions in switchedOff) {
        (listOf(MessageAction.React) + actions).toImmutableList()
    } else {
        actions
    }

/** [actions], each in its order, with what is [switchedOff] under "More". */
internal fun menuActions(
    actions: ImmutableList<MessageAction>,
    switchedOff: Set<MessageMenuItem>,
): MenuActions {
    if (switchedOff.isEmpty()) return MenuActions(actions)
    val (underMore, shown) = actions.partition { it.menuItem in switchedOff }
    return MenuActions(shown.toImmutableList(), underMore.toImmutableList())
}

/** What is switched off among the pinned messages, where unpinning always shows. */
internal fun ImmutableSet<MessageMenuItem>.amongPins(): ImmutableSet<MessageMenuItem> =
    minus(MessageMenuItem.Pin).toImmutableSet()

/** The switch that says whether the menu shows this action; null for those that always show. */
private val MessageAction.menuItem: MessageMenuItem?
    get() =
        when (this) {
            MessageAction.React -> MessageMenuItem.Reactions

            MessageAction.SeenBy, MessageAction.Reactions -> MessageMenuItem.SeenBy

            MessageAction.ReplyElsewhere -> MessageMenuItem.ReplyElsewhere

            MessageAction.RemindMe -> MessageMenuItem.RemindMe

            MessageAction.Copy -> MessageMenuItem.Copy

            MessageAction.Translate, MessageAction.ShowOriginal -> MessageMenuItem.Translate

            MessageAction.Summarize, MessageAction.ShowFullText -> MessageMenuItem.Summarize

            MessageAction.AddToCalendar -> MessageMenuItem.AddToCalendar

            MessageAction.OpenInMaps -> MessageMenuItem.OpenInMaps

            MessageAction.Listen -> MessageMenuItem.Listen

            MessageAction.CopyLink, MessageAction.CopyThreadLink -> MessageMenuItem.CopyLink

            MessageAction.Forward -> MessageMenuItem.Forward

            MessageAction.Edit -> MessageMenuItem.Edit

            MessageAction.Pin, MessageAction.PinForSelf, MessageAction.Unpin -> MessageMenuItem.Pin

            MessageAction.Bookmark -> MessageMenuItem.Bookmark

            MessageAction.SaveToDownloads -> MessageMenuItem.SaveToDownloads

            MessageAction.Select -> MessageMenuItem.Select

            MessageAction.Report -> MessageMenuItem.Report

            MessageAction.Reply, MessageAction.Delete, MessageAction.Resend -> null

            MessageAction.RetractVote, MessageAction.StopPoll, MessageAction.PollStatistics -> null

            MessageAction.StickerSet -> null

            // The selection toolbar's alone.
            MessageAction.SaveToGallery -> null
        }
