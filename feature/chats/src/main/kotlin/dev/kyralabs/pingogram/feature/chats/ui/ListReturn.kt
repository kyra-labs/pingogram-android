package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos

/**
 * Whether the chat list has shown before in its destination's life: kept by the list's view model, so it is set when
 * the list comes back from a conversation, and not after process death or on the list's first appearance.
 */
class ListReturn {
    internal var shownBefore = false
}

/**
 * [content], the chat list, told whether this composition is its return ([ListReturn]) for its first frame only, so
 * what [ComposedAfterReturn] wraps waits a frame then and never otherwise.
 */
@Composable
internal fun ProvideListReturn(
    marker: ListReturn,
    content: @Composable () -> Unit,
) {
    val returning = remember(marker) { mutableStateOf(marker.shownBefore) }
    LaunchedEffect(marker) {
        marker.shownBefore = true
        withFrameNanos {}
        returning.value = false
    }
    CompositionLocalProvider(LocalListReturning provides returning, content = content)
}

/** Whether the chat list is in the first frame of its return ([ProvideListReturn]); never outside one. */
internal val LocalListReturning = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }
