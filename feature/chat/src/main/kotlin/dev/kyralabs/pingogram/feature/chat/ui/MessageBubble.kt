package dev.kyralabs.pingogram.feature.chat.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.text.TextBlocksLayout
import dev.kyralabs.pingogram.core.ui.text.customEmoji
import dev.kyralabs.pingogram.core.ui.text.hasCustomEmoji
import dev.kyralabs.pingogram.core.ui.text.hasTextBlocks
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.textBlocks
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.text.withMatches
import dev.kyralabs.pingogram.core.ui.text.withMentionChips
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.experimentalTypography
import dev.kyralabs.pingogram.core.ui.theme.messageBubble
import dev.kyralabs.pingogram.core.ui.theme.senderNameColor
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.trackingOf
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.MessageUpload
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.content.edgeToEdgeWidth
import dev.kyralabs.pingogram.feature.chat.ui.content.isBare
import dev.kyralabs.pingogram.feature.chat.ui.content.isEdgeToEdge
import dev.kyralabs.pingogram.feature.chat.ui.content.showsNoteBelowMedia
import dev.kyralabs.pingogram.feature.chat.ui.drop.rememberBubbleDragOut
import dev.kyralabs.pingogram.feature.chat.ui.effect.effectEmojiOf
import dev.kyralabs.pingogram.feature.chat.ui.effect.playEffectOnClick
import dev.kyralabs.pingogram.feature.chat.ui.privacy.LocalPrivacyHidden
import dev.kyralabs.pingogram.feature.chat.ui.privacy.LocalPrivacyPartReveal
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import dev.kyralabs.pingogram.feature.chat.ui.privacy.currentPrivacyCover
import dev.kyralabs.pingogram.feature.chat.ui.privacy.partReveal
import dev.kyralabs.pingogram.feature.chat.ui.privacy.privacyCover
import dev.kyralabs.pingogram.feature.chat.ui.privacy.privacyReveal
import dev.kyralabs.pingogram.feature.chat.ui.privacy.rememberPrivacyHiding
import dev.kyralabs.pingogram.feature.chat.ui.reminders.LocalReminderChips
import dev.kyralabs.pingogram.feature.chat.ui.rich.RichMessageBody
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleTexts
import dev.kyralabs.pingogram.feature.chat.ui.translation.LocalBubbleChanges
import dev.kyralabs.pingogram.feature.chat.ui.translation.ShownMeta
import dev.kyralabs.pingogram.feature.chat.ui.translation.clipChange
import dev.kyralabs.pingogram.feature.chat.ui.translation.rememberShownBubble
import dev.kyralabs.pingogram.feature.chat.ui.translation.shapeOnTheWay
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlin.math.max

