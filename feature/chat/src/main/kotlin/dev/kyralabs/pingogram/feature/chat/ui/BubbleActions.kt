package dev.kyralabs.pingogram.feature.chat.ui

import android.content.res.Resources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.component.customActionsWithinLimit
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.MessageUpload
import dev.kyralabs.pingogram.feature.chat.ui.bots.botButtonActions
import dev.kyralabs.pingogram.feature.chat.ui.checklist.checklistActions
import dev.kyralabs.pingogram.feature.chat.ui.giveaway.giveawayActions
import dev.kyralabs.pingogram.feature.chat.ui.poll.pollActions
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import dev.kyralabs.pingogram.feature.chat.ui.reminders.reminderActions
import dev.kyralabs.pingogram.feature.chat.ui.rich.richActions
import dev.kyralabs.pingogram.feature.chat.ui.suggested.suggestedPostActions
import dev.kyralabs.pingogram.feature.chat.ui.transcription.transcriptActions
import dev.kyralabs.pingogram.feature.chat.ui.translation.originalTextAction
import kotlinx.collections.immutable.ImmutableMap

/**
 * The screen reader's custom actions of [bubble]'s row, sending their events, never more than a node takes
 * ([customActionsWithinLimit]): showing it while privacy hides it ([hiding]), [firstActions], the buttons its message
 * brings ([ownActions]), [lastActions] and its [reminder]'s. Where they do not all fit, the last of the message's
 * buttons is "All buttons" ([onListButtons]), which lists every one of them.
 */
@Suppress("LongParameterList") // The bubble and the states its actions depend on, and where they send events.
internal fun rowActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    isPlaying: Boolean,
    style: BubbleResources,
    uploads: ImmutableMap<Long, MessageUpload>,
    hiding: PrivacyHiding,
    reminder: UiText?,
    onListButtons: () -> Unit,
    onEvent: (ChatEvent) -> Unit,
): List<CustomAccessibilityAction> =
    customActionsWithinLimit(
        before =
            hiding.actions(resources) +
                firstActions(resources, bubble, fileState, isPlaying, style, uploads, hiding.hidden, onEvent),
        own = ownActions(resources, bubble, hiding.hidden).map { (label, event) -> action(label, event, onEvent) },
        after =
            lastActions(resources, bubble, onEvent) +
                reminderActions(resources, bubble, reminder, style.shortcuts, onEvent),
        showAll =
            CustomAccessibilityAction(resources.getString(R.string.message_all_buttons)) {
                onListButtons()
                true
            },
    )

/**
 * The screen reader's first custom actions of [bubble], sending their events: [replyAction], [profileAction],
 * [forwardSourceAction], [threadAction], [shareAction], [contentActions], [messageShortcuts], opening the link preview
 * ([linkPreviewAction], unless [hidden]), showing the original of a translated text, and the transcript's. Cancelling the [uploads]
 * comes first, while there are some. The message's own buttons follow ([ownActions]), then [lastActions].
 */
@Suppress("LongParameterList") // The bubble and the states its actions depend on, and where they send events.
private fun firstActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    isPlaying: Boolean,
    style: BubbleResources,
    uploads: ImmutableMap<Long, MessageUpload>,
    hidden: Boolean,
    onEvent: (ChatEvent) -> Unit,
): List<CustomAccessibilityAction> {
    val fixed =
        listOfNotNull(
            uploadAction(uploads),
            replyAction(bubble),
            profileAction(bubble),
            forwardSourceAction(bubble),
            threadAction(bubble),
            shareAction(bubble, style.share, style.shortcuts),
        ) +
            contentActions(bubble, fileState, isPlaying) + suggestedPostActions(bubble.suggestedPost) +
            messageShortcuts(bubble, style.shortcuts)
    // Not while the privacy screen hides it: "Open this link?" shows the address.
    val preview = listOfNotNull(linkPreviewAction(resources, bubble, style.onLinkClick).takeUnless { hidden })
    val texts =
        listOfNotNull(originalTextAction(resources, bubble)) +
            transcriptActions(resources, bubble, style.canTranscribe)
    return fixed.map { action(resources.getString(it.label), it.event, onEvent) } + preview +
        texts.map { (label, event) -> action(label, event, onEvent) }
}

/**
 * The buttons [bubble]'s message brings itself, any number of them, as labels and events: voting in a poll
 * ([pollActions]), its checklist's tasks ([checklistActions]), a giveaway's chats and people ([giveawayActions]), a
 * rich message's sections and media ([richActions]), the buttons a bot attached ([botButtonActions]) and a toggle per
 * reaction but the paid one. While the privacy screen hides it ([hidden]), none of its poll, checklist or rich message.
 */
internal fun ownActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    hidden: Boolean = false,
): List<Pair<String, ChatEvent>> {
    val reactions =
        bubble.reactions.filter { it.label != ReactionLabel.Paid }.map { chip ->
            reactionToggleLabel(resources, chip.label, chip.isChosen) to
                ChatEvent.ToggleReaction(bubble.reactionsMessageId, chip.label)
        }
    val keyboard = bubble.keyboard?.let { botButtonActions(resources, it) }.orEmpty()
    // A poll's, a checklist's, a giveaway's and a rich message's are named by its words and names, and act on what is
    // not shown.
    if (hidden) return keyboard + reactions
    val rich =
        (bubble.content as? MessageContent.RichMessage)
            ?.let { content ->
                richActions(resources, bubble.id, content.message, bubble.rich) { spokenText(resources, bubble, it) }
            }.orEmpty()
    return pollActions(resources, bubble) + checklistActions(resources, bubble) + giveawayActions(resources, bubble) +
        rich + keyboard + reactions
}

/** The last custom actions of [bubble]: every reaction, as its "+N" opens, selecting it, and the actions sheet. */
private fun lastActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    onEvent: (ChatEvent) -> Unit,
): List<CustomAccessibilityAction> =
    listOfNotNull(
        (R.string.message_reactions_all to ChatEvent.ShowAllReactions(bubble.id))
            .takeIf { bubble.reactions.size > MAX_REACTION_BADGES },
        R.string.selection_start to SelectionEvent.Select(bubble.id),
        R.string.message_actions to ChatEvent.ShowMessageActions(bubble.id),
    ).map { (label, event) -> action(resources.getString(label), event, onEvent) }

/** The custom action [label], which sends [event]. */
private fun action(
    label: String,
    event: ChatEvent,
    onEvent: (ChatEvent) -> Unit,
) = CustomAccessibilityAction(label) {
    onEvent(event)
    true
}
