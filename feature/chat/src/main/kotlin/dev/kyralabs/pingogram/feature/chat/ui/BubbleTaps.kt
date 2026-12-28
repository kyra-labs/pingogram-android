package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.ui.trace.MessageMenuTrace
import dev.kyralabs.pingogram.feature.chat.ui.effect.EffectEmoji
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * A bubble's taps where nothing inside takes them (links, media, quotes and badges keep theirs): a tap opens the
 * message's actions where its row is ([opener]), at once or, where a double tap does something ([onDoubleTap]), after
 * no second one came within the double-tap timeout, nor a press or a scroll anywhere else on the page
 * ([ActionsOpener.touches]). The bubble shows the press meanwhile ([BubblePress]). A mouse's click opens nothing: its
 * secondary button does. Presses held for the long-press timeout are the row's, and selection mode takes the row's
 * taps before the bubble sees them. No [opener] (the copy the menu lifts), no taps.
 *
 * A tap on a big emoji asks for its effect where it can play ([effect]), and opens the actions only without one: where
 * TDLib says so within half a second ([ANSWER_LIMIT]) of the double-tap timeout, with nothing touched since. Later the
 * user has moved on, and a menu would open by itself.
 */
internal fun Modifier.bubbleTaps(
    opener: ActionsOpener?,
    onDoubleTap: (() -> Unit)?,
    effect: EffectEmoji? = null,
): Modifier = if (opener == null) this else this then BubbleTapsElement(opener, onDoubleTap, effect)

private data class BubbleTapsElement(
    private val opener: ActionsOpener,
    private val onDoubleTap: (() -> Unit)?,
    private val effect: EffectEmoji?,
) : ModifierNodeElement<BubbleTapsNode>() {
    override fun create() = BubbleTapsNode(opener, onDoubleTap, effect)

    override fun update(node: BubbleTapsNode) {
        node.opener = opener
        node.onDoubleTap = onDoubleTap
        node.effect = effect
    }
}

private class BubbleTapsNode(
    var opener: ActionsOpener,
    var onDoubleTap: (() -> Unit)?,
    var effect: EffectEmoji?,
) : DelegatingNode() {
    init {
        delegate(SuspendingPointerInputModifierNode { awaitEachGesture { awaitTaps() } })
    }

    override fun onDetach() = opener.press.clear()

    private suspend fun AwaitPointerEventScope.awaitTaps() {
        val down = awaitFirstDown()
        val touch = down.type != PointerType.Mouse
        if (!awaitShownTap(down, touch)) return
        val tapped = opener
        val open = { if (touch) open(tapped, down.position) }
        val playing = effect?.takeIf { it.takesTaps }
        if (touch && playing == null) MessageMenuTrace.begin()
        when {
            playing != null -> {
                awaitEffectTaps(playing, open)
            }

            onDoubleTap == null -> {
                open()
            }

            else -> {
                when (if (touch) awaitPreparedTap(tapped) else awaitQuickTap()) {
                    QuickTap.None -> open()
                    QuickTap.Tap -> onDoubleTap?.invoke()
                    QuickTap.Other -> Unit
                }
            }
        }
    }

    /** Opens [tapped]'s actions for a tap at [place], unless this node shows another message by now, or none. */
    private fun open(
        tapped: ActionsOpener,
        place: Offset,
    ) {
        val showsIt = isAttached && opener.messageId == tapped.messageId
        if (showsIt) tapped.tap(rowPressedAt(place)) else tapped.forget()
    }

    /** Whether the press that began with [down] is a tap; the bubble shows it where it is a [touch]. */
    private suspend fun AwaitPointerEventScope.awaitShownTap(
        down: PointerInputChange,
        touch: Boolean,
    ): Boolean {
        val press = opener.press.takeIf { touch }
        press?.down(coroutineScope)
        var tapped = false
        try {
            tapped = awaitTapUp(down)
        } finally {
            if (isAttached) press?.up(coroutineScope, tapped, waits = onDoubleTap != null || effect?.takesTaps == true)
        }
        return tapped
    }

    /**
     * The first tap on a big emoji, just released, and the quick ones after it, each asking for an effect at once
     * ([playing]). Only where they turn out to have none are two in a row a double tap, and does one alone [open] the
     * actions. A tap with no room for its effect does nothing at all.
     */
    private suspend fun AwaitPointerEventScope.awaitEffectTaps(
        playing: EffectEmoji,
        open: () -> Unit,
    ) {
        var previous = playing.tap()
        var next = awaitQuickTap()
        while (next == QuickTap.Tap) {
            val tap = playing.tap()
            val first = previous
            previous = tap
            if (first != null && tap != null) {
                // As it is now, for this message, however late the answers come.
                val doubleTap = onDoubleTap
                playing.effects.ifNone(first, tap) { doubleTap?.invoke() }
                previous = null
            }
            next = awaitQuickTap()
        }
        if (next == QuickTap.None) previous?.let { openWithout(it, open) }
    }

    /**
     * Opens the actions ([open]) once TDLib answered that [effect]'s emoji has none, within [ANSWER_LIMIT] and before
     * anything else is touched. It waits only as long as this node is in the list.
     */
    private fun openWithout(
        effect: Deferred<Boolean>,
        open: () -> Unit,
    ) {
        val touches = opener.touches
        coroutineScope.launch {
            val hasNone = withTimeoutOrNull(ANSWER_LIMIT) { !effect.await() } == true
            if (hasNone && opener.touches == touches) open()
        }
    }

    /**
     * What follows a tap that opens [tapped]'s actions if nothing does ([awaitQuickTap]). What they show is asked for
     * meanwhile, and dropped where something else follows or this bubble leaves the list.
     */
    private suspend fun AwaitPointerEventScope.awaitPreparedTap(tapped: ActionsOpener): QuickTap {
        var next = QuickTap.Other
        tapped.prepare()
        try {
            next = awaitQuickTap()
        } finally {
            if (next != QuickTap.None) {
                MessageMenuTrace.end()
                tapped.forget()
            }
        }
        return next
    }

    /** What follows a tap within the double-tap timeout, on this bubble or anywhere else on the page. */
    private suspend fun AwaitPointerEventScope.awaitQuickTap(): QuickTap {
        val touches = opener.touches
        val down =
            withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown(requireUnconsumed = false) }
        // The page counted the press on this bubble too.
        val here = if (down == null) 0 else 1
        return when {
            opener.touches > touches + here -> QuickTap.Other
            down == null -> QuickTap.None
            !down.isConsumed && awaitTapUp(down) -> QuickTap.Tap
            else -> QuickTap.Other
        }
    }
}

