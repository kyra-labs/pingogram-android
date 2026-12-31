package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.stateCrossfade
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.SendWait
import dev.kyralabs.pingogram.feature.chat.ui.VideoNoteEvent
import dev.kyralabs.pingogram.feature.chat.ui.VoiceEvent
import dev.kyralabs.pingogram.feature.chat.ui.ai.LocalAiEditor
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuArea
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.attach.rememberAttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotMenuButton
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotStartButton
import dev.kyralabs.pingogram.feature.chat.ui.bot.CommandSuggestions
import dev.kyralabs.pingogram.feature.chat.ui.bot.CommandSuggestionsArea
import dev.kyralabs.pingogram.feature.chat.ui.bot.CommandSuggestionsState
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboardEffects
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboardInput
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboardToggle
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyKeyboardPanel
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyUiState
import dev.kyralabs.pingogram.feature.chat.ui.bots.PanelPlace
import dev.kyralabs.pingogram.feature.chat.ui.bots.composerBotKeyboard
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotInput
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineResultsArea
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineResultsState
import dev.kyralabs.pingogram.feature.chat.ui.panel.EmojiPanel
import dev.kyralabs.pingogram.feature.chat.ui.panel.EmojiPanelEvent
import dev.kyralabs.pingogram.feature.chat.ui.panel.EmojiPanelUiState
import dev.kyralabs.pingogram.feature.chat.ui.panel.EmojiSuggestionsArea
import dev.kyralabs.pingogram.feature.chat.ui.panel.GifCaption
import dev.kyralabs.pingogram.feature.chat.ui.panel.PanelSuggestionsInput
import dev.kyralabs.pingogram.feature.chat.ui.panel.rememberGifCaptionChoice
import dev.kyralabs.pingogram.feature.chat.ui.sendas.SendAsButton
import dev.kyralabs.pingogram.feature.chat.ui.voice.HeldRecordingHints
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordButton
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordDrag
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordModeUiState
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordingBar
import dev.kyralabs.pingogram.feature.chat.ui.voice.VoiceRecordingUiState
import dev.kyralabs.pingogram.feature.chat.ui.voice.rememberRecordDrag
import kotlinx.collections.immutable.persistentListOf
import java.time.Instant

/**
 * The bottom of the conversation (`REQUIREMENTS.md` FR-C5, FR-C6, `docs/DESIGN_SYSTEM.md` §6): the [Composer] where
 * the user can write, with the strip of the message it replies to or edits in it ([ComposerBarRow]), which grows in
 * and out on the motion scheme's springs; a short centred label in `onSurfaceVariant` where they cannot; nothing in a
 * channel they only read. It floats over the messages with nothing behind it, above the keyboard and the system bars;
 * on wide windows the composer and the cards above it are no wider than a bubble can be (`sizes.bubbleMaxWidth`),
 * centred.
 *
 * [onSend] gets what to send once the user asked for it (the edit, while editing); [onFocusChanged] whether the text
 * field has the focus; [focus] asks the field for the focus when the user starts a reply or an edit. The strip shows
 * its message through [onShowBarMessage] and ends the reply or edit through [onCloseBar]; its "Replace", while editing
 * a message whose media can be replaced, goes to [onReplaceMedia]. The attach button, where the chat takes attachments
 * and the composer does not edit, opens the attach menu in the bar ([AttachMenuArea], [attachMenu]), whose choice goes
 * to [onAttachPick]; it and the panel below take each other's place. The microphone in the send button's place
 * records voice messages ([recording], the one in progress; what the user does goes to [onVoiceEvent]), or round video
 * messages once a tap switched it ([recordMode], `docs/adr/0032-round-video-messages.md`; switching and flipping the
 * camera go to [onVideoNoteEvent]). Where the user can choose who they send as, that sender's avatar comes first and
 * opens the send-as picker through [onSendAs]. The smiley at the start of the field opens the emoji and sticker panel
 * ([EmojiPanel], showing [panel]) in the keyboard's place ([PanelArea], [panelState]): its emoji go into the text at
 * the cursor, its stickers are sent through [onSendSticker], its GIFs through [onSendAnimation], and what it loads goes
 * to [onPanelEvent]. While the field holds one emoji alone, its stickers show above the composer
 * ([StickerSuggestionsArea], [EmojiPanelUiState.suggestions]); one tapped is sent in the emoji's place. A word typed
 * after a ":" shows its emoji there ([EmojiSuggestionsArea], [EmojiPanelUiState.emojiSuggestions]); one tapped takes
 * the word's place. In a public group or channel the user is not in, a filled "Join" button takes the composer's place
 * ([JoinButton], [onJoin]).
 *
 * Where the chat's bots offer commands or a menu ([bots]), their button comes before the attach button
 * ([BotMenuButton]); while a command is typed, the commands it starts show above
 * the composer ([CommandSuggestionsArea]); in an empty bot chat, or one a start link opened, "Start" takes the
 * composer's place ([BotStartButton]). While the field holds an inline query to an inline bot ([inline], "@gif cats"),
 * its results show there instead ([InlineResultsArea]), and the bot's placeholder after "@gif " in the field. A bot's
 * keyboard in effect ([BotInput.reply]) shows in the panel's place ([BotReplyKeyboardPanel], by its rules:
 * [BotKeyboardEffects]), with a toggle in the bar ([BotKeyboardToggle]) and its hint in the field; not while editing,
 * nor while an inline query shows its results, which win.
 */
