package dev.kyralabs.pingogram.core.ui.trace

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Marks [name] ([CloseChatTrace.mark]) in the first frame that composes a [value] other than the one held when the
 * caller's lifecycle last stopped: when what the caller collects catches up once it starts again, however late.
 * Values are told apart by identity, as a `StateFlow` only gives a new one when it is not equal.
 */
@Composable
fun MarkFirstChangeAfterStop(
    name: String,
    value: Any?,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val change = remember(lifecycle, name) { FirstChange { CloseChatTrace.mark(name) } }
    DisposableEffect(change, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) change.stopped() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    SideEffect { change.composed(value) }
}

/** Calls [onFirstChange] for the first value [composed] after [stopped] that is not the last one composed before. */
internal class FirstChange(
    private val onFirstChange: () -> Unit,
) {
    private var last: Any? = null
    private var waiting = false

    fun stopped() {
        waiting = true
    }

    fun composed(value: Any?) {
        if (waiting && value !== last) {
            waiting = false
            onFirstChange()
        }
        last = value
    }
}