/** What followed a tap within the double-tap timeout. */
private enum class QuickTap {
    /** Nothing: the tap stood alone. */
    None,

    /** A second tap. */
    Tap,

    /** A press that something else took, or that was held or moved, or a press or a scroll elsewhere on the page. */
    Other,
}

/** How long after the double-tap timeout TDLib's answer that a tapped emoji has no effect still opens the actions. */
private val ANSWER_LIMIT = 500.milliseconds

/**
 * Whether the press that began with [down] is released within the long-press timeout and the touch slop, alone and not
 * taken by anything else before [pass]; consumes the release.
 */
internal suspend fun AwaitPointerEventScope.awaitTapUp(
    down: PointerInputChange,
    pass: PointerEventPass = PointerEventPass.Main,
): Boolean {
    val tapped =
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var tap: Boolean? = null
            while (tap == null) {
                val event = awaitPointerEvent(pass)
                val change = event.changes.singleOrNull()?.takeIf { it.id == down.id && !it.isConsumed }
                tap =
                    when {
                        change == null -> false
                        change.movedFrom(down.position, viewConfiguration.touchSlop) -> false
                        !change.pressed -> true.also { change.consume() }
                        else -> null
                    }
            }
            tap
        }
    return tapped == true
}

/**
 * What a double tap on [bubble] does, as Settings → Chats → Double-tap to react says for its side (FR-X15): React adds
 * the quick reaction ([LocalDoubleTapReaction]) to its message, or takes it back where the user already reacted with
 * it, as tapping its badge does (a toggle haptic, the badge's crossfade in [toggles], [ChatEvent.ToggleReaction]);
 * Reply replies to it from the composer ([ChatEvent.Reply], a `Confirm` haptic). Null where a double tap does nothing:
 * Nothing, React before TDLib announced the quick reaction, or a message not on Telegram yet (sending or failed).
 * Telegram refuses a reaction the chat does not allow, which shows as the reactions' usual error.
 */
@Composable
internal fun rememberDoubleTapReaction(
    bubble: ChatItem.Bubble,
    toggles: ReactionToggleState,
    onEvent: (ChatEvent) -> Unit,
): (() -> Unit)? {
    val sent = bubble.status != OutgoingStatus.Pending && bubble.status != OutgoingStatus.Failed
    val doubleTap = LocalDoubleTapReaction.current
    val haptics = LocalHapticFeedback.current
    return when (doubleTap.on(bubble.isOutgoing).takeIf { sent }) {
        DoubleTapAction.React -> {
            doubleTap.reaction?.let { rememberReactionToggle(bubble, it, toggles, onEvent) }
        }

        DoubleTapAction.Reply -> {
            remember(bubble.id, onEvent, haptics) {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onEvent(ChatEvent.Reply(bubble.id))
                }
            }
        }

        DoubleTapAction.Nothing, null -> {
            null
        }
    }
}

/** Adding [label] to [bubble]'s message, or taking it back, with its haptic and the badge's crossfade. */
@Composable
private fun rememberReactionToggle(
    bubble: ChatItem.Bubble,
    label: ReactionLabel,
    toggles: ReactionToggleState,
    onEvent: (ChatEvent) -> Unit,
): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val messageId = bubble.reactionsMessageId
    val chip = bubble.reactions.firstOrNull { it.label == label }
    return remember(messageId, label, chip, toggles, onEvent, haptics) {
        {
            val chosen = chip?.isChosen == true
            haptics.performHapticFeedback(if (chosen) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            if (chip != null) toggles.toggle(messageId, chip)
            onEvent(ChatEvent.ToggleReaction(messageId, label))
        }
    }
}
