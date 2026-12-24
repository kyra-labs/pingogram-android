package dev.kyralabs.pingogram.feature.chat.ui

import android.content.res.Resources
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.durationText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.spokenList
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.checklist.checklistDescription
import dev.kyralabs.pingogram.feature.chat.ui.content.paidMediaDescription
import dev.kyralabs.pingogram.feature.chat.ui.giveaway.giveawayDescription
import dev.kyralabs.pingogram.feature.chat.ui.poll.pollDescription
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import dev.kyralabs.pingogram.feature.chat.ui.rich.richDescription
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.scheduleDescription
import dev.kyralabs.pingogram.feature.chat.ui.secret.selfDestructText
import dev.kyralabs.pingogram.feature.chat.ui.suggested.suggestedPostDescription
import dev.kyralabs.pingogram.feature.chat.ui.transcription.transcriptDescription
import dev.kyralabs.pingogram.feature.chat.ui.translation.translationLabel

/**
 * What screen readers say for a bubble, which they read as one (`docs/DESIGN_SYSTEM.md` §9): "{sender}, {time}:
 * {content}, {status}", the status only for outgoing messages. The content is the forward's origin, the reply, the
 * kind of media, a poll's answers with their shares and marks ([pollDescription]), a checklist's tasks
 * ([checklistDescription]), a translation's label, the text
 * (hidden spoilers read "spoiler"; a translation once shown), the link preview's title, the reactions, a self-destruct
 * timer, how many buttons a bot attached, that it is the result the search in the chat shows, and the message's
 * [reminder] ("Reminder Sun, 9:00 AM"). A scheduled
 * message's time is when it goes out, with how often it repeats. Built in the bubble's `semantics` block, so only when
 * something reads the semantics tree (`docs/PERFORMANCE.md` §4).
 */
internal fun bubbleDescription(
    resources: Resources,
    bubble: ChatItem.Bubble,
    reminder: UiText? = null,
    resendSeconds: Long = 0,
): String {
    val sender = bubble.sender.resolve(resources)
    // A scheduled message's time is when it goes out: "Sends 9:41 AM", "Sends when Ada is online".
    val shownTime = bubble.schedule?.let { scheduleDescription(resources, it, bubble.time) } ?: bubble.time
    val time = if (bubble.isEdited) resources.getString(R.string.chat_bubble_time_edited, shownTime) else shownTime
    val content =
        spokenList(
            resources,
            bubbleContent(resources, bubble) +
                listOfNotNull(
                    reminder?.let { resources.getString(R.string.chat_bubble_reminder, it.resolve(resources)) },
                ),
        )
    val status =
        if (bubble.status == OutgoingStatus.Failed && resendSeconds > 0) {
            resources.getString(R.string.chat_status_failed_wait, durationText(resources, resendSeconds))
        } else if (bubble.status == OutgoingStatus.Failed && bubble.isRefusedBySlowMode && !bubble.canResend) {
            resources.getString(R.string.chat_status_failed_slow_mode)
        } else {
            bubble.status?.let { resources.getString(it.spoken) }
        }
    return if (status != null) {
        resources.getString(R.string.chat_bubble_description, sender, time, content, status)
    } else {
        resources.getString(R.string.chat_bubble_description_incoming, sender, time, content)
    }
}

/**
 * What screen readers hear for the row of [bubble]: [privacy]'s words while it hides the content, else
 * [bubbleDescription].
 */
internal fun rowDescription(
    resources: Resources,
    privacy: PrivacyHiding,
    bubble: ChatItem.Bubble,
    reminder: UiText?,
    resendSeconds: Long,
): String = privacy.spoken(resources, bubble) ?: bubbleDescription(resources, bubble, reminder, resendSeconds)

