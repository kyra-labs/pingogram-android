package dev.kyralabs.pingogram.feature.chat.ui

import android.content.res.Resources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.LinkInteractionListener
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.component.customActionsWithinLimit
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.links
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.MessageUpload
import dev.kyralabs.pingogram.feature.chat.ui.bots.botButtonActions
import dev.kyralabs.pingogram.feature.chat.ui.checklist.checklistActions
import dev.kyralabs.pingogram.feature.chat.ui.giveaway.giveawayActions
import dev.kyralabs.pingogram.feature.chat.ui.poll.pollActions
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import dev.kyralabs.pingogram.feature.chat.ui.reminders.reminderActions
import dev.kyralabs.pingogram.feature.chat.ui.rich.richActions
import dev.kyralabs.pingogram.feature.chat.ui.rich.richTexts
import dev.kyralabs.pingogram.feature.chat.ui.suggested.suggestedPostActions
import dev.kyralabs.pingogram.feature.chat.ui.transcription.languageActions
import dev.kyralabs.pingogram.feature.chat.ui.transcription.transcriptActions
import dev.kyralabs.pingogram.feature.chat.ui.translation.originalTextAction
import kotlinx.collections.immutable.ImmutableMap

/**
 * The screen reader's custom actions of [bubble]'s row, sending their events, never more than a node takes
 * ([customActionsWithinLimit]): showing it while privacy hides it ([hiding]), [firstActions], the links and buttons
 * its message brings ([ownActions]), [lastActions] and its [reminder]'s. Where they do not all fit, the last of the
 * message's buttons is "All buttons" ([onListButtons]), which lists every one of them.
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
                firstActions(resources, bubble, fileState, isPlaying, style, uploads, hiding, onEvent),
        own = ownActions(resources, bubble, hiding, style.onLinkClick, onEvent),
        after =
            lastActions(resources, bubble, hiding, onEvent) +
                reminderActions(resources, bubble, reminder, style.shortcuts, onEvent),
        showAll =
            CustomAccessibilityAction(resources.getString(R.string.message_all_buttons)) {
                onListButtons()
                true
            },
    )

/**
 * The screen reader's first custom actions of [bubble], sending their events: what a tap on its parts does
 * ([partActions]), [messageShortcuts], opening the link preview ([linkPreviewAction]), showing the original of a
 * translated text, and the transcript's. While the privacy screen hides it ([hiding]), they do no more than a tap may
 * (`REQUIREMENTS.md` FR-X25): where a tap only shows it ([PrivacyHiding.holdsTaps]), those left are the ones its menu,
 * which a long press opens, has too. The message's own links and buttons follow ([ownActions]), then [lastActions].
 */
@Suppress("LongParameterList") // The bubble and the states its actions depend on, and where they send events.
private fun firstActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    isPlaying: Boolean,
    style: BubbleResources,
    uploads: ImmutableMap<Long, MessageUpload>,
    hiding: PrivacyHiding,
    onEvent: (ChatEvent) -> Unit,
): List<CustomAccessibilityAction> {
    val parts = if (hiding.holdsTaps) emptyList() else partActions(bubble, fileState, isPlaying, style, uploads)
    val fixed = parts + messageShortcuts(bubble, style.shortcuts)
    // Not while the privacy screen hides it: "Open this link?" shows the address.
    val preview = listOfNotNull(linkPreviewAction(resources, bubble, style.onLinkClick).takeUnless { hiding.hidden })
    val transcript = if (hiding.holdsTaps) emptyList() else transcriptActions(resources, bubble, style.canTranscribe)
    val texts = listOfNotNull(originalTextAction(resources, bubble)) + transcript
    return fixed.map { action(resources.getString(it.label), it.event, onEvent) } + preview +
        texts.map { (label, event) -> action(label, event, onEvent) }
}

/**
 * What a tap on a part of [bubble] or beside it does: cancelling its [uploads], while there are some, [replyAction],
 * [profileAction], [forwardSourceAction], [threadAction], [shareAction], [contentActions] and [suggestedPostActions].
 */
private fun partActions(
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    isPlaying: Boolean,
    style: BubbleResources,
    uploads: ImmutableMap<Long, MessageUpload>,
): List<ContentAction> =
    listOfNotNull(
        uploadAction(uploads),
        replyAction(bubble),
        profileAction(bubble),
        forwardSourceAction(bubble),
        threadAction(bubble),
        shareAction(bubble, style.share, style.shortcuts),
    ) + contentActions(bubble, fileState, isPlaying) + suggestedPostActions(bubble.suggestedPost)

