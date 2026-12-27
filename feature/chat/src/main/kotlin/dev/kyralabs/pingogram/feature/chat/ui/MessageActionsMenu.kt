package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scrim
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.component.rememberSelectionBack
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.content.downloadableFileId
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import kotlinx.collections.immutable.ImmutableList

/**
 * The floating actions of a long-pressed message (`REQUIREMENTS.md` FR-C6, FR-C7; `docs/DESIGN_SYSTEM.md` §6 "Message
 * actions"), so the message stays in view as they open: the [message] lifted where it was ([anchor]) over a [Scrim],
 * with the conversation behind it blurred ([blurBehindMenu], API 31+), its quick reactions above it and its actions
 * below.
 *
 * - **Reactions**: a pill of the quick reactions ([ReactionToggleButton]s, which morph when chosen), scrolling
 *   sideways where they do not fit, ending in the medium icon button that opens the reactions picker
 *   ([MoreReactionsButton]) in a bottom sheet over the menu ([MessageActionsBottomSheet]).
 * - **Menu**: Material 3 Expressive menu groups ([DropdownMenuGroup], [MenuDefaults.groupShape] and
 *   [MenuDefaults.itemShape]): the everyday actions, then reporting and deleting in `error` in a group of their own.
 *   The groups sit in this overlay rather than in a `DropdownMenuPopup` window, so that the message, its reactions and
 *   its menu move as one and the predictive back gesture reaches them.
 * - **Fitting**: the reactions, the message and the menu stay together, aligned with the bubble's side. Where they do
 *   not fit around the message's place in the safe area, they move into view on the motion scheme's default spatial
 *   spring; a menu too tall scrolls. A message too tall to leave room for them stays in place, only the edges of its
 *   copy moving ([LiftedWindow]), from the part the list shows to the room around the pressed line. There it scrolls,
 *   also by a drag beside it, and the conversation with it, which stays where the user scrolled it.
 * - **Text**: a second long press on the lifted message selects its text where it may be copied
 *   ([SelectionContainer]), which the platform's text toolbar copies; where the user may reply to it, the toolbar's
 *   "Quote" replies quoting the selection ([LiftedText]).
 * - **Motion**: the scrim and the blur fade in on the default effects spring as the reactions and the menu grow from
 *   the bubble on the fast spatial spring. A reaction or an action, a tap on the scrim and back fade them out (the
 *   message returning to its place), then send their event; the back gesture is predictive, shrinking them to 90%
 *   ([predictiveBackScale]).
 *
 * Its touch path only: screen readers that explore by touch and short windows get the bottom sheet
 * ([MessageLiftState.lift]).
 */
@Suppress("LongParameterList") // The actions, where the message was and its side, the lift, events, the message.
@Composable
internal fun MessageActionsMenu(
    sheet: MessageActionsSheet,
    anchor: LiftAnchor,
    isOutgoing: Boolean,
    lift: MessageLiftState,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
    message: @Composable () -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme
    val motion = remember(lift, scope) { MenuMotion(lift, scope, motionScheme) }
    val overscroll = rememberOverscrollEffect()
    val window = remember(motion, anchor) { LiftedWindow(anchor.row, overscroll) { motion.move.value } }
    LaunchedEffect(motion) { motion.open() }
    ReportWindowDrags(window, onEvent)
    // However the menu leaves (its own close, or the actions closing elsewhere), nothing stays lifted or blurred.
    DisposableEffect(lift) { onDispose { lift.clear() } }
    val close: (ChatEvent) -> Unit =
        remember(motion, window) { { event -> motion.close(window) { currentOnEvent(event) } } }
    val back = rememberSelectionBack(enabled = !motion.closing) { close(ChatEvent.DismissMessageActions) }
    val alignRight = isOutgoing == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    val originX = if (alignRight) 1f else 0f
    // Beside a tall message too: the conversation scrolls with it.
    val scrolling = Modifier.scrollsWindow(window, enabled = window.isTall && !motion.closing)
    Box(modifier.fillMaxSize().menuFocus(rememberMenuFocus(lift)) { close(ChatEvent.DismissMessageActions) }) {
        Scrim(
            contentDescription = stringResource(R.string.message_actions_close),
            onClick = { close(ChatEvent.DismissMessageActions) },
            modifier = scrolling,
            alpha = { lift.visibility },
        )
        MenuLayout(
            anchor = anchor,
            alignRight = alignRight,
            window = window,
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(MaterialTheme.spacing.small)
                    .predictiveBackScale { back.value },
        ) {
            Box(Modifier.popIn(motion, lift, TransformOrigin(originX, 1f))) {
                if (sheet.reactions.isNotEmpty() || sheet.picker != null) {
                    ReactionsBar(
                        sheet = sheet,
                        onReaction = { close(ChatEvent.ToggleReaction(sheet.reactionsMessageId, it.label)) },
                        onMore = { currentOnEvent(ChatEvent.ExpandReactions) },
                    )
                }
            }
            LiftedText(
                sheet = sheet,
                onQuote = { close(it) },
                modifier = Modifier.liftedWindow(window, scrolling, menuSoftEdge()) { motion.alphaOf(window) },
                content = message,
            )
            MenuGroups(
                actions = sheet.actions,
                sentAt = sheet.sentAt,
                onAction = { close(it.eventFor(sheet)) },
                modifier = Modifier.popIn(motion, lift, TransformOrigin(originX, 0f)),
            )
        }
    }
    if (sheet.showsPicker && sheet.picker != null) MessageActionsBottomSheet(sheet, onEvent, onClose = close)
}