/**
 * A message in the conversation (`REQUIREMENTS.md` FR-C2, FR-C4, `docs/DESIGN_SYSTEM.md` §2.2, §4, §9): its bubble at
 * the end for outgoing messages, at the start for incoming ones, beside the sender's avatar in group chats.
 *
 * - **Bubble**: the [BubbleColors] of its side, a shape from the shape scale by its place in the group
 *   ([messageBubble], built once for the list: [BubbleResources.shapes]), at most [MaterialTheme.sizes]' share of the
 *   width. From top to bottom: the sender's name (first of a group in group chats), "Forwarded from …", the reply
 *   quote ([ReplyQuoteBlock], a tonal card), the content ([MessageContentBody]), the text with its formatting and the
 *   link preview (a tonal card too), with the time and state of the message at the bottom end, after the last line
 *   when it fits, inside the padding (`spacing.medium` at the sides, `spacing.small` at the top and bottom) that keeps
 *   it clear of the round corners. A text bubble and a media bubble are one custom layout each
 *   ([rememberTextBubbleMeasurePolicy], [rememberMediaBubbleMeasurePolicy]), measured in one pass.
 * - **Time**: the time and the state show on the last bubble of a group and on a message alone
 *   ([ChatItem.Bubble.showsTime], decided by the ViewModel), so a run of messages is not crowded with times; every
 *   message's actions say its own.
 * - **Reactions**: round badges on the bubble's bottom corner on the far side ([ReactionBadges]), overlapping it by
 *   its bottom padding, so they never cover the time; below the content for frames without a bubble. Each has a 48 dp
 *   touch target that does not move the layout ([touchTarget]).
 * - **Not sent**: a message that failed to send has a "Not sent · Tap to retry" label under its bubble
 *   ([NotSentLabel], [WithFooter]), which sends it again ([ChatEvent.Resend]).
 * - **Frames**, as the content asks:
 *   - *Emoji only* ([ChatItem.Bubble.isEmojiOnly]): 1 to 3 emoji in `displaySmall`, without a bubble, the time and
 *     state (where they show) below them.
 *   - *Bare* content ([isBare]: stickers, animated emoji, dice, video messages) has no bubble; the time and state sit
 *     on a `mediaOverlay` pill at its bottom end.
 *   - *Edge-to-edge* media ([isEdgeToEdge]: photos, videos, GIFs, albums) fills a bubble as wide as itself, clipped to
 *     the bubble's shape. A caption follows below with the usual padding and meta; without one, the meta sits on a
 *     `mediaOverlay` pill over the media's bottom end.
 *   - *Padded* content (everything else) sits in the bubble's padding like text.
 * - **Screen readers** hear the bubble as one, with its time whether it shows or not: "{sender}, {time}: {content},
 *   {status}" ([bubbleDescription]), with the reply quote, the content's buttons, replying, copying and sending again
 *   ([messageShortcuts]), the links of its text and the reaction badges as custom actions, and the actions sheet as
 *   its long click and a custom action. All of it is built in the `semantics` block, only when something reads the
 *   semantics tree, not in every bubble's composition. With more actions than a node takes, the last of the message's
 *   own ([ownActions]) is "All buttons", which lists every one of them ([MessageButtonsHost]).
 * - **Tap** on the bubble where nothing inside takes it ([bubbleTaps]) opens the message's actions
 *   ([ChatEvent.ShowMessageActions]), lifting the message for its floating menu ([MessageLiftState]) where that suits.
 *   The bubble shows the press ([pressLayer]). Screen readers' click and long click open the actions sheet.
 * - **Long press** anywhere on the row, also on media and links, opens them too, with a long-press haptic; whatever was
 *   pressed inside does not take it as a tap.
 * - **Keyboard and mouse** ([bubbleKeys], `docs/DESIGN_SYSTEM.md` §9): the row takes the keyboard's focus, and the
 *   bubble shows the theme's focus ring in its shape ([bubbleFocusRing]); Enter, the Menu key and Shift+F10 open the
 *   actions as a long press does, and so does a mouse's secondary button ([onLongPress]); the floating menu then takes
 *   the focus, and gives it back to the row as it closes. The sender's name and avatar are buttons of their own
 *   ([openProfileTarget]), with Material's pressed, hover and focus states.
 * - **Swipe to reply** ([swipeToReply]): where the user can reply ([canBeRepliedTo]) and outside selection mode, the
 *   bubble follows a horizontal swipe toward the end, or toward the start where the user chose that, in the layout
 *   phase, revealing a reply icon drawn behind it; released past `sizes.swipeReplyDistance`, it replies
 *   ([ChatEvent.Reply]) with a `TextHandleMove` haptic at the threshold, then springs back.
 * - **Selection mode** ([selection], `docs/DESIGN_SYSTEM.md` §2.2, §6): a check at the row's start, filled in
 *   `primary` once [RowSelection.isSelected], when the bubble takes `secondaryContainer`; a tap or a long press
 *   anywhere on the row selects or deselects it ([SelectionEvent.Toggle]) with a toggle haptic, and nothing inside
 *   takes the tap. Screen readers hear whether it is selected, and its click and long click toggle it; outside
 *   selection mode a custom action starts it with the message ([SelectionEvent.Select]).
 * - **Reactions**: tapping a badge adds or takes back the user's reaction ([ChatEvent.ToggleReaction]) with a toggle
 *   haptic, the badge crossfading on the motion scheme's fast effects spring ([ReactionToggleState]); "+N" opens the
 *   actions sheet at its reactions picker ([ChatEvent.ShowAllReactions]), where all of them show.
 * - **Reply quote**: tapping it shows the replied message ([ChatEvent.OpenReply]).
 * - **Highlight**: after a jump to the bubble, a `secondaryContainer` band behind the row fades in and out
 *   ([jumpHighlight]), read in the draw phase.
 * - Everything shown is in [bubble], mapped by the ViewModel, in [fileState], the file of a voice message, song or
 *   document, in [playback], how a voice message or song plays, and in [uploads], the uploads of the bubble's messages
 *   being sent (cancelled by screen readers through a custom action too); the text is built once per message
 *   ([AnnotatedTextCache]). No effects but a failed message's wait ([rememberResendSeconds], read where the row is
 *   described, so its moving on recomposes nothing), no fixed heights, so it grows with the font scale
 *   (`docs/PERFORMANCE.md` §4).
 */
@Composable
internal fun MessageBubbleRow(
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    playback: Playback,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
    uploads: ImmutableMap<Long, MessageUpload> = persistentMapOf(),
    selection: RowSelection? = null,
    check: RowSelection? = selection,
    reveal: SelectionReveal? = null,
) {
    val strings = LocalResources.current
    val privacy = rememberPrivacyHiding(bubble, selecting = selection != null)
    val showActions = rememberActionsOpener(bubble.id, onEvent, resources.lift, privacy)
    val focus = remember { MutableInteractionSource() }
    val input = remember(focus, showActions) { BubbleInput(showActions.press, focus, showActions) }
    val isSelected = selection?.isSelected == true
    val toggle = rememberSelectionToggle(bubble.id, isSelected, onEvent)
    val swipe = rowSwipe(bubble, selecting = selection != null, resources, onEvent)
    // Not while hidden: the drag would hand its files out and show a file's name.
    val dragOut = rememberBubbleDragOut(bubble, resources.dragOut.takeUnless { privacy.hidden })
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val reminder = LocalReminderChips.current?.labelFor(bubble.id)
    val wait = rememberResendSeconds(bubble.resendWait, spoken = true)
    val listsButtons = remember { mutableStateOf(false) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .jumpHighlight(resources.jump, bubble, rememberJumpHighlightStyle())
                .bubbleGestures(selecting = selection != null, toggle, showActions, swipe, isRtl, dragOut)
                .bubbleKeys(focus, selecting = selection != null, toggle, showActions)
                .playEffectOnClick(effectEmojiOf(bubble), strings, selecting = selection != null)
                .clearAndSetSemantics {
                    contentDescription = rowDescription(strings, privacy, bubble, reminder, wait.longValue)
                    if (selection != null) return@clearAndSetSemantics selectionSemantics(strings, isSelected, toggle)
                    openActionsSemantics(strings, showActions, privacy)
                    customActions =
                        rowActions(
                            resources = strings,
                            bubble = bubble,
                            fileState = fileState,
                            isPlaying = playback.isPlaying,
                            style = resources,
                            uploads = uploads,
                            hiding = privacy,
                            reminder = reminder,
                            onListButtons = { listsButtons.value = true },
                            onEvent = onEvent,
                        )
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        check?.let { SelectionCheck(it.isSelected, reveal?.let { r -> Modifier.selectionReveal(r) } ?: Modifier) }
        BubbleRowContent(
            bubble = bubble,
            fileState = fileState,
            playback = playback,
            resources = resources,
            onEvent = onEvent,
            uploads = uploads,
            isSelected = isSelected,
            modifier = Modifier.weight(1f).then(if (swipe != null) Modifier.swipeOffset(swipe) else Modifier),
            input = input,
            showsShare = selection == null && bubble.showsSideButton(resources.share, resources.shortcuts),
            privacy = privacy,
        )
    }
    MessageButtonsHost(listsButtons, bubble, privacy, resources.onLinkClick, onEvent)
}

/** The row's swipe to reply, unless it is off, where the user can reply to [bubble] and is not [selecting] messages. */
@Composable
private fun rowSwipe(
    bubble: ChatItem.Bubble,
    selecting: Boolean,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
): SwipeToReplyState? =
    if (resources.swipe.isOn && !selecting && bubble.canBeRepliedTo(resources.shortcuts)) {
        rememberSwipeToReply(bubble.id, onEvent, resources.swipe)
    } else {
        null
    }

/**
 * The bubble of a row, at the end for outgoing messages and at the start for incoming ones, beside the sender's avatar
 * in group chats; the list's rows and the message lifted for its floating menu ([MessageActionsMenu]) both show it.
 * The bubble shows the row's focus ring and presses, and its taps open the actions, as [input] says. Where
 * [showsShare] (the list's rows of channel posts, outside selection mode), the share button sits beside it
 * ([WithShareButton]), forwarding it ([ChatEvent.Forward]).
 */
@Suppress("LongParameterList") // The bubble, its states and look, and where its content sends events.
@Composable
internal fun BubbleRowContent(
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    playback: Playback,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    uploads: ImmutableMap<Long, MessageUpload>,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    input: BubbleInput? = null,
    showsShare: Boolean = false,
    privacy: PrivacyHiding = PrivacyHiding.None,
) = CompositionLocalProvider(
    LocalPrivacyHidden provides privacy.hidden,
    LocalPrivacyPartReveal provides privacy.partReveal(),
) {
    // Each part the floating copy shows too, so that the share button beside them, which it does not, stays.
    val shown = Modifier.hiddenUnderCopy(input?.opener)
    WithAvatarColumn(
        isOutgoing = bubble.isOutgoing,
        modifier = modifier.privacyReveal(privacy),
        avatarColumn = {
            if (bubble.hasAvatarColumn) SenderAvatarColumn(bubble.avatar, shown, bubble.senderUserId, onEvent)
        },
    ) {
        val messageBubble: @Composable (Modifier) -> Unit = { bubbleModifier ->
            MessageBubble(
                bubble = bubble,
                fileState = fileState,
                playback = playback,
                resources = resources,
                onEvent = onEvent,
                uploads = uploads,
                isSelected = isSelected,
                modifier = bubbleModifier,
                input = input,
            )
        }
        // Vivid bubbles have their sender's name above them (docs/DESIGN_SYSTEM.md §13.6), with the button beside
        // them too where there is one, as on the pinned page.
        val named: @Composable (Modifier) -> Unit =
            if (resources.theme.namesAbove(bubble)) {
                { namedModifier ->
                    WithNameAbove(
                        modifier = namedModifier,
                        name = { SenderNameAbove(bubble, resources.theme, onEvent) },
                        bubble = { messageBubble(Modifier) },
                    )
                }
            } else {
                messageBubble
            }
        if (showsShare) {
            WithShareButton(
                isOutgoing = bubble.isOutgoing,
                style = resources.share,
                onShare = { onEvent(resources.share.eventFor(bubble)) },
                modifier = Modifier,
                bubble = { named(shown.messageArea()) },
            )
        } else {
            named(shown.messageArea())
        }
    }
}

@Suppress("LongParameterList") // The bubble, its states and look, and where its content sends events.
@Composable
private fun MessageBubble(
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    playback: Playback,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    uploads: ImmutableMap<Long, MessageUpload>,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    input: BubbleInput? = null,
) {
    val style = resources.theme.styleOf(bubble.isOutgoing, isSelected, bubble.senderHue, bubble.isChannelPost)
    val position = bubble.position
    val shape = resources.theme.shapes.of(bubble.isOutgoing, position.joinsPrevious, position.joinsNext)
    val sizes = MaterialTheme.sizes
    val bubbleModifier = modifier.maxWidthFraction(sizes.bubbleMaxWidthFraction, sizes.bubbleMaxWidth)
    val frameKind = frameKindOf(bubble, MaterialTheme.chatStyle.shouts)
    val bare = frameKind.isBare
    val bareShape = MaterialTheme.shapes.large
    // A message that mentions the user is ringed in `primary` (docs/DESIGN_SYSTEM.md §13.6), the keyword alert match
    // the match bar shows in `tertiary` (board 30, §13.13).
    val keywordRing = bubble.keywordMatches.isNotEmpty()
    val mentionRing = resources.theme.rings(bubble)
    val ringColor = if (keywordRing) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val frame: @Composable (Modifier) -> Unit = { outer ->
        // The focus ring in the frame's shape: the bubble's, or around content without a bubble.
        val frameShape = if (bare) bareShape else shape
        val ringed = if (mentionRing) outer.border(sizes.avatarRing, ringColor, frameShape) else outer
        val modifier =
            ringed.bubbleFocusRing(input?.focus, frameShape).pressLayer(input?.press, frameShape, style.colors.content)
        when (frameKind) {
            FrameKind.Emoji -> {
                EmojiBubble(bubble, style.colors, onEvent, modifier)
            }

            FrameKind.Shout -> {
                ShoutBubble(bubble, resources.theme, style.colors, onEvent, modifier)
            }

            FrameKind.Bare -> {
                BareBubble(bubble, playback, style.colors, onEvent, modifier, canTranscribe = resources.canTranscribe)
            }

            FrameKind.Media -> {
                MediaBubble(
                    bubble,
                    style,
                    shape,
                    resources,
                    onEvent,
                    uploads,
                    modifier,
                )
            }

            FrameKind.Padded -> {
                PaddedBubble(bubble, fileState, playback, style, shape, resources, onEvent, uploads, modifier)
            }
        }
    }
    val hueTheme = resources.theme.takeIf { it.hues.isNotEmpty() }
    CompositionLocalProvider(LocalContentColor provides style.colors.content, LocalHueTheme provides hueTheme) {
        BubbleStack(
            bubble = bubble,
            // Over the bubble's bottom padding, clear of the time; below content without a bubble.
            overlap = if (bare) 0.dp else MaterialTheme.spacing.small,
            reactions = resources.reactions,
            opener = input?.opener,
            onEvent = onEvent,
            modifier = bubbleModifier,
            frame = frame,
        )
    }
}

/**
 * Padded content and text in a bubble of [shape], padded so the text and the time keep clear of the round corners: one
 * layout ([rememberTextBubbleMeasurePolicy]) for the header, the content, the text, the link preview and the meta.
 */
@Suppress("LongParameterList") // The bubble, its states and look, and where its content sends events.
@Composable
private fun PaddedBubble(
    bubble: ChatItem.Bubble,
    fileState: FileState?,
    playback: Playback,
    style: BubbleStyle,
    shape: CornerBasedShape,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    uploads: ImmutableMap<Long, MessageUpload>,
    modifier: Modifier = Modifier,
) {
    val shown = rememberShownBubble(bubble, LocalBubbleChanges.current)
    val background = shown.shapeOnTheWay(bubble, shape, resources.theme)
    Layout(
        contents =
            listOf(
                {
                    BubbleHeader(bubble, style.colors, onEvent)
                    val content = bubble.content
                    if (content is MessageContent.RichMessage) {
                        RichMessageBody(bubble, content.message, style, resources, onEvent)
                    } else {
                        MessageContentBody(
                            bubble = bubble,
                            fileState = fileState,
                            playback = playback,
                            colors = style.colors,
                            onEvent = onEvent,
                            uploads = uploads,
                            showsUpdateLink = resources.showsUpdateLink,
                            canTranscribe = resources.canTranscribe,
                        )
                    }
                },
                {
                    BubbleTexts(shown) { text, layout, modifier ->
                        BubbleText(text, style, resources, onEvent, layout, modifier)
                    }
                },
                {
                    bubble.linkPreview?.let { BubbleLinkPreview(it, style.colors, resources.onLinkClick) }
                },
                { ShownMeta(shown, bubble, style.colors) },
            ),
        modifier = modifier.background(style.colors.container, background).clipChange(shown),
        measurePolicy = rememberTextBubbleMeasurePolicy(shown.textLayout, shown),
    )
}

/**
 * Edge-to-edge media in a bubble as wide as the media, on the bubble's [shape], one layout
 * ([rememberMediaBubbleMeasurePolicy]): the name, forward and reply above it with the usual padding; below it the
 * caption and link preview with the meta; without either, the meta (where it shows) on a pill over the media's bottom
 * end. The media's own corners ([mediaCorners]) are where the media viewer's container transform starts and ends. The
 * bubble is not clipped: its container is painted in its shape around the media, not under it
 * ([backgroundAroundMedia]), the media clips itself to those corners without a path (`clipCorners`), and the rest
 * keeps clear of the corners in the bubble's padding.
 */
@Suppress("LongParameterList") // The bubble, its look, and what it passes on to its content.
@Composable
private fun MediaBubble(
    bubble: ChatItem.Bubble,
    style: BubbleStyle,
    shape: CornerBasedShape,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    uploads: ImmutableMap<Long, MessageUpload>,
    modifier: Modifier = Modifier,
) {
    val colors = style.colors
    val hasHeader = bubble.showsSenderName || bubble.forwardedFrom != null || bubble.reply != null
    val captionless =
        bubble.text.text.isEmpty() && bubble.linkPreview == null && !bubble.content.showsNoteBelowMedia
    val mediaShape = remember(shape, hasHeader, captionless) { shape.mediaCorners(hasHeader, hasFooter = !captionless) }
    val shown = rememberShownBubble(bubble, LocalBubbleChanges.current)
    val placement = remember { MediaPlacement() }
    // A photo, video, GIF or album covers its place, which the container then leaves out; paid media keeps its note
    // there.
    val coversItsPlace = bubble.content !is MessageContent.PaidMedia
    Layout(
        contents =
            listOf(
                { BubbleHeader(bubble, colors, onEvent) },
                {
                    MessageContentBody(
                        bubble = bubble,
                        fileState = null,
                        playback = Playback.Stopped,
                        colors = colors,
                        onEvent = onEvent,
                        mediaShape = mediaShape,
                        uploads = uploads,
                        mediaDownloads = resources.mediaDownloads,
                    )
                },
                { if (captionless && bubble.showsTime) OverlayMeta(bubble) },
                {
                    BubbleTexts(shown) { text, layout, modifier ->
                        BubbleText(text, style, resources, onEvent, layout, modifier)
                    }
                },
                {
                    bubble.linkPreview?.let { BubbleLinkPreview(it, colors, resources.onLinkClick) }
                },
                { if (!captionless) ShownMeta(shown, bubble, colors) },
            ),
        modifier =
            modifier
                .width(edgeToEdgeWidth(bubble.content, isAlbum = bubble.album != null))
                .then(
                    if (coversItsPlace) {
                        Modifier.backgroundAroundMedia(colors.container, shape, placement)
                    } else {
                        Modifier.background(colors.container, shape)
                    },
                ).clipChange(shown),
        measurePolicy = rememberMediaBubbleMeasurePolicy(shown.textLayout, placement, shown),
    )
}

/**
 * The sender's name (first of a group in group chats), "Forwarded from …" and the reply quote, whichever there are;
 * the name opens the sender's profile, "Forwarded from …" where the message comes from ([ForwardSource]), and the quote
 * shows its message when tapped, if it opens one.
 */
@Composable
internal fun BubbleHeader(
    bubble: ChatItem.Bubble,
    colors: BubbleColors,
    onEvent: (ChatEvent) -> Unit,
) {
    val hueTheme = LocalHueTheme.current
    // A vivid bubble's name is above it (SenderNameAbove).
    if (bubble.showsSenderName && !hueTheme.isVivid(colors)) {
        val nameColor = hueNameColor(bubble.senderHue, bubble.senderId, colors)
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = bubble.sender.resolve(),
                // Its touch target reaches past the line, without moving what is around it; in the list, the bubble's
                // own semantics offer the profile to screen readers.
                modifier = Modifier.openProfileTarget(bubble.senderUserId, MaterialTheme.shapes.extraSmall, onEvent),
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.userContent,
            )
            // Without hues (Default group bubbles) the role's pill takes the name's color.
            bubble.senderRole?.let { RolePill(it, hueTheme?.inkOf(bubble.senderHue) ?: nameColor, colors.container) }
        }
    }
    bubble.forwardedFrom?.let { forwarded ->
        val source = bubble.forwardSource
        val open = remember(source, onEvent) { source?.let { { onEvent(ChatEvent.OpenForwardSource(it)) } } }
        Text(
            text = forwarded.resolve(),
            // Opens the profile, chat or post it comes from; its touch target reaches past the line, moving nothing.
            modifier =
                if (open == null) {
                    Modifier
                } else {
                    Modifier.openTarget(R.string.chat_forward_open_source, MaterialTheme.shapes.extraSmall, open)
                },
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // "Forwarded from" and an isolated name: the language's direction, not the layout's.
            style = MaterialTheme.typography.labelMedium.userContent,
        )
    }
    bubble.reply?.let { reply ->
        val messageId = reply.messageId
        val onOpen = remember(messageId, onEvent) { messageId?.let { { onEvent(ChatEvent.OpenReply(it)) } } }
        ReplyQuoteBlock(reply, colors, onOpen)
    }
}

/**
 * The text or caption ([BubbleWords]) as [textLayout] holds it, with the platform's selection once a word of it was
 * held ([SelectedMessageText]) and until the privacy screen hides it. It keeps its size and every line its place.
 */
@Composable
private fun BubbleText(
    bubble: ChatItem.Bubble,
    style: BubbleStyle,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    textLayout: TextLayoutHolder,
    modifier: Modifier = Modifier,
) {
    val selection = resources.lift.textSelection
    if (selection.isIn(textLayout) && !LocalPrivacyHidden.current) {
        SelectedMessageText(selection, bubble.id, bubble.canBeRepliedTo(resources.shortcuts), onEvent, modifier) {
            BubbleWords(bubble, style, resources, onEvent, textLayout)
        }
    } else {
        BubbleWords(bubble, style, resources, onEvent, textLayout, modifier)
    }
}

/**
 * The text or caption in the message text style (`bodyLarge` at the size chosen in Chat appearance,
 * `MaterialTheme.chatStyle`) with its entities ([AnnotatedTextCache]); tapping a spoiler reveals it. Its code,
 * code blocks and hidden spoilers are rounded `small` blocks drawn behind it from its layout ([textBlocks]), in the
 * draw phase; so are the words the search in the chat marks in the result it shows ([ChatItem.Bubble.searchMatch]),
 * on `tertiary` in `onTertiary`, which changes no glyph's width, so the bubble keeps its size; the user's mentions
 * ([ChatItem.Bubble.myMentions]) are chips on `primary` in `onPrimary` and the emphasized weight. Its custom emoji show
 * their pictures over their fallback emoji ([customEmoji], from [LocalCustomEmoji]), drawn in the draw phase too, in
 * the text's color where they take it. Its layout is kept in [textLayout], for the bubble's layout to put the meta
 * after its last line, and for the row's long press to find the link, code block or word under it ([textTarget]).
 */
