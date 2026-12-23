package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember

/** [playback] while it is of the item of message [messageId], as a state that changes only when that page's does. */
@Composable
internal fun rememberPagePlayback(
    playback: State<VideoPlayback?>,
    messageId: Long,
): State<VideoPlayback?> =
    remember(playback, messageId) { derivedStateOf { playback.value?.takeIf { it.messageId == messageId } } }