@Suppress("LongMethod") // One branch per kind of composer, and the areas stacked above the field: one place to read.
@Composable
internal fun ChatBottomBar(
    composer: ComposerUiState,
    text: ComposerText,
    onSend: (SendOptions) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    now: () -> Instant = Instant::now,
    focus: ComposerFocusState = rememberComposerFocusState(),
    onShowBarMessage: (messageId: Long) -> Unit = {},
    onCloseBar: () -> Unit = {},
    onReplaceMedia: () -> Unit = {},
    onRemoveLinkPreview: () -> Unit = {},
    attachMenu: AttachMenuState = rememberAttachMenuState(),
    onAttachPick: (AttachOption) -> Unit = {},
    recording: VoiceRecordingUiState? = null,
    onVoiceEvent: (VoiceEvent) -> Unit = {},
    recordMode: RecordModeUiState = RecordModeUiState(),
    onVideoNoteEvent: (VideoNoteEvent) -> Unit = {},
    onSendAs: () -> Unit = {},
    panel: EmojiPanelUiState = EmojiPanelUiState(),
    onPanelEvent: (EmojiPanelEvent) -> Unit = {},
    onSendSticker: (Sticker) -> Unit = {},
    onSendAnimation: (Animation, captionAbove: Boolean) -> Unit = { _, _ -> },
    panelState: ComposerPanelState = rememberComposerPanelState(),
    onJoin: () -> Unit = {},
    onOpenChat: (chatId: Long) -> Unit = {},
    bots: BotInput = BotInput(),
    inline: InlineBotInput = InlineBotInput(),
    onPasteFiles: (uris: List<String>, isMedia: Boolean) -> Unit = { _, _ -> },
    onKeyboardFiles: (ChatEvent.KeyboardFiles) -> Unit = {},
) {
    val motionScheme = MaterialTheme.motionScheme
    val kindCrossfade = remember(motionScheme) { stateCrossfade<ComposerUiState>(motionScheme) }
    val opening = remember { OpeningBar() }
    SideEffect { if (composer != ComposerUiState.Hidden) opening.hasShownComposer = true }
    // Join, Start, Unavailable, the composer and nothing replace one another with a crossfade as the bar's height, and
    // so the messages' inset, changes on the default spatial spring; a change within one (a reply, an edit) does not.
    // The opening frame's nothing gives way at once, so a chat opens on its composer rather than on it growing in.
    AnimatedContent(
        targetState = composer,
        modifier = modifier,
        transitionSpec = {
            if (opening.hasShownComposer) {
                kindCrossfade()
            } else {
                ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
            }
        },
        contentAlignment = Alignment.BottomCenter,
        contentKey = { it::class },
        label = "ChatBottomBar",
    ) { shown ->
        if (shown == ComposerUiState.Hidden) {
            // Nothing in a channel the user only reads, or while the chat is not known: only the room the navigation
            // bar takes. A Scaffold pads its content by its bottom bar's height, not by the insets, so the newest
            // message stays above it.
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
        } else {
            // The composer floats over the messages (docs/DESIGN_SYSTEM.md §6): nothing behind it in any state, what
            // shows above the bar on a card of its own, an open panel on the surface.
            UnclippedArea {
                when (shown) {
                    is ComposerUiState.Unavailable -> {
                        UnavailableLabel(shown.reason)
                    }

                    is ComposerUiState.Join -> {
                        JoinButton(shown, onJoin)
                    }

                    is ComposerUiState.BotStart -> {
                        BotStartButton(shown, bots.onStart)
                    }

                    is ComposerUiState.MessageChannel -> {
                        MessageChannelButton(shown) { onOpenChat(shown.chatId) }
                    }

                    is ComposerUiState.Available -> {
                        val drag = rememberRecordDrag()
                        val suggestionsState = remember { CommandSuggestionsState() }
                        val inlineState = remember { InlineResultsState() }
                        ComposerPanelEffects(panelState, enabled = recording == null)
                        val emojiOpen = panelState.shows(PanelContent.Emoji)
                        if (emojiOpen) LaunchedEffect(Unit) { onPanelEvent(EmojiPanelEvent.Opened) }
                        // Not while editing: a button would send a new message; nor while an inline query shows its
                        // results.
                        val usable = shown.bar !is ComposerBar.Edit && inline.state == null
                        val notRecording = recording == null
                        val botKeyboard =
                            composerBotKeyboard(panelState, bots.reply, usable, notRecording) { attachMenu.isOpen }
                        Column(
                            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                        ) {
                            // As wide as a bubble can be, centred, so the field never stretches across a wide window.
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .wrapContentWidth()
                                    .widthIn(max = MaterialTheme.sizes.bubbleMaxWidth),
                            ) {
                                ComposerCard {
                                    Column {
                                        CommandSuggestionsArea(bots, suggestionsState, enabled = notRecording)
                                        InlineResultsArea(inline, inlineState, enabled = notRecording, now = now)
                                        PanelSuggestionsInput(
                                            text,
                                            panel,
                                            onPanelEvent,
                                            onSendSticker,
                                            stickersEnabled = notRecording && usable,
                                            emojiEnabled = notRecording,
                                        )
                                    }
                                }
                                Composer(
                                    shown,
                                    text,
                                    onSend,
                                    onFocusChanged,
                                    focus,
                                    attachMenu,
                                    VoiceInput(recording, onVoiceEvent, drag, recordMode, onVideoNoteEvent),
                                    panelState,
                                    now,
                                    onSendAs,
                                    bots,
                                    // The commands' keys first, then the inline results'; the two never show together.
                                    onFieldKey = { key ->
                                        suggestionsState.keysFor(bots)(key) || inlineState.keysFor(inline)(key)
                                    },
                                    fieldHint = inline.state?.takeIf { it.showsPlaceholder }?.placeholder,
                                    botKeyboard = botKeyboard,
                                    onPasteFiles = onPasteFiles,
                                    onKeyboardFiles = onKeyboardFiles,
                                    top = { barShape ->
                                        BarArea(shown.bar, onShowBarMessage, onCloseBar, onReplaceMedia)
                                        LinkStripArea(shown.linkPreview, onRemoveLinkPreview)
                                        AttachMenuArea(
                                            attachMenu,
                                            shown.attachOptions,
                                            onAttachPick,
                                            barShape,
                                        ) { uris ->
                                            onPasteFiles(uris.map(Uri::toString), true)
                                        }
                                    },
                                )
                            }
                            // A GIF from the panel takes the field's text as its caption, where the GIF tab's bar says.
                            val gifCaption = rememberGifCaptionChoice()
                            val gifCaptionBar = remember(gifCaption, text) { GifCaption(gifCaption) { !text.isEmpty } }
                            PanelPlace(panelState, botKeyboard, bots.onKeyboardPress) {
                                // Not while editing: a sticker would be a new message.
                                val stickers = shown.attachOptions.isNotEmpty()
                                val sends =
                                    PanelSends(
                                        onSendSticker,
                                        { onSendAnimation(it, gifCaption.above) },
                                        gifCaptionBar,
                                    )
                                tracedDisposal("chat.emojiPanel.dispose") {
                                    ComposerEmojiPanel(panelState, panel, text, onPanelEvent, sends, stickers)
                                }
                            }
                        }
                    }

                    ComposerUiState.Hidden -> {}
                }
            }
        }
    }
}

