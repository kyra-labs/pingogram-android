package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.StringRes
import androidx.camera.core.SurfaceRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.IntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.ui.component.ContentSheet
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.component.rememberSelectionBack
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.preview.PingogramVariantPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.core.ui.trace.tracedMeasure
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaViewport
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachInputs
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuEffects
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachSheets
import dev.kyralabs.pingogram.feature.chat.ui.attach.closesAttachMenu
import dev.kyralabs.pingogram.feature.chat.ui.attach.rememberAttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotIntroArea
import dev.kyralabs.pingogram.feature.chat.ui.bot.CommandSuggestions
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyUiState
import dev.kyralabs.pingogram.feature.chat.ui.bots.keyboardPresses
import dev.kyralabs.pingogram.feature.chat.ui.composer.BotInput
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatBottomBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerFocusState
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.composer.rememberComposerFocusState
import dev.kyralabs.pingogram.feature.chat.ui.composer.withoutCameraUnless
import dev.kyralabs.pingogram.feature.chat.ui.content.PreviewImages
import dev.kyralabs.pingogram.feature.chat.ui.gif.LocalChatGifs
import dev.kyralabs.pingogram.feature.chat.ui.gif.rememberChatGifs
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotInput
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotUiState
import dev.kyralabs.pingogram.feature.chat.ui.panel.EmojiPanelEvent
import dev.kyralabs.pingogram.feature.chat.ui.panel.EmojiPanelUiState
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewStates
import dev.kyralabs.pingogram.feature.chat.ui.saved.ConversationTabsSlot
import dev.kyralabs.pingogram.feature.chat.ui.saved.LocalConversationTabs
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchUiState
import dev.kyralabs.pingogram.feature.chat.ui.search.SearchBottomBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.search.SearchTopBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.search.rememberSearchBack
import dev.kyralabs.pingogram.feature.chat.ui.secret.SecretChatIntro
import dev.kyralabs.pingogram.feature.chat.ui.translation.LocalBubbleChanges
import dev.kyralabs.pingogram.feature.chat.ui.translation.TranslateBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.translation.holdPlace
import dev.kyralabs.pingogram.feature.chat.ui.translation.rememberBubbleChanges
import dev.kyralabs.pingogram.feature.chat.ui.translation.rememberEntryIndex
import dev.kyralabs.pingogram.feature.chat.ui.videonote.RoundVideoPreview
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordModeUiState
import dev.kyralabs.pingogram.feature.chat.ui.voice.VoiceRecordingUiState
import dev.kyralabs.pingogram.feature.chat.ui.voice.voiceEvents
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationBackdropBox
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationSheet
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationWallpaperLayer
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackEvent
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackUi
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableList

/**
 * The conversation (`REQUIREMENTS.md` FR-C1–C3, FR-C5, FR-C8; `docs/DESIGN_SYSTEM.md` §5–6): the [ChatTopBar] on
 * `surfaceContainer` over the messages, newest at the bottom, on a rounded `surface` sheet ([ContentSheet]) that they
 * scroll in, and the composer below them ([ChatBottomBar]), above the keyboard and the system bars. Until [state]'s
 * first value, the top bar shows the chat as memory [known] it from the first frame, and the composer from the second
 * ([shownComposer]), so each is laid out in a frame of its own rather than with the messages.
 *
 * - **List**: a reverse-layout `LazyColumn` with a key and a content type per entry, each animating to its place on
 *   the motion scheme's springs, so a new message comes in from the bottom. It reports whether the oldest or the
 *   newest loaded message is within [LOAD_MORE_THRESHOLD] entries ([ChatEvent.NearOldestChanged],
 *   [ChatEvent.NearNewestChanged]), which messages it shows ([ChatEvent.MessagesVisible]) and where it rests
 *   ([ChatEvent.Rested]), with the state of older pages above the oldest message and of newer ones below the newest.
 *   It goes where the content's [ListAnchor] says, once per anchor ([FollowListAnchor]): the unread divider near the
 *   top, a message in the middle, or the newest message; a rotation or process death keeps the position.
 * - **Date pill**: while the list scrolls, the date of the topmost message floats at the top, fading in and out on the
 *   motion scheme's effects springs, read in the draw phase.
 * - **Jump to bottom**: a small FAB, with the unread count as badge, springs in once the newest message is out of
 *   view, or not loaded, and scrolls back to it; when the loaded messages do not reach it, it asks for the newest ones
 *   ([ChatEvent.ShowNewest]), which come with their anchor.
 * - **Jump to a message** ([jumpState]): a tapped quote's message, or the message the conversation was opened at,
 *   comes as an anchor: the list centres it and highlights it.
 * - **States**: a loading indicator once loading takes a moment (messages from TDLib's local database come sooner),
 *   with words that say so and "Try again" after about ten seconds ([ChatLoading]), an empty state, an error with
 *   retry, and a chat that does not exist. A secret chat shows what it is ([SecretChatIntro]) in place of the empty
 *   state, and above its oldest message once the list reaches it.
 * - **Composer** ([composerText], the view model's): where the user can write, whatever the messages' state; sending a
 *   message now scrolls to the newest one, where it shows (asking for it when the loaded messages do not reach it).
 *   Where they cannot, a label says why; in a channel they only
 *   read, there is nothing. Its reply or edit bar shows its message in the list when tapped, as a reply quote does;
 *   [composerFocus] gives its text field the focus when the user starts a reply or an edit. Its microphone records
 *   voice messages ([recording], the view model's, kept apart from [state]); one sent scrolls to the newest message
 *   too. Its emoji button opens the emoji and sticker panel ([emojiPanel], from its own view model, which gets
 *   [onEmojiPanelEvent]) in the keyboard's place; a sticker tapped there is sent and scrolls to the newest message.
 * - **Message actions**: a long press on a bubble lifts it with its actions in a floating menu over the blurred
 *   conversation ([MessageActionsMenu], [lift]); screen readers and short windows get them in a sheet
 *   ([MessageActionsBottomSheet]). Deleting asks first ([DeleteMessagesAlert]); tapping a bubble's reaction chip
 *   toggles the user's reaction; swiping a bubble replies to it ([swipeToReply]).
 * - **Attach menu**: the composer's attach button opens it inside the bar, with what [attach] gives; back, Esc, a
 *   swipe down on it, and a tap or scroll on the messages close it ([AttachMenuEffects], [closesAttachMenu]). Picked
 *   photos, videos and files show in their preview, a new poll in its form ([AttachSheets]). Sending them now scrolls
 *   to the newest message, as sending a text does. Bubbles being sent show their uploads ([ChatUiState.transfers]).
 * - **Selection mode** ([ChatUiState.selection]): the top bar shows how many messages are selected with a close
 *   button, the bubbles a check, and the selection toolbar ([SelectionBottomBar]) takes the composer's place, which
 *   leaves with the keyboard. Back (predictive, the toolbar following the gesture) and the close button leave it.
 * - **Report** of messages: its sheet ([ReportMessagesSheet]) with the reasons Telegram asks for, and the comment
 *   ([reportComment]).
 * - **Pinned messages** (`REQUIREMENTS.md` FR-C9): their bar sits at the top of the sheet, above the messages
 *   ([PinnedBarSlot]); a tap shows its message in the list and moves on to the next older one, and its list button
 *   opens the page of them all (`PinnedMessagesRoute`, through the route's `LocalPinnedMessagesLauncher`).
 * - **Translation** (`REQUIREMENTS.md` FR-C3): where Telegram suggests translating the chat, the translate bar sits
 *   below the pinned messages bar ([TranslateBarSlot]); translated bubbles show the translation with its label in the
 *   meta, and "Translate" or "Show original" are among a message's actions.
 * - **Bots** (`REQUIREMENTS.md` FR-C5): the composer's bot button opens their commands or menu
 *   ([BotEvent.OpenMenu]), the commands that a command being typed starts show above the composer
 *   ([commandSuggestions], the view model's, kept apart from [state]), and a bot's empty chat shows what it does
 *   ([BotIntroArea]) with "Start" in the composer's place. While the field holds an inline query ("@gif cats"), the
 *   bot's results show above the composer ([inlineResults], the view model's, kept apart from [state]); sending one
 *   scrolls to the newest message. A bot's keyboard ([botReply], the view model's too) shows in the system keyboard's
 *   place, with a toggle in the composer's pill, and gives way to the inline results.
 * - **Scheduled messages** (`REQUIREMENTS.md` FR-C5): where the chat holds messages the user scheduled, "3 scheduled
 *   messages" sits below those bars ([ScheduledBarSlot]), and a tap opens their list through [onOpenScheduledMessages];
 *   without it (a screen without the list) the bar is left out.
 * - **Search in the chat** (`REQUIREMENTS.md` §5.9, [search], the view model's, kept apart from [state]): the top
 *   bar's search button opens it; the search field ([searchQuery]) takes the top bar's place and the search's bar the
 *   composer's ([SearchTopBarSlot], [SearchBottomBarSlot]), with the result shown in the list as a tapped quote's
 *   message, its words marked. Back (predictive, the bar following the gesture) and the field's back button close it.
 * - **Keyboard and mouse** (`docs/DESIGN_SYSTEM.md` §9): a bubble takes the keyboard's focus with its focus ring, and
 *   Enter, the Menu key, Shift+F10 or a right click open its actions in the floating menu, which Esc closes; Ctrl+F
 *   opens the search, and Esc leaves selection mode or the search ([conversationKeys]).
 * - **Sponsored messages** of channels and bots (`REQUIREMENTS.md` §2) are cards among the messages
 *   ([SponsoredMessageCard]); one goes to TDLib as viewed once it is wholly on screen ([ReportSponsoredViews]), and
 *   its info button opens "About this ad" ([SponsoredMessageSheet]).
 *
 * - **Connection** (audit A11): while TDLib is not connected ([connection], the app's, not the view model's), the top
 *   bar says "Connecting…" and the like in place of the chat's status, and screen readers hear it change.
 *
 * [onBack] is the top bar's back button; null hides it, beside the chat list on expanded windows. [onOpenProfile],
 * where the app has profiles, is what the title of a private chat opens, [onOpenChatInfo] what that of a group or
 * channel opens; tapped mentions, senders' avatars and names
 * go to the view model ([ChatEvent.OpenMention], [ChatEvent.OpenProfile]). A forum topic's conversation adds
 * [topicAction] ("Manage topic") to the top bar.
 */
