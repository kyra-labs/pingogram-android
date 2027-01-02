package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.text.TextBlocksLayout
import dev.kyralabs.pingogram.core.ui.text.customEmoji
import dev.kyralabs.pingogram.core.ui.text.customEmojiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboard
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboardButtons
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.content.RoundVideoLength
import dev.kyralabs.pingogram.feature.chat.ui.content.WithRoundVideoTime
import dev.kyralabs.pingogram.feature.chat.ui.effect.effectEmojiOf
import dev.kyralabs.pingogram.feature.chat.ui.emoji.rememberEmojiPackLinks
import dev.kyralabs.pingogram.feature.chat.ui.suggested.SuggestedPostCard
import dev.kyralabs.pingogram.feature.chat.ui.suggested.SuggestedPostUi
import dev.kyralabs.pingogram.feature.chat.ui.transcription.VideoNoteTranscript
import kotlin.math.max

// The frames of a message without a bubble (emoji only, bare content), and the reaction badges on a bubble's corner and
// the label under it, for MessageBubble.

/**
 * [bubble] with its reaction [badges] on its bottom corner on the far side (the end for incoming messages, the start
 * for outgoing ones), overlapping it by [overlap] and hanging below it. As wide as the wider of the two: badges wider
 * than the bubble reach past its other side. One layout (`docs/PERFORMANCE.md` §4).
 */