/**
 * The lifted message, shown through its window by [modifier]: its text can be selected ([SelectableText]) only where
 * [sheet] lets it be copied.
 */
@Composable
private fun LiftedText(
    sheet: MessageActionsSheet,
    onQuote: (ReplyEvent) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val lifted = modifier.testTag(LIFTED_MESSAGE_TAG)
    if (sheet.canCopyText) {
        SelectableText(sheet, onQuote, lifted, content)
    } else {
        Box(lifted, propagateMinConstraints = true) { content() }
    }
}

/**
 * [content] in a [SelectionContainer]. Where [sheet] offers replying, its text selection's menu (the platform's text
 * toolbar) offers "Quote" after its own items, which goes to [onQuote] as [ReplyEvent.Quote] with what is selected,
 * read as the menu opens.
 */
@Composable
private fun SelectableText(
    sheet: MessageActionsSheet,
    onQuote: (ReplyEvent) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val selection = rememberSelectionState()
    val canQuote = MessageAction.Reply in sheet.actions
    val quoteLabel = stringResource(R.string.quote_action)
    val currentOnQuote by rememberUpdatedState(onQuote)
    val messageId = sheet.messageId
    val quote =
        if (canQuote) {
            Modifier.appendTextContextMenuComponents {
                val selected = selection.selectedTexts.map { it.text }
                if (selected.any { it.isNotBlank() }) {
                    item(QuoteMenuKey, quoteLabel, R.drawable.ic_format_quote) {
                        close()
                        currentOnQuote(ReplyEvent.Quote(messageId, selected))
                    }
                }
            }
        } else {
            Modifier
        }
    SelectionContainer(
        state = selection,
        modifier = modifier.then(quote),
        content = content,
    )
}

/** The key of "Quote" in the lifted text's selection menu. */
private data object QuoteMenuKey

/**
 * The bubble of the open [actions] in [items] where a long press lifted it for the floating menu
 * ([MessageLiftState.anchor]), decided once as they open: not when they open at the reactions picker (a bubble's
 * "+N"), nor for a message no longer in the list, whose actions then show in their sheet.
 */
@Composable
internal fun liftedBubble(
    actions: MessageActionsSheet?,
    items: List<ChatItem>?,
    lift: MessageLiftState,
): ChatItem.Bubble? {
    val id = actions?.messageId
    val lifted = remember(id) { actions != null && !actions.showsPicker && lift.anchor?.messageId == id }
    return items.takeIf { lifted }?.firstOrNull { it is ChatItem.Bubble && it.id == id } as? ChatItem.Bubble
}

/**
 * The lifted copy of [bubble], as the list shows it (its file and uploads from [transfers], its [playback]); nothing
 * in it acts but the text selection around it, and, while the privacy screen hides it ([privacy], FR-X25), the tap
 * that shows it, as on its row.
 */
@Composable
internal fun LiftedBubble(
    bubble: ChatItem.Bubble,
    transfers: ChatTransfers,
    playback: MessagePlayback?,
    resources: BubbleResources,
    privacy: PrivacyHiding = PrivacyHiding.None,
) {
    val transferStates = transfers.collect()
    val fileState = transferStates.fileState(bubble.content.downloadableFileId)
    val bubblePlayback = playback?.takeIf { it.messageId == bubble.id }?.playback ?: Playback.Stopped
    val press = resources.lift.anchor?.press
    BubbleRowContent(
        bubble = bubble,
        fileState = fileState,
        playback = bubblePlayback,
        resources = resources,
        onEvent = {},
        uploads = transferStates.uploadsOf(bubble),
        isSelected = false,
        modifier = Modifier.fillMaxWidth(),
        input = remember(press) { BubbleInput(press) },
        privacy = privacy,
    )
}

