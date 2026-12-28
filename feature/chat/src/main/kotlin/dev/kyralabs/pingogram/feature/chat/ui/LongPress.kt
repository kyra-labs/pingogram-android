package dev.kyralabs.pingogram.feature.chat.ui

import android.content.res.Resources
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding

/**
 * Calls [onLongPress] once the pointer has stayed down, without moving beyond the touch slop, for the long-press
 * timeout, with where this element is in the window (unclipped, so a row half under the top bar keeps its full height)
 * and where it was pressed, and then consumes the rest of the gesture. It watches the pointer before the content does
 * (the initial pass), so it works over buttons, media and links, which then see the release consumed and take no tap; a
 * scroll or a swipe that starts first cancels it. A press that stops the list's fling only stops it, as in Telegram's
 * apps: the list's scrolling consumes such a press before its items see it, and it starts nothing here. A mouse's
 * secondary button (a right click) calls [onSecondaryClick] at once, the same way, and the content sees none of it
 * (`docs/DESIGN_SYSTEM.md` §9 "Keyboard & mouse"). A [Modifier.Node], so the element's place is read only when a long
 * press or a right click needs it, never while the list scrolls.
 *
 * Where there is [onDragOut], a finger that moves beyond the touch slop after the long press calls it once, to drag
 * the element's files into another app (`docs/DESIGN_SYSTEM.md` §6 "Drag and drop"). Where there is [onPressedPart], a
 * long press or a right click that lands on a part of the element with actions of its own ([partUnder]: a link of its
 * text, a bot's button) goes to it instead, with nothing dragged out.
 */
internal fun Modifier.onLongPress(
    onLongPress: (PressedRow) -> Unit,
    onSecondaryClick: (PressedRow) -> Unit = onLongPress,
    onDragOut: (() -> Boolean)? = null,
    onPressedPart: ((PressedPart) -> Unit)? = null,
): Modifier = this then LongPressElement(onLongPress, onSecondaryClick, onDragOut, onPressedPart)

private class LongPressElement(
    private val onLongPress: (PressedRow) -> Unit,
    private val onSecondaryClick: (PressedRow) -> Unit,
    private val onDragOut: (() -> Boolean)?,
    private val onPressedPart: ((PressedPart) -> Unit)?,
) : ModifierNodeElement<LongPressNode>() {
    override fun create() = LongPressNode(onLongPress, onSecondaryClick, onDragOut, onPressedPart)

    override fun update(node: LongPressNode) {
        node.onLongPress = onLongPress
        node.onSecondaryClick = onSecondaryClick
        node.onDragOut = onDragOut
        node.onPressedPart = onPressedPart
    }

    override fun equals(other: Any?): Boolean =
        other is LongPressElement &&
            other.onLongPress === onLongPress &&
            other.onSecondaryClick === onSecondaryClick &&
            other.onDragOut === onDragOut &&
            other.onPressedPart === onPressedPart

    override fun hashCode(): Int =
        ((31 * onLongPress.hashCode() + onSecondaryClick.hashCode()) * 31 + onDragOut.hashCode()) * 31 +
            onPressedPart.hashCode()
}