/** The parts of [bubble]'s content screen readers hear, in [bubbleDescription]'s order. */
private fun bubbleContent(
    resources: Resources,
    bubble: ChatItem.Bubble,
): List<String> =
    listOfNotNull(
        bubble.forwardedFrom?.resolve(resources),
        bubble.reply?.let { reply ->
            val text = reply.text.resolve(resources)
            val label = if (reply.isQuote) R.string.chat_bubble_quote else R.string.chat_bubble_reply
            reply.sender?.let { resources.getString(label, it.resolve(resources), text) }
                ?: text
        },
        bubble.contentLabel?.resolve(resources),
        bubble.transcript?.let { transcriptDescription(resources, it) },
        pollDescription(resources, bubble),
        paidMediaDescription(resources, bubble),
        giveawayDescription(resources, bubble),
        checklistDescription(resources, bubble),
        bubble.translation?.let { translationLabel(resources, it, resources.configuration.locales[0]) },
        bubble.text.spokenText(bubble.spoilersRevealed, resources.getString(R.string.chat_bubble_spoiler)),
        (bubble.content as? MessageContent.RichMessage)?.let { content ->
            spokenList(
                resources,
                richDescription(resources, content.message, bubble.rich) { spokenText(resources, bubble, it) },
            )
        },
        bubble.linkPreview?.title,
        spokenList(
            resources,
            bubble.reactions.map { reaction ->
                resources.getString(R.string.chat_bubble_reaction, reaction.label.spoken(resources), reaction.count)
            },
        ),
        bubble.selfDestructSeconds?.let {
            resources.getString(R.string.chat_bubble_self_destruct, selfDestructText(resources, it))
        },
        bubble.thread?.let { threadLinkText(resources, it) },
        bubble.suggestedPost?.let { suggestedPostDescription(resources, it) },
        bubble.keyboard?.let { keyboard ->
            val count = keyboard.rows.sumOf { it.size }
            resources.getQuantityString(R.plurals.bot_buttons_count, count, count)
        },
        bubble.searchMatch?.let { resources.getString(R.string.chat_bubble_search_match) },
        bubble.keywordMatches.takeIf { it.isNotEmpty() }?.let {
            resources.getString(R.string.chat_bubble_keyword_match)
        },
    )

/** [text] of [bubble] as screen readers hear it: its hidden spoilers read "spoiler". */
internal fun spokenText(
    resources: Resources,
    bubble: ChatItem.Bubble,
    text: FormattedText,
): String = text.spokenText(bubble.spoilersRevealed, resources.getString(R.string.chat_bubble_spoiler))

/** The text, with [spoiler] in place of each hidden spoiler, so a screen reader does not give it away. */
private fun FormattedText.spokenText(
    spoilersRevealed: Boolean,
    spoiler: String,
): String {
    val spoilers = if (spoilersRevealed) emptyList() else entities.filter { it.type == TextEntityType.Spoiler }
    if (spoilers.isEmpty()) return text
    return buildString {
        var index = 0
        for (entity in spoilers.sortedBy { it.offset }) {
            val start = entity.offset.coerceIn(index, text.length)
            val end = (entity.offset + entity.length).coerceIn(start, text.length)
            append(text, index, start)
            append(spoiler)
            index = end
        }
        append(text, index, text.length)
    }
}

/** "React with 👍", or "Remove reaction 👍" for a reaction the user chose ([isChosen]), for screen readers. */
internal fun reactionToggleLabel(
    resources: Resources,
    label: ReactionLabel,
    isChosen: Boolean,
): String =
    resources.getString(
        if (isChosen) R.string.message_reaction_remove else R.string.message_reaction_add,
        label.spoken(resources),
    )

/**
 * A reaction on a message with how often it was added, for screen readers: "React with 👍, 3 reactions", or "Remove
 * reaction 👍, …" if the user added it too; just "Star, 12 reactions" where it is not a button ([isButton]).
 */
internal fun reactionChipLabel(
    resources: Resources,
    chip: ReactionChip,
    isButton: Boolean,
): String {
    val what = if (isButton) reactionToggleLabel(resources, chip.label, chip.isChosen) else chip.label.spoken(resources)
    return resources.getQuantityString(R.plurals.message_reaction_count, chip.count, what, chip.count)
}

private fun ReactionLabel.spoken(resources: Resources): String =
    when (this) {
        is ReactionLabel.Emoji -> emoji
        is ReactionLabel.CustomEmoji -> resources.getString(R.string.chat_reaction_custom_emoji)
        ReactionLabel.Paid -> resources.getString(R.string.chat_reaction_paid)
    }

private val OutgoingStatus.spoken: Int
    get() =
        when (this) {
            OutgoingStatus.Pending -> R.string.chat_status_pending
            OutgoingStatus.Failed -> R.string.chat_status_failed
            OutgoingStatus.Sent -> R.string.chat_status_sent
            OutgoingStatus.Read -> R.string.chat_status_read
        }
