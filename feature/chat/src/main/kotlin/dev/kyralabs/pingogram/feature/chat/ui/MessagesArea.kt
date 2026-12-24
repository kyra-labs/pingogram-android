package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import dev.kyralabs.pingogram.core.ui.component.VoiceChatBarSlot
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaViewport
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.drop.ChatDropZone
import dev.kyralabs.pingogram.feature.chat.ui.drop.chatDropTarget
import dev.kyralabs.pingogram.feature.chat.ui.drop.rememberChatDropState
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectLayer
import dev.kyralabs.pingogram.feature.chat.ui.effect.LocalEmojiEffects
import dev.kyralabs.pingogram.feature.chat.ui.effect.rememberEmojiEffects
import dev.kyralabs.pingogram.feature.chat.ui.keyword.ConversationCards
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.translation.TranslateBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackEvent
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackSlot
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackUi

/**
 * The messages, between the bars and the composer. A photo, video or GIF going to or from the media viewer ends within
 * them, below the [topBars] and above the composer; files dragged from another app drop on all of them, where the chat
 * takes attachments (board 35a). The conversation's [topBars] (its action bar, the voice chat, pinned messages,
 * translate, scheduled messages and welcome pack bars) float over their top in one stack, as the composer's bars over
 * their bottom (`docs/DESIGN_SYSTEM.md` §6): the messages run under them, and the list's top padding grows by the
 * stack's height. The effects of big emoji play between the messages and the bars ([EmojiEffectLayer]).
 */
@Suppress("LongParameterList") // The state and the list's parts, the overlay drawn above them and the top bars.
@Composable
internal fun ColumnScope.MessagesArea(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    listState: LazyListState,
    bubbleResources: BubbleResources,
    contentPadding: PaddingValues,
    nextChannel: NextChannel?,
    onSearch: (() -> Unit)?,
    overlay: @Composable () -> Unit,
    topBars: @Composable ColumnScope.() -> Unit,
) {
    val drop = rememberChatDropState()
    // The top bars' height with their insets, 0 while none shows: read in layout, by the list and the date pill.
    val topBarsHeight = remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val typingPadding = contentPadding.withTypingRoom(state.typing).withJumpRoom(state.content)
    val bodyPadding = remember(typingPadding, density) { FloatingTopPadding(typingPadding, topBarsHeight, density) }
    // The media's way to and from the viewer ends under the top bars, not over them.
    val viewportPadding = remember(contentPadding, density) { contentPadding.belowFloating(topBarsHeight, density) }
    val takesFiles = (state.composer as? ComposerUiState.Available)?.attachOptions?.isNotEmpty() == true
    Box(
        Modifier
            .weight(1f)
            .sharedMediaViewport(viewportPadding)
            .chatDropTarget(takesFiles, drop) { uris, isMedia ->
                onEvent(if (isMedia) ChatEvent.AttachMedia(uris) else ChatEvent.AttachFiles(uris))
            },
    ) {
        val effects = rememberEmojiEffects(selecting = state.selection != null)
        CompositionLocalProvider(LocalEmojiEffects provides effects) {
            ChatBody(state, onEvent, listState, bubbleResources, bodyPadding, nextChannel, topBarsHeight, onSearch)
        }
        effects?.let { EmojiEffectLayer(it, viewportPadding) }
        MessagesBottom(state.typing, contentPadding)
        Column(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topBarsHeight.intValue = it.height }
                    .testTag(TOP_BARS_TEST_TAG),
            content = topBars,
        )
        overlay()
        ChatDropZone(
            drop,
            state.header
                ?.title
                ?.resolve()
                .orEmpty(),
        )
    }
}

/**
 * The bars [MessagesArea] floats over the top of the messages: what TDLib suggests about a chat someone new started
 * and a keyword alert's matches, the chat's voice chat (joined on feature:calls' screen, ADR 0023), pinned messages,
 * translate, scheduled messages and the welcome pack.
 */
@Composable
internal fun ColumnScope.ConversationTopBars(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    contentPadding: PaddingValues,
    onOpenScheduledMessages: (() -> Unit)? = null,
    welcome: WelcomePackUi? = null,
    onWelcomeEvent: (WelcomePackEvent) -> Unit = {},
) {
    tracedDisposal("chat.bars.dispose") {
        ConversationCards(contentPadding)
        state.header?.let { VoiceChatBarSlot(it.chatId, contentPadding) }
        PinnedBarSlot(state.pinnedBar, onEvent, contentPadding)
        TranslateBarSlot(state.translateBar, onEvent, contentPadding)
        ScheduledBarSlot(state.scheduledBar, onOpenScheduledMessages, contentPadding)
        WelcomePackSlot(welcome, onWelcomeEvent, contentPadding)
    }
}

/** The floating stack of the conversation's top bars, for tests. */
internal const val TOP_BARS_TEST_TAG = "top_bars"

/**
 * [this] with room below the newest loaded entry for the centred jump button while the history does not reach the
 * newest message ([content]), when the button shows even at the list's end: the row saying newer messages load, or
 * could not, then sits above the button instead of under it.
 */
@Composable
private fun PaddingValues.withJumpRoom(content: ChatContent): PaddingValues {
    if ((content as? ChatContent.Content)?.reachedEnd != false) return this
    val direction = LocalLayoutDirection.current
    // The button's height and the room Scaffold leaves between it and the composer below.
    val room = ButtonDefaults.MediumContainerHeight + MaterialTheme.spacing.large
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding(),
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + room,
    )
}