private class LongPressNode(
    var onLongPress: (PressedRow) -> Unit,
    var onSecondaryClick: (PressedRow) -> Unit,
    var onDragOut: (() -> Boolean)?,
    var onPressedPart: ((PressedPart) -> Unit)?,
) : DelegatingNode(),
    TraversableNode {
    override val traverseKey: Any get() = LongPressKey

    /** The code block the finger holds. */
    private var held: PressedPart.Code? = null

    init {
        delegate(SuspendingPointerInputModifierNode { awaitEachGesture { awaitPress() } })
        delegate(SuspendingPointerInputModifierNode { awaitEachGesture { awaitBubbleTap(row = this@LongPressNode) } })
    }

    private suspend fun AwaitPointerEventScope.awaitPress() {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // As the finger goes down, while its place is sure.
        val slidingList = slidingList()?.takeIf { isBesideMessage(inWindow(down.position)) }
        when {
            // The list consumed it: it stops the list's fling, and does nothing else.
            down.isConsumed -> {
                return
            }

            currentEvent.buttons.isSecondaryPressed -> {
                down.consume()
                // Text is selected, and a code block copied, by holding them: a right click there is the message's.
                val part = partAt(down.position)?.takeIf { it is PressedPart.Link || it == PressedPart.Inert }
                if (part != null) press(part) else onSecondaryClick(pressedRow(down.position))
                consumeUntilUp()
            }

            awaitLongPress(down) -> {
                if (slidingList != null) {
                    slidingList.start(inWindow(down.position))
                    consumeUntilUp()
                } else {
                    hold(down.position)
                }
            }

            // Moved before it was held: a mouse selects as it goes, where a finger scrolls.
            down.type == PointerType.Mouse && currentEvent.buttons.isPrimaryPressed -> {
                val text = textUnder(inWindow(down.position))
                if (text != null && onPressedPart != null) extendUntilUp(text, from = down.position, slop = 0f)
            }
        }
    }

    /** A long press at [position] beside no message, until it is up: a part's with actions of its own, or the row's. */
    private suspend fun AwaitPointerEventScope.hold(position: Offset) {
        val part = partAt(position)
        if (part != null) press(part) else onLongPress(pressedRow(position))
        if (part is PressedPart.Text) {
            extendUntilUp(part, from = position, slop = viewConfiguration.touchSlop)
        } else {
            consumeUntilUp(dragFrom = position, onDrag = onDragOut.takeIf { part == null })
        }
        release(part)
    }

    private fun inWindow(position: Offset): Offset = requireLayoutCoordinates().localToWindow(position)

    override fun onDetach() = release(held)

    /** The part with actions of its own at [position], which gets the press ([onPressedPart]) instead of the row. */
    private fun partAt(position: Offset): PressedPart? = onPressedPart?.let { partUnder(inWindow(position)) }

    /** Gives [part] the press; a code block shows itself held until [release]. */
    private fun press(part: PressedPart) {
        onPressedPart?.invoke(part)
        held = part as? PressedPart.Code
        held?.setHeld(true)
    }

    /**
     * Selects from [text] to where the pointer is once it is beyond [slop] from [from], until it is up; nothing else
     * gets its moves.
     */
    private suspend fun AwaitPointerEventScope.extendUntilUp(
        text: PressedPart.Text,
        from: Offset,
        slop: Float,
    ) {
        var extends = false
        var event = currentEvent
        while (event.changes.any { it.pressed }) {
            event.changes.forEach { it.consume() }
            val change = event.changes.first()
            extends = extends || change.movedFrom(from, slop)
            if (extends && isAttached) {
                val at = inWindow(change.position)
                reach(text, at)?.let { onPressedPart?.invoke(it) }
            }
            event = awaitPointerEvent(PointerEventPass.Initial)
        }
        event.changes.forEach { it.consume() }
    }

    private fun release(part: PressedPart?) {
        (part as? PressedPart.Code)?.setHeld(false)
        held = null
    }

    /** This element as it is now in the window, pressed at [position]. */
    fun pressedRow(position: Offset): PressedRow {
        val coordinates = requireLayoutCoordinates()
        return PressedRow(Rect(coordinates.positionInWindow(), coordinates.size.toSize()), at = inWindow(position).y)
    }
}

private object LongPressKey

/** The row around this node that takes long presses ([onLongPress]). */
internal fun DelegatableNode.longPressRow(): DelegatableNode? = findNearestAncestor(LongPressKey) as? LongPressNode

/** The row around this node that takes long presses ([onLongPress]), pressed at [position] of that row. */
internal fun DelegatableNode.rowPressedAt(position: Offset): PressedRow? =
    (longPressRow() as? LongPressNode)?.pressedRow(position)

/**
 * A bubble row's gestures: in selection mode ([selecting]) its taps and long presses [toggle] it; otherwise a long
 * press opens its actions ([showActions]) and, where it has a [swipe], a swipe toward the end replies (mirrored in
 * right-to-left layouts, [isRtl]); moving on after the long press drags its files out where there is [dragOut].
 */
internal fun Modifier.bubbleGestures(
    selecting: Boolean,
    toggle: () -> Unit,
    showActions: ActionsOpener,
    swipe: SwipeToReplyState?,
    isRtl: Boolean,
    dragOut: (() -> Boolean)? = null,
): Modifier =
    when {
        selecting -> {
            onSelectionTap(toggle)
        }

        swipe != null -> {
            onLongPress(showActions, showActions.onSecondaryClick, dragOut, showActions.onPressedPart)
                .swipeToReply(swipe, isRtl)
        }

        else -> {
            onLongPress(showActions, showActions.onSecondaryClick, dragOut, showActions.onPressedPart)
        }
    }