/** The quick reactions in a pill of the menu's color, scrolling sideways, then the button that opens the picker. */
@Composable
private fun ReactionsBar(
    sheet: MessageActionsSheet,
    onReaction: (ReactionOption) -> Unit,
    onMore: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val style = rememberReactionButtonStyle()
    Surface(
        shape = CircleShape,
        color = MenuDefaults.groupStandardContainerColor,
        shadowElevation = MenuDefaults.ShadowElevation,
    ) {
        Row(
            modifier = Modifier.padding(spacing.extraSmall),
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
            ) {
                sheet.reactions.forEach { reaction ->
                    ReactionToggleButton(
                        reaction = reaction,
                        picture = sheet.pictureOf(reaction.label),
                        style = style,
                        onToggle = { onReaction(reaction) },
                    )
                }
            }
            if (sheet.picker != null) MoreReactionsButton(onMore)
        }
    }
}

/**
 * The actions as expressive menu groups: the everyday ones under when the message was sent ([sentAt]), then reporting
 * and deleting in `error`; scrolls where the window has no room for all of them, with a soft edge where it goes on.
 */
@Composable
private fun MenuGroups(
    actions: ImmutableList<MessageAction>,
    sentAt: UiText?,
    onAction: (MessageAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = remember(actions) { actionGroups(actions) }
    val scroll = rememberScrollState()
    Column(
        // Room below the last group for its shadow, which the scroll would clip.
        modifier =
            modifier
                .width(IntrinsicSize.Max)
                .softEdges(scroll, menuSoftEdge())
                .verticalScroll(scroll)
                .testTag(MESSAGE_ACTIONS_TAG)
                .padding(bottom = MaterialTheme.spacing.small),
        verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing),
    ) {
        groups.forEachIndexed { groupIndex, group ->
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size)) {
                if (groupIndex == 0 && sentAt != null) {
                    MenuDefaults.DropdownMenuGroupLabel(padding = menuLabelPadding()) { Text(sentAt.resolve()) }
                }
                group.forEachIndexed { index, action ->
                    MenuAction(
                        action,
                        action.label,
                        MenuDefaults.itemShape(index, group.size).shape,
                    ) { onAction(action) }
                }
            }
        }
    }
}

/** One action of the menu: its icon and [label], in `error` for reporting and deleting. */
@Composable
private fun MenuAction(
    action: MessageAction,
    @StringRes label: Int,
    shape: Shape,
    onClick: () -> Unit,
) {
    val error = MaterialTheme.colorScheme.error
    DropdownMenuItem(
        onClick = onClick,
        text = { Text(stringResource(label)) },
        shape = shape,
        // "message_action_Delete": `benchmark/`'s journeys find the actions by it.
        modifier = Modifier.fillMaxWidth().testTag("message_action_${action.name}"),
        leadingIcon = { Icon(painterResource(action.icon), contentDescription = null) },
        colors =
            if (action.isDestructive) {
                MenuDefaults.itemColors(textColor = error, leadingIconColor = error)
            } else {
                MenuDefaults.itemColors()
            },
    )
}

/** Grows from [origin] on the [motion]'s pop and fades with the [lift]'s visibility, in the draw phase. */
private fun Modifier.popIn(
    motion: MenuMotion,
    lift: MessageLiftState,
    origin: TransformOrigin,
): Modifier =
    graphicsLayer {
        val scale = motion.pop.value
        scaleX = scale
        scaleY = scale
        alpha = lift.visibility
        transformOrigin = origin
    }

/** The floating menu of the user's own message 6 in the private chat, lifted from the middle of the window. */
@PingogramPreviews
@Composable
private fun MessageActionsMenuPreview() {
    PingogramPreview {
        val density = LocalDensity.current
        val window = LocalWindowInfo.current.containerSize
        val spacing = MaterialTheme.spacing
        val sizes = MaterialTheme.sizes
        val lift =
            remember(density, window) {
                with(density) {
                    val left = spacing.medium.toPx()
                    val bounds =
                        Rect(
                            offset = Offset(left, sizes.illustrationMaxSize.toPx()),
                            size = Size(window.width - 2 * left, sizes.headlineBadge.toPx()),
                        )
                    MessageLiftState(LiftAnchor(ChatPreviewData.ownMessageActions.messageId, bounds)).apply {
                        visibility = 1f
                    }
                }
            }
        ChatScreen(state = ChatPreviewData.ownActionsSheet, onEvent = {}, onBack = {}, lift = lift)
    }
}

/** The lifted copy of the message, for tests. */
internal const val LIFTED_MESSAGE_TAG = "lifted_message"

/** The actions' scrolling column, in the menu and the sheet alike: the benchmarks scroll it to "Delete". */
internal const val MESSAGE_ACTIONS_TAG = "message_actions"
