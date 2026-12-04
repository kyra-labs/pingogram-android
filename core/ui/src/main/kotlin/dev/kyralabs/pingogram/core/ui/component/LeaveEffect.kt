package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Runs [onLeave] once the content around it has left the screen for good while the layout keeps it composed a while
 * longer, to dispose of it later ([LocalDeparture]). What leaving must do at once goes here, such as clearing view
 * models; content that leaves with its composition never runs it.
 */
@Composable
fun LeaveEffect(onLeave: () -> Unit) {
    val departure = LocalDeparture.current ?: return
    val current by rememberUpdatedState(onLeave)
    DisposableEffect(departure) {
        val listener = { current() }
        departure.add(listener)
        onDispose { departure.remove(listener) }
    }
}

/** The [LeaveEffect]s of one piece of content, run once as it leaves the screen ([leave]). Main thread only. */
internal class Departure {
    private val listeners = mutableListOf<() -> Unit>()
    private var left = false

    fun add(listener: () -> Unit) {
        if (left) listener() else listeners += listener
    }

    fun remove(listener: () -> Unit) {
        listeners -= listener
    }

    fun leave() {
        if (left) return
        left = true
        listeners.toList().forEach { it() }
        listeners.clear()
    }
}

/** The [Departure] of the content around, from the layout that disposes of it later; null elsewhere. */
internal val LocalDeparture = staticCompositionLocalOf<Departure?> { null }