@Composable
internal fun WithReactionBadges(
    isOutgoing: Boolean,
    overlap: Dp,
    modifier: Modifier,
    bubble: @Composable () -> Unit,
    badges: @Composable () -> Unit,
) {
    val bubbleBottom = remember { BubbleBottom() }
    Layout(
        contents = listOf(bubble, badges),
        modifier = modifier.then(bubbleBottom.modifier),
    ) { (bubbleMeasurables, badgeMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bubblePlaceable = bubbleMeasurables.first().measure(loose)
        val badgesPlaceable = badgeMeasurables.first().measure(loose)
        val overlapPx = minOf(overlap.roundToPx(), badgesPlaceable.height, bubblePlaceable.height)
        val width = max(bubblePlaceable.width, badgesPlaceable.width)
        val height = bubblePlaceable.height + badgesPlaceable.height - overlapPx
        bubbleBottom.set(this, bubblePlaceable.height, height)
        layout(width, height) {
            // From the start; placeRelative mirrors both in right-to-left layouts.
            val bubbleX = if (isOutgoing) width - bubblePlaceable.width else 0
            val badgesX =
                if (isOutgoing) {
                    bubbleX.coerceAtMost(width - badgesPlaceable.width)
                } else {
                    (bubbleX + bubblePlaceable.width - badgesPlaceable.width).coerceAtLeast(0)
                }
            bubblePlaceable.placeRelative(bubbleX, 0)
            badgesPlaceable.placeRelative(badgesX, bubblePlaceable.height - overlapPx)
        }
    }
}

/**
 * [frame] of [bubble] with what goes around it: its reaction badges on its corner ([WithReactionBadges], overlapping it
 * by [overlap]) and, below it ([WithFooter]), the "Not sent" label of a message that failed to send, or the buttons a
 * bot attached to it ([BotKeyboardButtons]) and the link to its thread ([ThreadButton]: "12 comments", "3 replies").
 * A tap that nothing inside takes (links, media, quotes and badges keep theirs) opens the message's actions ([opener]);
 * a double tap adds the quick reaction where the settings allow it ([bubbleTaps], [rememberDoubleTapReaction]). Taps on
 * a big emoji of a private chat play its effects ([effectEmojiOf]). A scheduled message takes no reactions.
 */
@Suppress("LongParameterList") // The bubble, its frame and the badges' state, and where they send events.
@Composable
internal fun BubbleStack(
    bubble: ChatItem.Bubble,
    overlap: Dp,
    reactions: ReactionToggleState,
    opener: ActionsOpener?,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier,
    frame: @Composable (Modifier) -> Unit,
) {
    // The reactions the bubble had when it showed: only those added since pop in (ReactionBadges).
    val shownReactions = remember(bubble.reactionsMessageId) { bubble.reactions.mapTo(HashSet()) { it.label } }
    val withBadges: @Composable (Modifier) -> Unit = { modifier ->
        if (bubble.reactions.isEmpty()) {
            frame(modifier)
        } else {
            WithReactionBadges(
                isOutgoing = bubble.isOutgoing,
                overlap = overlap,
                modifier = modifier,
                bubble = { frame(Modifier) },
                badges = {
                    ReactionBadges(
                        bubble = bubble,
                        toggles = reactions,
                        onToggle = rememberReactionToggle(bubble, reactions, onEvent),
                        onMore = { onEvent(ChatEvent.ShowAllReactions(bubble.id)) },
                        added = { it !in shownReactions },
                    )
                },
            )
        }
    }
    val onDoubleTap = rememberDoubleTapReaction(bubble, reactions, onEvent)?.takeIf { bubble.schedule == null }
    val stackModifier = modifier.bubbleTaps(opener, onDoubleTap, effectEmojiOf(bubble))
    val thread = bubble.thread
    val keyboard = bubble.keyboard
    when {
        bubble.status == OutgoingStatus.Failed -> {
            WithFooter(
                isOutgoing = bubble.isOutgoing,
                modifier = stackModifier,
                bubble = { withBadges(Modifier) },
                footer = {
                    NotSentLabel(
                        bubble.canResend,
                        bubble.resendWait,
                        bySlowMode = bubble.isRefusedBySlowMode,
                        onRetry = { onEvent(ChatEvent.Resend(bubble.id)) },
                    )
                },
            )
        }

        thread != null || keyboard != null || bubble.suggestedPost != null -> {
            WithFooter(
                isOutgoing = bubble.isOutgoing,
                modifier = stackModifier,
                bubble = { withBadges(Modifier) },
                footer = { KeyboardAndThread(bubble.isOutgoing, keyboard, thread, onEvent, bubble.suggestedPost) },
            )
        }

        else -> {
            withBadges(stackModifier)
        }
    }
}

/**
 * Below a bubble: the card of the post it suggests to a channel ([suggestedPost]), the bot's [keyboard], as wide as a
 * bubble can be, then the link to the [thread], on the bubble's side, `spacing.small` apart, so their touch targets do
 * not overlap; any may be missing.
 */
@Composable
private fun KeyboardAndThread(
    isOutgoing: Boolean,
    keyboard: BotKeyboard?,
    thread: ThreadLink?,
    onEvent: (ChatEvent) -> Unit,
    suggestedPost: SuggestedPostUi? = null,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start,
    ) {
        if (suggestedPost != null) SuggestedPostCard(suggestedPost, onEvent)
        if (keyboard != null) {
            BotKeyboardButtons(keyboard, onPress = { onEvent(BotButtonEvent.Press(keyboard.messageId, it)) })
        }
        if (thread != null) ThreadButton(thread, onOpen = { onEvent(ChatEvent.OpenThread(thread.messageId)) })
    }
}

/**
 * [bubble] (with its reaction badges) and [footer] below it, a gap of `spacing.extraSmall` apart, on the bubble's side
 * (the end for outgoing messages, the start for incoming ones). It keeps the bubble's bottom ([BubbleBottom]), which
 * the sender's avatar lines up with. One layout (`docs/PERFORMANCE.md` §4).
 */
