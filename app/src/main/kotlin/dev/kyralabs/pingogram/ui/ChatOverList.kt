package dev.kyralabs.pingogram.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.component.CoveringPanes
import dev.kyralabs.pingogram.core.ui.component.CoveringPanesState
import dev.kyralabs.pingogram.core.ui.component.HideNavigationBar
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * The conversation a tap in the chat list opens with one pane (`docs/adr/0049-chat-list-under-the-conversation.md`):
 * drawn over the list ([CoveringPanes]) instead of pushed, so the list stays composed under it and Back composes
 * nothing in it. [chatId] is the chat open, saved with the Chats destination; [shownChatId] the one the cover shows,
 * which it keeps while it leaves.
 */
@Stable
internal class ChatOverList(
    private val saved: MutableState<Long?>,
    private val scope: CoroutineScope,
    private val springs: State<Springs>,
    private val onUncovered: State<(chatId: Long) -> Unit>,
) {
    /** The covering layers, covering from the start when a chat was open (restored). */
    val panes = CoveringPanesState(covering = saved.value != null)

    /** The chat open over the list; null while the list shows, and from the moment Back closes it. */
    val chatId: Long? get() = saved.value

    /** The chat the cover shows: [chatId], or the one it leaves with. */
    var shownChatId by mutableStateOf(saved.value)
        private set

    /** Opens chat [chatId] over the list, in place of the one open. */
    fun open(chatId: Long) {
        saved.value = chatId
        shownChatId = chatId
        scope.launch(start = CoroutineStart.UNDISPATCHED) { panes.cover(springs.value.enter) }
    }

    /**
     * Closes the chat open, back to the list: by the button, or as a back [gesture] is committed, the cover then
     * leaving from where it was released. Its `closeChat` trace ends after the first frame that places the list again,
     * and then the list takes the focus ([onUncovered]) unless another chat covers it by then.
     */
    fun close(gesture: Boolean = false) {
        val chatId = saved.value ?: return
        CloseChatTrace.begin()
        saved.value = null
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            panes.uncover(if (gesture) springs.value.gestureExit else springs.value.enter)
        }
        scope.launch {
            withFrameNanos { }
            withFrameNanos { }
            CloseChatTrace.end()
            if (saved.value == null) onUncovered.value(chatId)
        }
    }

    /** The window lost its second pane: chat [chatId], which the detail pane showed, covers the list at once. */
    fun takeOver(chatId: Long) {
        saved.value = chatId
        shownChatId = chatId
        scope.launch(start = CoroutineStart.UNDISPATCHED) { panes.cover(springs.value.instant) }
    }

    /** The window took two panes: the chat leaves the cover at once, for the detail pane to show it. */
    fun handOver(): Long? {
        val chatId = saved.value ?: return null
        saved.value = null
        shownChatId = null
        scope.launch(start = CoroutineStart.UNDISPATCHED) { panes.uncover(springs.value.instant) }
        return chatId
    }

    /** The motion scheme's springs it moves on: shared axis X's, and the gesture's fade as it leaves. */
    class Springs(
        val enter: AnimationSpec<Float>,
        val gestureExit: AnimationSpec<Float>,
        val instant: AnimationSpec<Float>,
    )
}

/**
 * The Chats tab's [ChatOverList], its chat saved with the destination; [onUncovered] gets the chat that Back closed
 * once the list shows again.
 */
@Composable
internal fun rememberChatOverList(onUncovered: (chatId: Long) -> Unit = {}): ChatOverList {
    val saved = rememberSaveable { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme
    val specs =
        remember(motionScheme) {
            ChatOverList.Springs(
                enter = motionScheme.defaultSpatialSpec(),
                gestureExit = motionScheme.slowEffectsSpec(),
                instant = snap(),
            )
        }
    val currentSprings = rememberUpdatedState(specs)
    val currentOnUncovered = rememberUpdatedState(onUncovered)
    return remember(saved, scope) { ChatOverList(saved, scope, currentSprings, currentOnUncovered) }
}

/**
 * The layout [content] with [overList]'s conversation ([chat]) over it while one is open, the floating navigation bar
 * hidden, and Back closing it: the button at once, a back gesture following the finger (`docs/DESIGN_SYSTEM.md` §5),
 * the list placed and started from the gesture's first frame and covered again if it is cancelled.
 */
@Composable
internal fun ChatOverListLayout(
    overList: ChatOverList,
    chat: @Composable (chatId: Long) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    // Read here, not in the layout around, so closing composes only this.
    val open = overList.chatId != null
    HideNavigationBar(hidden = open)
    PredictiveBackHandler(enabled = open) { events ->
        var gesture = false
        try {
            events.collect { event ->
                if (!gesture) overList.panes.startBack()
                gesture = true
                overList.panes.seekBack(event.progress)
            }
            overList.close(gesture)
        } catch (cancelled: CancellationException) {
            overList.panes.cancelBack()
            throw cancelled
        }
    }
    CoveringPanes(
        state = overList.panes,
        below = { Box(modifier, content = content) },
        cover = { overList.shownChatId?.let { chat(it) } },
    )
}