@Composable
private fun BubbleWords(
    bubble: ChatItem.Bubble,
    style: BubbleStyle,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
    textLayout: TextLayoutHolder,
    modifier: Modifier = Modifier,
) {
    val onSpoilerClick =
        remember(bubble.id, onEvent) { LinkInteractionListener { onEvent(ChatEvent.RevealSpoilers(bubble.id)) } }
    val formatted = resources.textOf(bubble, style.text, onSpoilerClick)
    val text = shownText(bubble, formatted)
    val messageText = MaterialTheme.chatStyle.messageTextFor(remember(text) { trackingOf(text) }).userContent
    val customEmoji = LocalCustomEmoji.current?.takeIf { text.hasCustomEmoji() }
    val hasBlocks = text.hasTextBlocks()
    val canCopy = resources.shortcuts.canCopy && bubble.canBeSaved
    if (hasBlocks || customEmoji != null) {
        val blocks = remember { TextBlocksLayout() }
        val onLayout =
            remember(blocks, textLayout) {
                { result: TextLayoutResult ->
                    blocks.onTextLayout(result)
                    textLayout.result = result
                }
            }
        val content = style.colors.content
        val tint = remember(content) { ColorProducer { content } }
        val blocksModifier =
            if (hasBlocks) {
                Modifier.textBlocks(
                    layout = blocks,
                    codeColor = style.text.codeBackground,
                    spoilerColor = style.text.spoilerColor,
                    shape = MaterialTheme.shapes.small,
                    horizontalPadding = MaterialTheme.sizes.textBlockPadding,
                    matchColor = MaterialTheme.colorScheme.tertiary,
                    mentionColor = MaterialTheme.colorScheme.primary,
                    keywordColor = MaterialTheme.colorScheme.tertiaryContainer,
                )
            } else {
                Modifier
            }
        Text(
            text = text,
            // Behind the text the blocks, then the custom emoji over it, in a layer of their own.
            modifier =
                modifier
                    .privacyCover(currentPrivacyCover(messageText))
                    .then(blocksModifier)
                    .customEmoji(customEmoji, blocks, tint)
                    .textTarget(textLayout, canCopy),
            color = content,
            style = messageText,
            onTextLayout = onLayout,
        )
    } else {
        Text(
            text = text,
            modifier = modifier.privacyCover(currentPrivacyCover(messageText)).textTarget(textLayout, canCopy),
            color = style.colors.content,
            style = messageText,
            onTextLayout = { textLayout.result = it },
        )
    }
}

/** At most [fraction] of the available width, and at most [max]. */
private fun Modifier.maxWidthFraction(
    fraction: Float,
    max: Dp,
): Modifier =
    layout { measurable, constraints ->
        val maxWidth =
            minOf(
                (constraints.maxWidth * fraction).toInt(),
                max.roundToPx(),
            ).coerceAtLeast(constraints.minWidth)
        val placeable = measurable.measure(constraints.copy(maxWidth = maxWidth))
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