@Composable
internal fun WithFooter(
    isOutgoing: Boolean,
    modifier: Modifier,
    bubble: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    val gap = MaterialTheme.spacing.extraSmall
    val bubbleBottom = remember { BubbleBottom() }
    Layout(
        contents = listOf(bubble, footer),
        modifier = modifier.then(bubbleBottom.modifier),
    ) { (bubbleMeasurables, footerMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bubblePlaceable = bubbleMeasurables.first().measure(loose)
        val footerPlaceable = footerMeasurables.first().measure(loose)
        val width = max(bubblePlaceable.width, footerPlaceable.width)
        val footerY = bubblePlaceable.height + gap.roundToPx()
        val height = footerY + footerPlaceable.height
        bubbleBottom.set(this, bubbleBottomOf(bubblePlaceable), height)
        layout(width, height) {
            // From the start; placeRelative mirrors both in right-to-left layouts.
            bubblePlaceable.placeRelative(if (isOutgoing) width - bubblePlaceable.width else 0, 0)
            footerPlaceable.placeRelative(if (isOutgoing) width - footerPlaceable.width else 0, footerY)
        }
    }
}

/**
 * Emoji only: the 1 to 3 emoji in `displaySmall`, without a bubble, the sender's name above them in group chats, the
 * time and state below them where [ChatItem.Bubble.showsTime] says. Custom emoji show their pictures that large over
 * their fallback emoji ([customEmoji]), repainted in `onSurface` where they take the text's color, each opening its
 * pack when tapped ([rememberEmojiPackLinks]).
 */
@Composable
internal fun EmojiBubble(
    bubble: ChatItem.Bubble,
    colors: BubbleColors,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        horizontalAlignment = if (bubble.isOutgoing) Alignment.End else Alignment.Start,
    ) {
        BubbleHeader(bubble, colors, onEvent)
        val renderer = LocalCustomEmoji.current?.takeIf { bubble.text.entities.isNotEmpty() }
        if (renderer == null) {
            Text(
                text = bubble.text.text,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.displaySmall,
            )
        } else {
            val packLinks = rememberEmojiPackLinks()
            val text = remember(bubble.text, packLinks) { bubble.text.customEmojiText(packLinks) }
            val layout = remember { TextBlocksLayout() }
            val color = MaterialTheme.colorScheme.onSurface
            val tint = remember(color) { ColorProducer { color } }
            Text(
                text = text,
                modifier = Modifier.customEmoji(renderer, layout, tint),
                color = color,
                style = MaterialTheme.typography.displaySmall,
                onTextLayout = layout.onTextLayout,
            )
        }
        if (bubble.showsTime) SurfaceMeta(bubble)
    }
}

/**
 * Bare content: no bubble, the name, forward and reply above it, the meta on a pill over its bottom end where
 * [ChatItem.Bubble.showsTime] says. A round video message plays as [playback] says, its meta under it where large text
 * leaves no room beside its length ([WithRoundVideoTime]).
 */
