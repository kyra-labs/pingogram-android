package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.feature.chat.ui.effect.EffectEmoji

/**
 * A bubble's taps where nothing inside takes them (links, media, quotes and badges keep theirs): a tap shows or hides
 * its time where [toggleTime] ([ChatEvent.ToggleTime]), and a second tap within the double-tap timeout calls
 * [onDoubleTap] where there is one. The first tap acts at once, never waiting to see whether a second follows; a
 * double tap then toggles the time back, so it leaves the time as it was and only reacts. Presses held for the
 * long-press timeout are no taps (the row's long press opens the actions), and selection mode takes the row's taps
 * before the bubble sees them. Every tap on a big emoji asks for its effect too, where it can play ([effect],
 * [awaitEffectTaps]).
 */
internal fun Modifier.bubbleTaps(
    messageId: Long,
    toggleTime: Boolean,
    onDoubleTap: (() -> Unit)?,
    effect: EffectEmoji? = null,
    onEvent: (ChatEvent) -> Unit,
): Modifier {
    if (!toggleTime && onDoubleTap == null && effect == null) return this
    return pointerInput(messageId, toggleTime, onDoubleTap, effect, onEvent) {
        val toggle = { if (toggleTime) onEvent(ChatEvent.ToggleTime(messageId)) }
        awaitEachGesture {
            awaitTap() ?: return@awaitEachGesture
            if (effect?.takesTaps == true) {
                awaitEffectTaps(effect, toggle, onDoubleTap)
                return@awaitEachGesture
            }
            toggle()
            if (onDoubleTap == null) return@awaitEachGesture
            awaitQuickTap() ?: return@awaitEachGesture
            toggle()
            onDoubleTap()
        }
    }
}

/**
 * The first tap on a big emoji, just released, and the quick ones after it, each asking for an [effect] at once. The
 * first shows or hides the time ([toggle]). Two in a row are a double tap only where neither turns out to have an
 * effect. A tap with no room for its effect does nothing at all.
 */
private suspend fun AwaitPointerEventScope.awaitEffectTaps(
    effect: EffectEmoji,
    toggle: () -> Unit,
    onDoubleTap: (() -> Unit)?,
) {
    var previous = effect.tap()
    var toggled = previous != null
    if (toggled) toggle()
    while (awaitQuickTap() != null) {
        val tap = effect.tap()
        val first = previous
        if (first == null || tap == null) {
            previous = tap
            continue
        }
        val togglesBack = toggled
        effect.effects.ifNeither(first, tap) {
            if (togglesBack) toggle()
            onDoubleTap?.invoke()
        }
        previous = null
        toggled = false
    }
}

/** A tap that starts within the double-tap timeout of the last one; its release consumed. */
private suspend fun AwaitPointerEventScope.awaitQuickTap(): PointerInputChange? {
    withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() } ?: return null
    return withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
        ?.also { it.consume() }
}

/** A press released within the long-press timeout and not taken by anything else; its release consumed. */
private suspend fun AwaitPointerEventScope.awaitTap(): PointerInputChange? {
    awaitFirstDown()
    return withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
        ?.also { it.consume() }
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