/**
 * Opens the actions of message [messageId] with a long-press haptic ([ChatEvent.ShowMessageActions]). Called with the
 * row's place in the window by a long press, it lifts the message there for its floating menu where [lift] allows
 * ([MessageLiftState.lift]); called without one (screen readers' long click), the actions open in their sheet. A tap
 * ([tap]) lifts it without the haptic, and its bubble shows the press ([press]), which its copy takes over. A mouse's
 * secondary button ([onSecondaryClick]) and a key ([open] with the focus to give back) lift it as a long press does,
 * and the menu takes the focus, so that Esc closes it. A long press or a right click on a part of the message with
 * actions of its own ([onPressedPart]) shows those alone, where [lift] shows such menus.
 */
@Stable
internal class ActionsOpener(
    val messageId: Long,
    private val onEvent: (ChatEvent) -> Unit,
    private val haptics: HapticFeedback,
    private val lift: MessageLiftState,
    val press: BubblePress,
    private val privacy: () -> PrivacyHiding = { PrivacyHiding.None },
) : (PressedRow?) -> Unit {
    /**
     * A part with actions of its own the long press or the right click landed on: a link's menu opens at the link, a
     * code block is copied, a word is selected ([MessageTextSelection]), and a part without actions (a bot's button
     * that opens no link) takes the press and does nothing. Null where [lift] shows no such menus, and while the
     * privacy screen hides the message (a link's menu would show its address), so that a long press there opens the
     * message's actions wherever it lands.
     */
    val onPressedPart: ((PressedPart) -> Unit)?
        get() = showPart.takeIf { lift.showsPartMenus && !privacy().hidden }

    private val showPart: (PressedPart) -> Unit = { part ->
        val isDragged = (part as? PressedPart.Text)?.isDragged == true
        if (part != PressedPart.Inert && !isDragged) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (part !is PressedPart.Text) lift.textSelection.end()
        when (part) {
            is PressedPart.Link -> lift.showLink(part)
            is PressedPart.Code -> onEvent(ReplyEvent.CopyCode(messageId, part.code))
            is PressedPart.Text -> lift.textSelection.select(part)
            PressedPart.Inert -> Unit
        }
    }

    /** Whether the menu's floating copy stands in for the message ([MessageLiftState.standsInFor]). */
    val isCopied: Boolean get() = lift.standsInFor(messageId)

    /** What was touched on the message's page ([PageTouches.count]). */
    val touches: Int get() = lift.touches.count

    /** A right click: lifted as by a long press, the menu taking the focus. */
    val onSecondaryClick: (PressedRow) -> Unit = { row -> open(row, takesFocus = true) }

    override fun invoke(row: PressedRow?) = open(row, takesFocus = false)

    /** Opens the actions from [row]; the menu takes the focus if [takesFocus] and gives it back by [returnFocus]. */
    fun open(
        row: PressedRow?,
        takesFocus: Boolean,
        returnFocus: (() -> Unit)? = null,
    ) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        show(row, takesFocus, returnFocus)
    }

    /** A tap that opens the actions unless a second one follows: asks for what they show, or no longer does. */
    fun prepare() = onEvent(ChatEvent.PrepareMessageActions(messageId))

    fun forget() = onEvent(ChatEvent.ForgetMessageActions(messageId))

    /** A tap on the bubble of [row]: opens the actions as a long press does, without its haptic. */
    fun tap(row: PressedRow?) = show(row, takesFocus = false, returnFocus = null)

    private fun show(
        row: PressedRow?,
        takesFocus: Boolean,
        returnFocus: (() -> Unit)?,
    ) {
        lift.textSelection.end()
        lift.lift(messageId, row?.copy(press = press), takesFocus, returnFocus, privacy)
        onEvent(ChatEvent.ShowMessageActions(messageId))
    }
}

/** The [ActionsOpener] of message [messageId], for its row. */
@Composable
internal fun rememberActionsOpener(
    messageId: Long,
    onEvent: (ChatEvent) -> Unit,
    lift: MessageLiftState,
    privacy: PrivacyHiding = PrivacyHiding.None,
): ActionsOpener {
    val haptics = LocalHapticFeedback.current
    val pressSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    // Read as the row's changes: the lifted copy follows a tap that shows the message.
    val current = rememberUpdatedState(privacy)
    return remember(messageId, onEvent, haptics, lift, pressSpec) {
        ActionsOpener(messageId, onEvent, haptics, lift, BubblePress(pressSpec)) { current.value }
    }
}