/**
 * What [bubble]'s message brings itself, any number of them: opening the links of its text ([textLinkActions]) with
 * [onLinkClick], and its buttons ([ownEvents]), sent to [onEvent]. While the privacy screen hides it ([hiding]), no
 * link: "Open this link?" shows the address.
 */
internal fun ownActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    hiding: PrivacyHiding,
    onLinkClick: LinkInteractionListener,
    onEvent: (ChatEvent) -> Unit,
): List<CustomAccessibilityAction> {
    val links = if (hiding.hidden) emptyList() else textLinkActions(resources, bubble, onLinkClick)
    return links + ownEvents(resources, bubble, hiding).map { (label, event) -> action(label, event, onEvent) }
}

/**
 * Opening each link of [bubble]'s text, or a rich message's texts, as tapping it does ([onLinkClick]): "Open link" for
 * a message's only one, else "Open link …" with the words it is on. A link its preview opens already
 * ([linkPreviewAction]) is left out, as is one in a hidden spoiler.
 */
private fun textLinkActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    onLinkClick: LinkInteractionListener,
): List<CustomAccessibilityAction> {
    val rich = bubble.content as? MessageContent.RichMessage
    val texts = listOf(bubble.text) + rich?.let { richTexts(resources, it.message, bubble.rich) }.orEmpty()
    val preview = bubble.linkPreview?.url?.ifBlank { null }
    val links =
        texts
            .flatMap { it.links(bubble.spoilersRevealed) }
            .distinctBy { it.url }
            .filter { it.url != preview }
    val isOnly = links.size == 1 && preview == null
    return links.map { link ->
        val label =
            if (isOnly) {
                resources.getString(R.string.message_action_open_link)
            } else {
                resources.getString(R.string.poll_open_link, link.text)
            }
        CustomAccessibilityAction(label) {
            onLinkClick.open(link.url)
            true
        }
    }
}

/**
 * The buttons [bubble]'s message brings itself, any number of them, as labels and events: the languages its transcript
 * can be made in ([languageActions]), voting in a poll ([pollActions]), its checklist's tasks ([checklistActions]), a
 * giveaway's chats and people ([giveawayActions]), a rich message's sections and media ([richActions]), the buttons a
 * bot attached ([botButtonActions]) and a toggle per reaction but the paid one. While the privacy screen hides it
 * ([hiding]), none where a tap only shows it, else only the languages, the bot's buttons and the reactions, which a tap
 * on them answers.
 */
private fun ownEvents(
    resources: Resources,
    bubble: ChatItem.Bubble,
    hiding: PrivacyHiding,
): List<Pair<String, ChatEvent>> {
    if (hiding.holdsTaps) return emptyList()
    val reactions =
        bubble.reactions.filter { it.label != ReactionLabel.Paid }.map { chip ->
            reactionToggleLabel(resources, chip.label, chip.isChosen) to
                ChatEvent.ToggleReaction(bubble.reactionsMessageId, chip.label)
        }
    val keyboard = bubble.keyboard?.let { botButtonActions(resources, it) }.orEmpty()
    val content = if (hiding.hidden) emptyList() else contentEvents(resources, bubble)
    return languageActions(resources, bubble) + content + keyboard + reactions
}

/** Those of [ownEvents] that [bubble]'s content brings: its poll, checklist, giveaway or rich message. */
private fun contentEvents(
    resources: Resources,
    bubble: ChatItem.Bubble,
): List<Pair<String, ChatEvent>> {
    val rich =
        (bubble.content as? MessageContent.RichMessage)
            ?.let { content ->
                richActions(resources, bubble.id, content.message, bubble.rich) { spokenText(resources, bubble, it) }
            }.orEmpty()
    return pollActions(resources, bubble) + checklistActions(resources, bubble) + giveawayActions(resources, bubble) +
        rich
}

/**
 * The last custom actions of [bubble]: every reaction, as its "+N" opens where a tap on it does ([hiding]), selecting
 * it, and the actions sheet.
 */
private fun lastActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    hiding: PrivacyHiding,
    onEvent: (ChatEvent) -> Unit,
): List<CustomAccessibilityAction> =
    listOfNotNull(
        (R.string.message_reactions_all to ChatEvent.ShowAllReactions(bubble.id))
            .takeIf { bubble.reactions.size > MAX_REACTION_BADGES && !hiding.holdsTaps },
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
