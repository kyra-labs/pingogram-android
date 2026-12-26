package dev.kyralabs.pingogram.feature.chat.ui

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.toSize
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import android.graphics.Rect as ScreenRect

/**
 * What tells that the user reads the messages in [listState]'s list, or is about to write: a finger or the mouse on
 * the list ([reportTouches]), its scrolling by any means, the keyboard coming up, and TalkBack's focus inside it; not
 * "Try again" above the messages, which asks for the place again. Each is reported ([ChatEvent.ListTouched]). Null
 * unless [isPreview]: only then does it matter ([ChatContent.Content.isPreview]), so nothing listens in any other
 * conversation.
 */
@Composable
internal fun rememberListTouches(
    isPreview: Boolean,
    listState: LazyListState,
    onEvent: (ChatEvent) -> Unit,
): ListTouches? {
    if (!isPreview) return null
    val currentOnEvent by rememberUpdatedState(onEvent)
    val touches = remember(listState) { ListTouches(listState) { currentOnEvent(ChatEvent.ListTouched) } }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(touches, listState, ime, density) {
        val scrolls = snapshotFlow { listState.isScrollInProgress }
        // Up already as the messages came, it is no news.
        val keyboardComesUp = snapshotFlow { ime.getBottom(density) > 0 }.distinctUntilChanged().drop(1)
        merge(scrolls, keyboardComesUp).first { it }
        touches.onTouched()
    }
    val view = LocalView.current
    DisposableEffect(touches, view) {
        val host = view.parent as? ViewGroup
        val before = host?.let(ViewCompat::getAccessibilityDelegate)
        host?.let { ViewCompat.setAccessibilityDelegate(it, FocusInList(before, touches)) }
        onDispose { host?.let { ViewCompat.setAccessibilityDelegate(it, before) } }
    }
    return touches
}

/** Where the list of [listState] is, and what to do as the user touches it. */
internal class ListTouches(
    private val listState: LazyListState,
    val onTouched: () -> Unit,
) {
    var list: LayoutCoordinates? = null

    /** Whether the middle of [bounds], on the screen, is where the list shows messages. */
    fun hold(bounds: ScreenRect): Boolean {
        val list = list?.takeIf { it.isAttached } ?: return false
        val middle = Offset(bounds.exactCenterX(), bounds.exactCenterY()) - list.positionOnScreen()
        return Rect(Offset.Zero, list.size.toSize()).contains(middle) && areMessagesAt(middle.y)
    }

    /**
     * Whether the list shows messages at [y] from its top: not the bars it goes on under, whose room is its padding,
     * nor the state of the older pages.
     */
    fun areMessagesAt(y: Float): Boolean {
        val layout = listState.layoutInfo
        // The list lays its entries out from the bottom, above the message bar.
        val start = layout.viewportSize.height - layout.beforeContentPadding
        val olderState = layout.visibleItemsInfo.lastOrNull()?.takeIf { it.key == OLDER_KEY }
        val end = if (olderState == null) layout.afterContentPadding else start - olderState.offset
        return y > end && y <= start
    }
}

/** Reports a finger or button going down on the list, and the mouse wheel, before the list or a bubble takes them. */
internal fun Modifier.reportTouches(touches: ListTouches?): Modifier =
    if (touches == null) {
        this
    } else {
        onGloballyPositioned { touches.list = it }
            .pointerInput(touches) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val isTouch = event.type == PointerEventType.Press || event.type == PointerEventType.Scroll
                        if (isTouch && event.changes.any { touches.areMessagesAt(it.position.y) }) touches.onTouched()
                    }
                }
            }
    }

/**
 * Sees TalkBack's focus arrive inside the list. Compose tells the app nothing about it, but its view reports it to
 * its parent like every accessibility event, and knows which element has the focus. [before] was the parent's delegate.
 */
private class FocusInList(
    private val before: AccessibilityDelegateCompat?,
    private val touches: ListTouches,
) : AccessibilityDelegateCompat() {
    override fun onRequestSendAccessibilityEvent(
        host: ViewGroup,
        child: View,
        event: AccessibilityEvent,
    ): Boolean {
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) {
            val bounds = ScreenRect()
            child.accessibilityNodeProvider
                ?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
                ?.getBoundsInScreen(bounds)
            if (touches.hold(bounds)) touches.onTouched()
        }
        return before?.onRequestSendAccessibilityEvent(host, child, event)
            ?: super.onRequestSendAccessibilityEvent(host, child, event)
    }
}