/**
 * What screen readers hear and do with a click and a long click outside selection mode: both open the message's
 * actions; a click on a message the privacy screen hides ([hiding]) shows it instead, as a tap does.
 */
internal fun SemanticsPropertyReceiver.openActionsSemantics(
    resources: Resources,
    showActions: ActionsOpener,
    hiding: PrivacyHiding = PrivacyHiding.None,
) {
    if (hiding.hidden) {
        onClick(label = resources.getString(R.string.chat_privacy_show)) {
            hiding.show()
            true
        }
    } else {
        onClick(label = resources.getString(R.string.message_actions_open)) {
            showActions.tap(null)
            true
        }
    }
    onLongClick(label = resources.getString(R.string.message_actions)) {
        showActions(null)
        true
    }
}

/**
 * Selection mode's taps: calls [onToggle] when the pointer is released within the touch slop, or once it has stayed
 * down for the long-press timeout (then consuming the rest of the gesture), so a tap and a long press both select or
 * deselect. In a list whose messages a finger can slide over ([slidingList]), the long press starts that with this one.
 * It takes the press before the content does (the initial pass): buttons, media and links inside see it consumed and do
 * nothing. A scroll that starts first is left to the list, and so is a press that stops its fling (consumed by the list
 * before it gets here).
 */
internal fun Modifier.onSelectionTap(onToggle: () -> Unit): Modifier = this then SelectionTapElement(onToggle)

private data class SelectionTapElement(
    val onToggle: () -> Unit,
) : ModifierNodeElement<SelectionTapNode>() {
    override fun create() = SelectionTapNode(onToggle)

    override fun update(node: SelectionTapNode) {
        node.onToggle = onToggle
    }
}

private class SelectionTapNode(
    var onToggle: () -> Unit,
) : DelegatingNode() {
    init {
        delegate(SuspendingPointerInputModifierNode { awaitSelectionTaps() })
    }

    private suspend fun PointerInputScope.awaitSelectionTaps() =
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            // Consumed, so the content's buttons and links do not start a press; the list still scrolls.
            down.consume()
            val released =
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var tap: Boolean? = null
                    while (tap == null) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        tap =
                            when {
                                change == null || event.changes.size > 1 -> false
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> false
                                !change.pressed -> true.also { change.consume() }
                                else -> null
                            }
                    }
                    tap
                }
            // Released within the slop (true), or held for the long-press timeout (null); false is a scroll.
            if (released == null) {
                slidingList()?.start(requireLayoutCoordinates().localToWindow(down.position)) ?: onToggle()
                consumeUntilUp()
            } else if (released) {
                onToggle()
            }
        }
}

/**
 * Whether the pointer that went [down] stays down, alone and within the touch slop, for the long-press timeout.
 * Watches the initial pass and consumes nothing.
 */
private suspend fun AwaitPointerEventScope.awaitLongPress(down: PointerInputChange): Boolean {
    val ended =
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                val holds =
                    change != null &&
                        change.pressed &&
                        event.changes.size == 1 &&
                        (change.position - down.position).getDistance() <= viewConfiguration.touchSlop
            } while (holds)
        }
    // No end within the timeout: a long press.
    return ended == null
}

/**
 * Consumes every change in the initial pass until all pointers are up, so the content takes no tap. Where there is
 * [onDrag], the first pointer moving beyond the touch slop from [dragFrom] calls it once.
 */
private suspend fun AwaitPointerEventScope.consumeUntilUp(
    dragFrom: Offset? = null,
    onDrag: (() -> Boolean)? = null,
) {
    var drag = onDrag?.takeIf { dragFrom != null }
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.forEach { it.consume() }
        val moved =
            dragFrom != null && event.changes.firstOrNull()?.movedFrom(dragFrom, viewConfiguration.touchSlop) == true
        if (drag != null && moved) {
            drag()
            drag = null
        }
    } while (event.changes.any { it.pressed })
}

/** Whether this pointer is still down and beyond [slop] from [start]. */
internal fun PointerInputChange.movedFrom(
    start: Offset,
    slop: Float,
): Boolean = pressed && (position - start).getDistance() > slop