@Composable
internal fun BareBubble(
    bubble: ChatItem.Bubble,
    playback: Playback,
    colors: BubbleColors,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
    canTranscribe: Boolean = false,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        horizontalAlignment = if (bubble.isOutgoing) Alignment.End else Alignment.Start,
    ) {
        BubbleHeader(bubble, colors, onEvent)
        if (bubble.content is MessageContent.VideoNote) {
            val length = remember { RoundVideoLength() }
            WithRoundVideoTime(
                length = length,
                isOutgoing = bubble.isOutgoing,
                time = { if (bubble.showsTime) OverlayMeta(bubble) },
            ) {
                MessageContentBody(
                    bubble,
                    fileState = null,
                    playback,
                    colors,
                    onEvent,
                    canTranscribe = canTranscribe,
                    roundVideoLength = length,
                )
            }
            // Its transcript, in a bubble of its own under the circle (§6).
            bubble.transcript?.let { VideoNoteTranscript(bubble.id, it, colors, onEvent) }
        } else {
            Box {
                MessageContentBody(bubble, fileState = null, playback, colors, onEvent)
                if (bubble.showsTime) OverlayMeta(bubble, Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

/**
 * [bubble] on its side of the row (the end for outgoing messages, the start for incoming ones) with the
 * [avatarColumn] before it in group chats ([SenderAvatarColumn]; empty elsewhere), the avatar level with the bubble's
 * bottom ([BubbleBottom]), not its reaction badges'. One layout (`docs/PERFORMANCE.md` §4).
 */
@Composable
internal fun WithAvatarColumn(
    isOutgoing: Boolean,
    modifier: Modifier,
    avatarColumn: @Composable () -> Unit,
    bubble: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(avatarColumn, bubble),
        modifier = modifier,
    ) { (columnMeasurables, bubbleMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val column = columnMeasurables.map { it.measure(loose) }
        val columnWidth = column.sumOf { it.width }
        val bubblePlaceable = bubbleMeasurables.first().measure(loose.offset(horizontal = -columnWidth))
        val bubbleBottom = bubbleBottomOf(bubblePlaceable)
        // The avatar may be taller than the bubble.
        val bottom = max(bubbleBottom, column.maxOfOrNull { it.height } ?: 0)
        val width = constraints.constrainWidth(columnWidth + bubblePlaceable.width)
        layout(width, constraints.constrainHeight(bottom + bubblePlaceable.height - bubbleBottom)) {
            // From the start; placeRelative mirrors them in right-to-left layouts.
            var x = if (isOutgoing) width - columnWidth - bubblePlaceable.width else 0
            column.forEach {
                it.placeRelative(x, bottom - it.height)
                x += it.width
            }
            bubblePlaceable.placeRelative(x, bottom - bubbleBottom)
        }
    }
}

/**
 * The column of senders' avatars in a group chat: [avatar] beside the last bubble of a group, else its space, and the
 * gap to the bubble ([WithAvatarColumn]). Tapping the avatar of user [userId] opens their
 * profile ([ChatEvent.OpenProfile], [openProfileTarget]), on a 48 dp touch target that moves nothing, with its state
 * layer in the avatar's circle; screen readers get it as the bubble's custom action.
 */
@Composable
internal fun SenderAvatarColumn(
    avatar: SenderAvatar?,
    modifier: Modifier = Modifier,
    userId: Long? = null,
    onEvent: (ChatEvent) -> Unit = {},
) {
    val size = MaterialTheme.sizes.avatarExtraSmall
    if (avatar != null) {
        Avatar(
            photo = avatar.photo,
            name = avatar.name.resolve(),
            id = avatar.id,
            size = size,
            modifier = modifier.messageArea().openProfileTarget(userId, CircleShape, onEvent),
            placeholderIcon = avatar.placeholderIcon,
        )
    } else {
        Spacer(Modifier.width(size))
    }
    Spacer(Modifier.width(MaterialTheme.spacing.small))
}

/**
 * A vivid bubble ([bubble]) with its sender's [name] above it (`docs/DESIGN_SYSTEM.md` §13.6), both from the start,
 * telling the row where the bubble ends ([BubbleBottom]): below the name, the bubble's own bottom.
 */
@Composable
internal fun WithNameAbove(
    modifier: Modifier,
    name: @Composable () -> Unit,
    bubble: @Composable () -> Unit,
) {
    val bubbleBottom = remember { BubbleBottom() }
    Layout(
        contents = listOf(name, bubble),
        modifier = modifier.then(bubbleBottom.modifier),
    ) { (nameMeasurables, bubbleMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val namePlaceable = nameMeasurables.first().measure(loose)
        val bubblePlaceable = bubbleMeasurables.first().measure(loose)
        val width = max(namePlaceable.width, bubblePlaceable.width)
        val height = namePlaceable.height + bubblePlaceable.height
        bubbleBottom.set(this, namePlaceable.height + bubbleBottomOf(bubblePlaceable), height)
        layout(width, height) {
            namePlaceable.placeRelative(0, 0)
            bubblePlaceable.placeRelative(0, namePlaceable.height)
        }
    }
}
