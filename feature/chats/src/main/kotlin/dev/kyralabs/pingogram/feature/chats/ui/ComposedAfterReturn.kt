package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity

/**
 * [content], which the chat list composes a frame later when it comes back on screen ([ProvideListReturn]), as back
 * from a conversation composes the whole list anew in the first frame of its gesture
 * (`docs/audit/smoothness-audit-2026-12.md`, F3). Its place is held meanwhile at the height it last had, kept with the
 * list's saved state, so nothing below it moves and the list keeps its scroll. On the list's first appearance, a cold
 * start, a change that recomposes it, a row scrolling back into view, or without a height known yet, it composes at
 * once.
 */
@Composable
internal fun ComposedAfterReturn(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var height by rememberSaveable { mutableIntStateOf(UNKNOWN_HEIGHT) }
    val returning = LocalListReturning.current
    // Read once, untracked: the return ending later recomposes nothing here.
    var waiting by remember {
        mutableStateOf(height != UNKNOWN_HEIGHT && Snapshot.withoutReadObservation { returning.value })
    }
    if (waiting) {
        // Applied with this frame's changes, so the content composes in the next frame.
        SideEffect { waiting = false }
        Spacer(modifier.fillMaxWidth().height(with(LocalDensity.current) { height.toDp() }))
    } else {
        Box(modifier.onSizeChanged { height = it.height }) { content() }
    }
}

private const val UNKNOWN_HEIGHT = -1
