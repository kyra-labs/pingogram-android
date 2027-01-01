package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.runtime.Composable
import dev.kyralabs.pingogram.core.ui.component.performToggle
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics

/** [onClick] with the haptic of a check box while chats are selected, for a row that is [selected] so far. */
@Composable
internal fun withSelectionTick(
    selectionMode: Boolean,
    selected: Boolean,
    onClick: (ChatListEvent) -> Unit,
): (ChatListEvent) -> Unit {
    val haptics = LocalAppHaptics.current
    return { event ->
        if (selectionMode) haptics.performToggle(!selected)
        onClick(event)
    }
}