/** Whether a [ChatBottomBar] has shown a composer yet: until then, its first change is the opening frame's. */
private class OpeningBar {
    var hasShownComposer = false
}

/**
 * Why the user cannot write here ([reason]), centred in `onSurfaceVariant` on the composer's bar
 * ([ComposerBarSurface]), above the keyboard and system bars.
 */
@Composable
private fun UnavailableLabel(reason: UiText) {
    val spacing = MaterialTheme.spacing
    ComposerBarSurface(
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(BOTTOM_EDGES)).padding(spacing.small),
    ) {
        Text(
            text = reason.resolve(),
            modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * The composer (`docs/DESIGN_SYSTEM.md` §6 Composer): one floating bar ([ComposerBarWithTop]) with the strip of the
 * message it replies to or edits and the attach menu at its [top] and, in a row under them, everything else: the
 * send-as avatar ([SendAsButton]) where the user can choose who they send as ([onSendAs]), the emoji button
 * ([PanelButton]), the text field ([ComposerField], which grows to six lines and then scrolls), the bots' and the
 * attach button ([PillTrailingButtons]) and one round button: the microphone ([RecordButton]) while the field is empty
 * and, once there is something to send, send ([SendButton], a long press for its other ways to send), one morphing into
 * the other; while editing, a check ([SaveEditButton]) in its place, also for an emptied caption, and no attach button.
 * Formatting comes from the selection menu ([formattingItems]) and Ctrl shortcuts, a link from [LinkDialog], a time
 * from [ScheduleDialog]. Sending and saving confirm with a haptic (`HapticFeedbackType.Confirm`). [focus] moves the
 * focus to the text field. While it records, [RecordingBar] takes the place of all but the round button, and while a
 * finger holds that, where it can slide shows above the bar ([HeldRecordingHints]). The bot button
 * opens the bots' commands or menu ([bots]); [onFieldKey] sees the field's keys first, for the command suggestions.
 */
@Suppress("LongParameterList") // Its state and text, where sends and the focus go, the attach menu and the top.
@Composable
private fun Composer(
    composer: ComposerUiState.Available,
    text: ComposerText,
    onSend: (SendOptions) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    focus: ComposerFocusState,
    attachMenu: AttachMenuState,
    voice: VoiceInput,
    panel: ComposerPanelState,
    now: () -> Instant = Instant::now,
    onSendAs: () -> Unit = {},
    bots: BotInput = BotInput(),
    onFieldKey: (KeyEvent) -> Boolean = { false },
    fieldHint: String? = null,
    botKeyboard: BotKeyboardInput? = null,
    onPasteFiles: (uris: List<String>, isMedia: Boolean) -> Unit = { _, _ -> },
    onKeyboardFiles: (ChatEvent.KeyboardFiles) -> Unit = {},
    top: @Composable ColumnScope.(BarShape) -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val edit = composer.bar as? ComposerBar.Edit
    val currentEdit by rememberUpdatedState(edit)
    val send = { options: SendOptions ->
        if (!text.isBlank || currentEdit?.canBeEmpty == true) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onSend(options)
        }
    }
    var linking by remember { mutableStateOf<TextRange?>(null) }
    var scheduling by rememberSaveable { mutableStateOf(false) }
    // Read by the pill and the button only, so the first letter typed recomposes them and not this row.
    val canSend = remember(text) { derivedStateOf { !text.isBlank } }
    ComposerBarWithTop(
        top,
        above = { HeldRecordingHints(held = voice.recording?.isLocked == false, voice.drag) },
    ) {
        // The field with its buttons and the recording crossfade in place as one starts and ends.
        StateCrossfade(
            targetState = voice.recording,
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.BottomStart,
            contentKey = { it != null },
            label = "composerPill",
        ) { recording ->
            if (recording != null) {
                RecordingBar(recording, voice.onEvent, Modifier.fillMaxWidth(), voice.onVideoEvent)
            } else {
                ComposerPillRow(composer, onSendAs) {
                    ComposerPill(
                        composer = composer,
                        text = text,
                        onSend = { send(SendOptions()) },
                        onLink = { linking = it },
                        onFocusChanged = onFocusChanged,
                        attachMenu = attachMenu,
                        panel = panel,
                        focus = focus,
                        canSend = canSend,
                        bots = bots,
                        onFieldKey = onFieldKey,
                        hint = fieldHint,
                        botKeyboard = botKeyboard,
                        onPasteFiles = onPasteFiles,
                        onKeyboardFiles = onKeyboardFiles,
                    )
                }
            }
        }
        ComposerAction(edit, canSend, composer, send, onSchedule = { scheduling = true }, voice)
    }
    linking?.let { selection -> TextLinkDialog(text, selection, onDone = { linking = null }) }
    if (scheduling) {
        ComposerScheduleDialog(composer.canRepeat, now, onDismiss = { scheduling = false }) { options ->
            scheduling = false
            send(options)
        }
    }
}

/**
 * The round button at the bar's end: the check that saves an [edit] while there is something to save (also for an
 * emptied caption); else the send button while there is something to send ([canSend]), whose menu schedules where
 * the [composer] allows it ([onSchedule]) and suggests a post where it may, and the microphone ([RecordButton])
 * while there is not. While a voice message records, the record button stays, also when an edit starts meanwhile.
 * Send and the microphone share one slot ([SendOrRecord]), so the field beside it keeps its width as they morph.
 */
@Suppress("LongParameterList") // What to save or send and how, and the voice recording.
@Composable
private fun RowScope.ComposerAction(
    edit: ComposerBar.Edit?,
    canSend: State<Boolean>,
    composer: ComposerUiState.Available,
    send: (SendOptions) -> Unit,
    onSchedule: () -> Unit,
    voice: VoiceInput,
) {
    val recording = voice.recording
    val record: @Composable () -> Unit = {
        RecordButton(recording, voice.drag, voice.onEvent, mode = voice.mode, onVideoEvent = voice.onVideoEvent)
    }
    if (edit != null) {
        // An edit started while a recording goes on hands-free waits until the recording is sent or deleted.
        Appearing(visible = recording == null && (canSend.value || edit.canBeEmpty)) {
            SaveEditButton(onSave = { send(SendOptions()) })
        }
        Appearing(visible = recording != null) { record() }
    } else {
        // A slow mode's wait takes the slot; voice or send comes back on the same spring when it ends.
        val wait = voice.mode.wait.takeIf { recording == null }
        val shown = remember { arrayOfNulls<SendWait>(1) }.also { if (wait != null) it[0] = wait }
        val action = DpSize(MaterialTheme.sizes.composerAction, MaterialTheme.sizes.composerAction)
        SendOrRecord(
            showSend = wait != null,
            send = {
                // A written text can still be scheduled, as from the send button's menu.
                val schedule = onSchedule.takeIf { canSend.value && composer.canSchedule }
                shown[0]?.let { SendWaitButton(it, { voice.onEvent(VoiceEvent.ExplainWait) }, action, schedule) }
            },
            hasBackdrop = false,
        ) {
            SendOrRecord(
                showSend = canSend.value && recording == null,
                send = {
                    SendButton(
                        canSchedule = composer.canSchedule,
                        onSend = { send(SendOptions()) },
                        onSendSound = { send(SendOptions(silent = it)) },
                        onSchedule = onSchedule,
                        onSuggestPost = { send(SendOptions(suggestAsPost = true)) }.takeIf { composer.canSuggestPost },
                        size = action,
                    )
                },
                record = record,
            )
        }
    }
}

/**
 * The bar's text field ([ComposerField]) between its buttons: the emoji button before it ([PanelButton]); after it a
 * bot's keyboard toggle, the bot button where the chat's bots offer commands or a menu ([BotInput.onMenu]), and the
 * attach button where the chat takes attachments ([PillTrailingButtons], owner decision 2026-12-04). With snippets
 * saved, the field's menu offers "Insert snippet" ([BotInput.onOpenSnippets]).
 */
@Suppress("LongParameterList") // The field's state, where its text and focus go, and its buttons.
@Composable
private fun RowScope.ComposerPill(
    composer: ComposerUiState.Available,
    text: ComposerText,
    onSend: () -> Unit,
    onLink: (TextRange) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    attachMenu: AttachMenuState,
    panel: ComposerPanelState,
    focus: ComposerFocusState,
    canSend: State<Boolean>,
    bots: BotInput = BotInput(),
    onFieldKey: (KeyEvent) -> Boolean = { false },
    hint: String? = null,
    botKeyboard: BotKeyboardInput? = null,
    onPasteFiles: (uris: List<String>, isMedia: Boolean) -> Unit = { _, _ -> },
    onKeyboardFiles: (ChatEvent.KeyboardFiles) -> Unit = {},
) {
    val focusRequester = rememberFocusRequester(focus)
    val keyboardToggle: (@Composable () -> Unit)? =
        botKeyboard?.keyboard?.let {
            { BotKeyboardToggle(panel, it, botKeyboard.state, focusRequester, onOpen = { attachMenu.close() }) }
        }
    PanelButton(panel, focusRequester, onOpen = { attachMenu.close() })
    ComposerField(
        text = text,
        onSend = onSend,
        onLink = onLink,
        onFocusChanged = { focused ->
            focus.onFocusChanged(focused)
            onFocusChanged(focused)
        },
        modifier =
            Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .opensKeyboardOnTap(focus)
                .composerContentReceiver(
                    enabled = composer.attachOptions.isNotEmpty() && composer.bar !is ComposerBar.Edit,
                    onReceiveFiles = onPasteFiles,
                    onKeyboardFiles = onKeyboardFiles,
                ),
        placeholder = botKeyboard?.placeholder.orEmpty().ifBlank { stringResource(R.string.composer_placeholder) },
        inBar = true,
        onKeyEvent = onFieldKey,
        hint = hint,
        showKeyboardOnFocus = focus.opensKeyboard,
        // The AI editor rewrites the message being written, never a caption or a comment.
        onAiEdit = LocalAiEditor.current?.let { open -> { open(text.content) } },
        onSnippets = bots.onOpenSnippets.takeIf { composer.hasSnippets },
    )
    // An open menu keeps its button, which closes it, also once there is text.
    PillTrailingButtons(composer, { !canSend.value || attachMenu.isOpen }, bots.onMenu, keyboardToggle) {
        AttachButton(attachMenu, panel)
    }
}

/**
 * What the composer does with the chat's bots: the commands and snippets [suggestions] for the "/" being typed (null
 * while none), sending a command ([onSendCommand]) or putting it into the field ([onInsertCommand]), putting a snippet
 * in place of its "/" word ([onInsertSnippet]), the bot button ([onMenu]) and
 * "Start" ([onStart]); the bot's keyboard in effect and the field's hint ([reply]), whose buttons go to
 * [onKeyboardPress].
 */
@Immutable
internal class BotInput(
    val suggestions: CommandSuggestions? = null,
    val onSendCommand: (String) -> Unit = {},
    val onInsertCommand: (String) -> Unit = {},
    val onInsertSnippet: (id: Long) -> Unit = {},
    val onOpenSnippets: () -> Unit = {},
    val onMenu: () -> Unit = {},
    val onStart: () -> Unit = {},
    val reply: BotReplyUiState = BotReplyUiState(),
    val onKeyboardPress: (BotButtonPosition) -> Unit = {},
)

/**
 * The voice or video recording in progress ([recording], null while none), where what the user does with it goes, and
 * where the finger holding the record button is ([drag]), which the button and the recording bar share; what the
 * button records ([mode]), and where switching it and flipping the camera go ([onVideoEvent]).
 */
private data class VoiceInput(
    val recording: VoiceRecordingUiState?,
    val onEvent: (VoiceEvent) -> Unit,
    val drag: RecordDrag,
    val mode: RecordModeUiState,
    val onVideoEvent: (VideoNoteEvent) -> Unit,
)

/**
 * Shows [content] while [visible]: it grows in from nothing on the motion scheme's fast spatial spring, and fades in on
 * its effects spring; the text field beside it makes room.
 */
@Composable
internal fun RowScope.Appearing(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter =
            expandHorizontally(motionScheme.fastSpatialSpec()) +
                scaleIn(motionScheme.fastSpatialSpec()) +
                fadeIn(motionScheme.fastEffectsSpec()),
        exit =
            shrinkHorizontally(motionScheme.fastSpatialSpec()) +
                scaleOut(motionScheme.fastSpatialSpec()) +
                fadeOut(motionScheme.fastEffectsSpec()),
    ) { content() }
}

/** The edges the bottom bar keeps clear of: the keyboard and the navigation bar below, cutouts at the sides. */
internal val BOTTOM_EDGES = WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom

@PingogramPreviews
@Composable
private fun ComposerEmptyPreview() {
    PingogramPreview {
        ChatBottomBar(ComposerUiState.Available(canSchedule = true), remember { ComposerText() }, {}, {})
    }
}

@PingogramPreviews
@Composable
private fun ComposerFormattedPreview() {
    PingogramPreview {
        ChatBottomBar(ComposerUiState.Available(canSchedule = true), remember { ComposerText(PREVIEW_TEXT) }, {}, {})
    }
}

@PingogramPreviews
@Composable
private fun ComposerUnavailablePreview() {
    PingogramPreview {
        ChatBottomBar(
            ComposerUiState.Unavailable(UiText.resource(R.string.composer_restricted)),
            ComposerText(),
            {},
            {},
        )
    }
}

private val PREVIEW_TEXT =
    FormattedText(
        "Bold, italic and a link",
        persistentListOf(
            TextEntity(0, 4, TextEntityType.Bold),
            TextEntity(6, 6, TextEntityType.Italic),
            TextEntity(19, 4, TextEntityType.TextUrl("https://example.org")),
        ),
    )