@Composable
internal fun ChatScreen(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberScrollingListState(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    jumpState: MessageJumpState = rememberMessageJumpState(),
    composerText: ComposerText = remember { ComposerText() },
    composerFocus: ComposerFocusState = rememberComposerFocusState(),
    attach: AttachInputs = remember { AttachInputs() },
    attachMenu: AttachMenuState = rememberAttachMenuState(),
    recording: VoiceRecordingUiState? = null,
    reportComment: TextFieldState = remember { TextFieldState() },
    emojiPanel: EmojiPanelUiState = EmojiPanelUiState(),
    onEmojiPanelEvent: (EmojiPanelEvent) -> Unit = {},
    lift: MessageLiftState = rememberMessageLiftState(),
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    commandSuggestions: CommandSuggestions? = null,
    inlineResults: InlineBotUiState? = null,
    search: ChatSearchUiState? = null,
    searchQuery: TextFieldState = remember { TextFieldState() },
    botReply: BotReplyUiState = BotReplyUiState(),
    topicAction: BarAction? = null,
    connection: ConnectionStatus = ConnectionStatus.Ready,
    onOpenScheduledMessages: (() -> Unit)? = null,
    welcome: WelcomePackUi? = null,
    onWelcomeEvent: (WelcomePackEvent) -> Unit = {},
    nextChannel: NextChannel? = null,
    recordMode: RecordModeUiState = RecordModeUiState(),
    videoNotePreview: SurfaceRequest? = null,
    known: KnownConversation? = null,
) {
    val selectionBack = rememberSelectionBack(enabled = state.selection != null) { onEvent(SelectionEvent.Clear) }
    val showJump by remember(listState) { derivedStateOf { listState.canScrollBackward } }
    val scrollToNewest = rememberJumpToNewest(listState, state.content, onEvent)
    val scrollToSent = rememberScrollingToSent(state.content, scrollToNewest)
    val bubbleResources = rememberChatBubbleResources(state, jumpState, lift, onEvent)
    val lifted = liftedBubble(state.messageActions, (state.content as? ChatContent.Content)?.items, lift)
    Box(modifier.conversationKeys(state, searching = search != null, attachMenu, onEvent).countTouches(lift.touches)) {
        PausedUnderMenu(lift) {
            ChatScaffold(
                state = state,
                header = state.header ?: known?.header,
                onEvent = onEvent,
                onBack = onBack,
                listState = listState,
                snackbarHostState = snackbarHostState,
                bubbleResources = bubbleResources,
                onOpenProfile = onOpenProfile,
                onOpenChatInfo = onOpenChatInfo,
                search = search,
                searchQuery = searchQuery,
                topicAction = topicAction,
                connection = connection,
                // A read channel's next unread one, outside selection mode and search.
                nextChannel = nextChannel.takeIf { state.selection == null && search == null },
                bottomBar = {
                    ChatScreenBottomBar(
                        state = state,
                        known = known,
                        search = search,
                        recording = recording,
                        recordMode = recordMode,
                        composerText = composerText,
                        composerFocus = composerFocus,
                        selectionBack = { selectionBack.value },
                        onEvent = onEvent,
                        onSent = scrollToSent,
                        emojiPanel = emojiPanel,
                        onEmojiPanelEvent = onEmojiPanelEvent,
                        commandSuggestions = commandSuggestions,
                        inlineResults = inlineResults,
                        botReply = botReply,
                        attach = attach,
                        attachMenu = attachMenu,
                    )
                },
                onOpenScheduledMessages = onOpenScheduledMessages,
                welcome = welcome,
                onWelcomeEvent = onWelcomeEvent,
                attachMenu = attachMenu,
                jumpButton = { JumpButtonSlot(state.content, showJump, state, scrollToNewest, onEvent, attachMenu) },
                modifier = Modifier.fillMaxSize().blurBehindMenu(lift, MaterialTheme.sizes.messageMenuBlur),
                // Over the messages, above the composer, while a video message records.
                overlay = { RoundVideoPreview(recording, videoNotePreview) },
            )
        }
        ConversationMenus(state, lifted, lift, bubbleResources, onEvent)
    }
    ChatSheets(state, onEvent, reportComment, recordMode.rationale, lift.takeIf { lifted == null })
    AttachSheets(state, attach, onEvent, scrollToSent)
}

/**
 * The screen's [Scaffold]: the top bar (with the selection's count), the [bottomBar], the [jumpButton] and the
 * snackbars around the messages on their sheet; [modifier] blurs it all behind the floating message menu. The
 * composer's [attachMenu] stays below the top bar, and a tap or scroll on the messages closes it. Over a Telegram
 * wallpaper ([ConversationBackdropBox]) the wallpaper fills it, blurred behind the top bar.
 */
@Suppress("LongParameterList") // The state, back, list, snackbars, what the bubbles share, search, connection, slots.
@Composable
private fun ChatScaffold(
    state: ChatUiState,
    header: ChatHeader?,
    onEvent: (ChatEvent) -> Unit,
    onBack: (() -> Unit)?,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    bubbleResources: BubbleResources,
    onOpenProfile: ((userId: Long) -> Unit)?,
    onOpenChatInfo: ((chatId: Long) -> Unit)?,
    search: ChatSearchUiState?,
    searchQuery: TextFieldState,
    topicAction: BarAction?,
    connection: ConnectionStatus,
    nextChannel: NextChannel?,
    attachMenu: AttachMenuState,
    bottomBar: @Composable () -> Unit,
    jumpButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onOpenScheduledMessages: (() -> Unit)? = null,
    welcome: WelcomePackUi? = null,
    onWelcomeEvent: (WelcomePackEvent) -> Unit = {},
    overlay: @Composable () -> Unit = {},
) {
    val selection = state.selection
    // Over a Telegram wallpaper (docs/DESIGN_SYSTEM.md §13.5) the wallpaper fills the window, blurred behind the top
    // bar, which takes the scheme of its brightness, and the sheet and the composer let it show through.
    ConversationBackdropBox(modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                tracedDisposal("chat.topBars.dispose") {
                    ConversationBarSlot { barColor ->
                        Column(Modifier.onSizeChanged { attachMenu.topBarHeight = it.height }) {
                            SearchTopBarSlot(
                                searching = search != null && selection == null,
                                query = searchQuery,
                                height = titleHeight(),
                                onClose = { onEvent(ChatSearchEvent.Close) },
                            ) {
                                ChatTopBar(
                                    header = header,
                                    onBack = onBack,
                                    selectedCount = selection?.messageIds?.size,
                                    onClearSelection = { onEvent(SelectionEvent.Clear) },
                                    onOpenProfile = onOpenProfile,
                                    onSecretChatEvent = onEvent,
                                    onOpenChatInfo = onOpenChatInfo,
                                    onSearch = { onEvent(ChatSearchEvent.Open) },
                                    topicAction = topicAction,
                                    connection = connection,
                                    onSetMuted = { onEvent(ChatEvent.SetMuted(it)) },
                                    containerColor = barColor,
                                )
                            }
                            // Saved Messages' and a forum's tabs, below its top bar as the folder tabs below the chat
                            // list's; they grow in once loaded instead of pushing the conversation down at once.
                            ConversationTabsSlot(LocalConversationTabs.current)
                        }
                    }
                }
            },
            bottomBar = { tracedDisposal("chat.composer.dispose", bottomBar) },
            // The sheet paints the top bar's container around itself (ContentSheet), so nothing lies under it; the
            // content keeps the color it had on that container. Over a wallpaper, the sheet and its surround are clear.
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = jumpButton,
            // Centred on the conversation's pane, "@" stacked above (docs/DESIGN_SYSTEM.md §13.5 "Jump buttons").
            floatingActionButtonPosition = FabPosition.Center,
        ) { innerPadding ->
            // The messages' sheet on the conversation's wallpaper, which shows blurred around it over a Telegram one.
            ConversationSheet(innerPadding, Modifier.consumeWindowInsets(innerPadding)) { padding ->
                Column(Modifier.fillMaxSize().closesAttachMenu(attachMenu)) {
                    // The search the top bar's More options opens, outside search and selection mode.
                    val onSearch = { onEvent(ChatSearchEvent.Open) }.takeIf { search == null && selection == null }
                    MessagesArea(state, onEvent, listState, bubbleResources, padding, nextChannel, onSearch, overlay) {
                        ConversationTopBars(state, onEvent, padding, onOpenScheduledMessages, welcome, onWelcomeEvent)
                    }
                }
            }
        }
    }
}

