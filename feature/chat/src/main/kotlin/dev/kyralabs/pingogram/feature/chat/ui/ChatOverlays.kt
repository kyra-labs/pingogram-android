package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import dev.kyralabs.pingogram.feature.chat.ui.videonote.VideoNotePermissionSheet
import dev.kyralabs.pingogram.feature.chat.ui.voice.CameraRationale

/**
 * The floating menu of the open [actions] ([MessageActionsMenu]), with the [lifted] copy of their message ([message],
 * given whether the privacy screen hides it) where a long press left it ([MessageLiftState.anchor]).
 */
@Composable
internal fun LiftedMessageMenu(
    actions: MessageActionsSheet?,
    lifted: ChatItem.Bubble,
    lift: MessageLiftState,
    onEvent: (ChatEvent) -> Unit,
    message: @Composable (PrivacyHiding) -> Unit,
) {
    val anchor = lift.anchor ?: return
    if (actions == null) return
    MessageActionsMenu(actions, anchor, lifted.isOutgoing, lift, onEvent) { message(anchor.privacy()) }
}

/**
 * The conversation's menus: the [LiftedMessageMenu] of [lifted], if a message is, drawn with the list's [resources],
 * files and playback ([state]); that of a long-pressed link ([PressedLinkMenu]); and "Open this link?" for a tapped
 * one ([TappedLinkDialog]). While a message's actions are open, here or in their sheet ([ChatSheets]), the list holds
 * still under them ([HoldListUnderActions]). Back ends a selection of text ([TextSelectionBack]).
 */
@Composable
internal fun ConversationMenus(
    state: ChatUiState,
    lifted: ChatItem.Bubble?,
    lift: MessageLiftState,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
) {
    if (state.messageActions != null) HoldListUnderActions(lift)
    if (lifted != null) {
        LiftedMessageMenu(state.messageActions, lifted, lift, onEvent) { privacy ->
            LiftedBubble(lifted, state.transfers, state.playback, resources, privacy)
        }
    }
    PressedLinkMenu(lift, onEvent)
    TappedLinkDialog(lift, onEvent)
    TextSelectionBack(lift.textSelection)
    // Selecting messages takes the place of selecting one's text.
    if (state.selection != null) SideEffect { lift.textSelection.end() }
}

/**
 * What shows over the conversation: a message's actions where they are not in the floating menu, over the list of
 * [lift], which keeps the message in view above them ([KeepMessageAbove]; null where the menu has them), the report of
 * messages with its [reportComment], "About this ad" of a sponsored message, the confirmation before messages are
 * deleted, and why video messages need the camera ([cameraRationale]).
 */
@Composable
internal fun ChatSheets(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    reportComment: TextFieldState,
    cameraRationale: CameraRationale?,
    lift: MessageLiftState?,
) {
    if (lift != null) {
        state.messageActions?.let {
            MessageActionsBottomSheet(it, onEvent, lift, (state.content as? ChatContent.Content)?.items)
        }
    }
    state.report?.let { ReportMessagesSheet(it, reportComment, onEvent) }
    state.sponsoredSheet?.let { SponsoredMessageSheet(it, onEvent) }
    state.deleteDialog?.let { dialog ->
        DeleteMessagesAlert(
            dialog = dialog,
            onConfirm = { onEvent(ChatEvent.ConfirmDelete(it)) },
            onDismiss = { onEvent(ChatEvent.DismissDelete) },
        )
    }
    cameraRationale?.let { VideoNotePermissionSheet(it, onEvent) }
}