/**
 * The bottom of the screen: the composer ([ChatBottomBar]), or in selection mode the selection toolbar in its place
 * ([SelectionBottomBar]), which shrinks with the predictive back gesture's [selectionBack]. Sending reports through
 * [onSent], except an edit, whose message stays where it is; so does sending the voice message being [recording].
 * The option picked in the composer's [attachMenu] goes to [attach]. A command sent from the [commandSuggestions]
 * reports through [onSent] too, and so do a result of the [inlineResults] and a button of the bot's keyboard
 * ([botReply]) that sends its text.
 */
@Suppress("LongParameterList") // The state, search, the recording, the composer's text and focus, the panel, buttons.
@Composable
private fun ChatScreenBottomBar(
    state: ChatUiState,
    known: KnownConversation?,
    search: ChatSearchUiState?,
    recording: VoiceRecordingUiState?,
    recordMode: RecordModeUiState,
    composerText: ComposerText,
    composerFocus: ComposerFocusState,
    selectionBack: () -> Float,
    onEvent: (ChatEvent) -> Unit,
    onSent: (SendOptions) -> Unit,
    emojiPanel: EmojiPanelUiState,
    onEmojiPanelEvent: (EmojiPanelEvent) -> Unit,
    commandSuggestions: CommandSuggestions?,
    inlineResults: InlineBotUiState?,
    botReply: BotReplyUiState,
    attach: AttachInputs,
    attachMenu: AttachMenuState,
) {
    val composerState = shownComposer(state, known)
    // The attach menu's camera only where the device has one.
    val composer = remember(composerState, attach.hasCamera) { composerState.withoutCameraUnless(attach.hasCamera) }
    val bots = rememberBotInput(commandSuggestions, botReply, onEvent, onSent)
    val inline = rememberInlineInput(inlineResults, composerState, onEvent, onSent)
    // Remembered, so a new state (its first, say) does not compose the composer again for an equal function.
    val voice = remember(onEvent, onSent) { voiceEvents(onEvent, onSent = { onSent(SendOptions()) }) }
    AttachMenuEffects(attachMenu, composer, enabled = state.selection == null && search == null && recording == null)
    LeaveComposerWhileSelecting(selecting = state.selection != null)
    // Not while selecting: selection mode shows over search, and back leaves it first.
    val searchBack = rememberSearchBack(open = search != null, selecting = state.selection != null, onEvent)
    SelectionBottomBar(
        actions = state.selection?.actions,
        backProgress = selectionBack,
        onAction = { onEvent(SelectionEvent.Act(it)) },
    ) {
        val available = composerState as? ComposerUiState.Available
        SearchBottomBarSlot(search, onEvent, { searchBack.value }, composerFocus.takeIf { available != null }) {
            val editing = available?.bar is ComposerBar.Edit
            ChatBottomBar(
                composer = composer,
                text = composerText,
                onSend = { options ->
                    onEvent(ChatEvent.Send(options))
                    if (!editing) onSent(options)
                },
                onFocusChanged = { onEvent(ChatEvent.ComposerFocusChanged(it)) },
                focus = composerFocus,
                onShowBarMessage = { onEvent(ChatEvent.OpenReply(it)) },
                onCloseBar = { onEvent(if (editing) ChatEvent.CancelEdit else ChatEvent.CancelReply) },
                onReplaceMedia = { onEvent(ReplyEvent.ReplaceMedia) },
                onRemoveLinkPreview = { onEvent(ReplyEvent.RemoveLinkPreview) },
                attachMenu = attachMenu,
                onAttachPick = attach.onPick,
                recording = recording,
                onVoiceEvent = voice,
                recordMode = recordMode,
                onVideoNoteEvent = onEvent,
                onSendAs = { onEvent(SendAsEvent.Open) },
                panel = emojiPanel,
                onPanelEvent = onEmojiPanelEvent,
                onSendSticker = { sticker ->
                    onEvent(ChatEvent.SendSticker(sticker))
                    onSent(SendOptions())
                },
                onSendAnimation = { animation, captionAbove ->
                    onEvent(ChatEvent.SendAnimation(animation, captionAbove))
                    onSent(SendOptions())
                },
                onJoin = { onEvent(ChatEvent.JoinChat) },
                onOpenChat = { onEvent(ChatEvent.OpenChat(it)) },
                bots = bots,
                inline = inline,
                onPasteFiles = { uris, isMedia ->
                    onEvent(if (isMedia) ChatEvent.AttachMedia(uris) else ChatEvent.AttachFiles(uris))
                },
                onKeyboardFiles = onEvent,
            )
        }
    }
}

/**
 * What the sheet shows for [state]'s content: progress, an empty or error state, or the messages; below the newest of
 * a read channel's, once the list reaches it, the pull toward the [nextChannel] ([NextChannelIndicator]). The floating
 * date pill sits [floatingTop] pixels lower, below the stack of top bars, with a search button where [onSearch] is set.
 */
@Suppress("LongParameterList") // The state, its list and what the bubbles share, the sheet's padding, the next channel.
@Composable
internal fun ChatBody(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    listState: LazyListState,
    bubbleResources: BubbleResources,
    contentPadding: PaddingValues,
    nextChannel: NextChannel?,
    floatingTop: IntState,
    onSearch: (() -> Unit)?,
) {
    val bodyModifier = Modifier.fillMaxSize().padding(contentPadding)
    val onRetry = { onEvent(ChatEvent.Retry) }
    // Loading, empty, an error, not found and the messages replace one another with a crossfade; an update within one
    // (a new message, another error) does not. The list's state lives outside, so the messages keep their place.
    StateCrossfade(state.content, Modifier.fillMaxSize(), contentKey = { it::class }, label = "ChatBody") { content ->
        Box(Modifier.fillMaxSize()) {
            when (content) {
                ChatContent.Loading -> {
                    ChatLoading(isChatFound = state.header != null, onRetry = onRetry, modifier = bodyModifier)
                }

                ChatContent.Empty -> {
                    EmptyChatBody(state, bodyModifier)
                }

                is ChatContent.Error -> {
                    ChatError(content, onRetry = onRetry, modifier = bodyModifier)
                }

                ChatContent.NotFound -> {
                    ChatNotFound(bodyModifier)
                }

                is ChatContent.Content -> {
                    val pull = rememberNextChannelPull(nextChannel.takeIf { content.reachedEnd }, onEvent)
                    CompositionLocalProvider(
                        LocalChatGifs provides rememberChatGifs(listState, state.transfers),
                        LocalBubbleChanges provides rememberBubbleChanges(listState, bubbleResources.lift),
                    ) {
                        MessageList(
                            state.messageListParts(),
                            content,
                            listState,
                            bubbleResources,
                            contentPadding,
                            onEvent,
                            (if (pull != null) Modifier.pullAway(pull) else Modifier)
                                .keepsMessageAboveSheet(bubbleResources.lift, listState)
                                .slidesSelection(listState, content.items, state.selection?.isFull == true, onEvent),
                        )
                    }
                    // At alpha 0 until pulled: composed only while it shows, not under every read channel's end.
                    if (pull != null && pull.isPulled) {
                        NextChannelIndicator(
                            pull = pull,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(
                                        bottom = contentPadding.calculateBottomPadding() + MaterialTheme.spacing.small,
                                    ),
                        )
                    }
                    FloatingDatePill(
                        content.items,
                        listState,
                        floatingTop,
                        Modifier.align(Alignment.TopCenter),
                        onSearch,
                    )
                }
            }
        }
    }
}

/**
 * The entries of [content], newest first in a reverse layout, then the state of older pages above the oldest one.
 * Each entry animates to its new place and fades in and out on the motion scheme's springs; new ones at the chat's end
 * rise with those above them ([RisingRows]).
 */
@Suppress("LongParameterList") // What the list shows, its state and the sheet's padding, all from ChatScreen.
@Composable
private fun MessageList(
    parts: MessageListParts,
    content: ChatContent.Content,
    listState: LazyListState,
    bubbleResources: BubbleResources,
    contentPadding: PaddingValues,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val transfers = parts.transfers.collect()
    val playback = parts.playback
    val checks = rememberRowChecks(parts.selectedIds)
    val jumpState = bubbleResources.jump
    val changes = LocalBubbleChanges.current
    val motionScheme = MaterialTheme.motionScheme
    val spacing = MaterialTheme.spacing
    val showsNewerState = !content.reachedEnd || content.isLoadingNewer || content.newerError != null
    val leadingEntries = if (showsNewerState) 1 else 0
    val entryIndex = rememberEntryIndex(content.items, leadingEntries)
    val rising = rememberRisingRows(listState, changes)
    // Read in layout, not here: the floating pinned bar's height is part of the top (FloatingTopPadding).
    val listPadding =
        remember(contentPadding, spacing) { contentPadding.inset(horizontal = spacing.medium, bottom = spacing.small) }
    tracedDisposal("chat.messageList.dispose") {
        LazyColumn(
            modifier =
                modifier
                    .tracedMeasure(OpenChatTrace.MESSAGES_MEASURE)
                    .fillMaxSize()
                    .reportTouches(rememberListTouches(content.isPreview, listState, onEvent))
                    .then(rising.onList)
                    .then(if (changes != null) Modifier.holdPlace(changes, entryIndex) else Modifier)
                    .keepPlaceAtNewWidth(listState, entryIndex)
                    .anchorPlacement(jumpState, listState, listPadding, spacing.extraExtraLarge, content.loadId)
                    .hideUntilAnchored(content.anchor, content.items, jumpState)
                    .testTag(MESSAGE_LIST_TEST_TAG),
            state = listState,
            contentPadding = listPadding,
            reverseLayout = true,
        ) {
            if (showsNewerState) {
                pagesState(NEWER_KEY, content.isLoadingNewer, content.newerError, R.string.chat_newer_error, onEvent)
            }
            items(content.items, key = { it.key }, contentType = { it.contentType }) { item ->
                val top = item.topSpacing(spacing.small, spacing.extraSmall)
                // A box of its own: only it composes again as a bubble starts and ends changing, not the row.
                val glides = rising.glides(item.key)
                val rises = remember(rising, item.key) { Modifier.rises(rising, item.key) }
                Box(Modifier.entry(this, motionScheme, top, glides, rising.fadesIn(item.key)).then(rises)) {
                    ChatItemRow(item, transfers, playback, bubbleResources, onEvent, checks = checks)
                }
            }
            if (content.reachedStart) parts.secretTitle?.let { secretIntro(it) }
            if (content.isLoadingOlder || content.olderError != null) {
                pagesState(OLDER_KEY, content.isLoadingOlder, content.olderError, R.string.chat_older_error, onEvent)
            }
        }
    }
    KeepPlaceInNewItems(content.items, leadingEntries, listState)
    FollowListAnchor(content, listState, jumpState, leadingEntries)
    FollowNewestMessage(content.items, content.reachedEnd, listState, bubbleResources.lift::showsMenu, rising)
    KeepPlaceOnReactions(content.items, listState)
    ReportShownMessages(content.items, listState, bubbleResources, onEvent)
    ReportListPlace(content, listState, jumpState, leadingEntries, onEvent)
    ReportListDrags(listState, onEvent)
    ReportNearEnds(listState, jumpState, content.reachedEnd, onEvent)
}

/** Reports the messages on screen as seen and the sponsored ones as viewed, but not under a message's menu. */
@Composable
private fun ReportShownMessages(
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
    resources: BubbleResources,
    onEvent: (ChatEvent) -> Unit,
) {
    val underMenu = resources.lift::showsMenu
    ReportVisibleMessages(items, listState, resources.jump, underMenu, onEvent)
    ReportSponsoredViews(items, listState, underMenu, onEvent)
}

/** What a secret chat with [name] says at its start. */
private fun LazyListScope.secretIntro(name: UiText) =
    item(key = SECRET_INTRO_KEY, contentType = SECRET_INTRO) {
        SecretChatIntro(name, Modifier.entry(this, MaterialTheme.motionScheme, MaterialTheme.spacing.small))
    }

/**
 * The entry [key] with the state of older or newer pages ([PagesState]): loading, or [errorText] with a retry after
 * [error]. That of newer pages stays while newer messages are missing, with room below it for the centred jump button,
 * which then shows even at the list's end: as the list's padding, that room would move the messages as it comes and
 * goes.
 */
private fun LazyListScope.pagesState(
    key: String,
    isLoading: Boolean,
    error: DomainError?,
    @StringRes errorText: Int,
    onEvent: (ChatEvent) -> Unit,
) = item(key = key, contentType = PAGES_STATE) {
    val showsState = isLoading || error != null
    // The button's height and the room Scaffold leaves between it and the composer below.
    val jumpRoom = ButtonDefaults.MediumContainerHeight + MaterialTheme.spacing.large
    Box(
        Modifier
            .entry(this, MaterialTheme.motionScheme, top = if (showsState) MaterialTheme.spacing.small else 0.dp)
            .then(if (key == NEWER_KEY) Modifier.padding(bottom = jumpRoom) else Modifier),
    ) {
        if (showsState) PagesState(isLoading, error, errorText, onRetry = { onEvent(ChatEvent.Retry) })
    }
}

internal const val OLDER_KEY = "older"

/** The entry below the newest loaded message with the state of newer pages. */
internal const val NEWER_KEY = "newer"
private const val PAGES_STATE = "pages"
private const val SECRET_INTRO_KEY = "secretIntro"
private const val SECRET_INTRO = "secretIntro"

// The conversation scroll benchmark and the Baseline Profile generator (`:benchmark`, `Journeys.kt`) find the list by
// this tag, which `MainActivity` shows as a resource id.
internal const val MESSAGE_LIST_TEST_TAG = "message_list"

@PingogramPreviews
@PingogramVariantPreviews
@Composable
private fun ChatScreenPreview(
    @PreviewParameter(ChatPreviewStates::class) state: ChatUiState,
) {
    PingogramPreview { PreviewImages { ChatScreen(state = state, onEvent = {}, onBack = {}) } }
}
