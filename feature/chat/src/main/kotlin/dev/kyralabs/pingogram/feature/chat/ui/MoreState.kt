package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * "More" at the end of a message's open menu (`docs/DESIGN_SYSTEM.md` §6 "Message actions"), which unfolds the actions
 * the user switched off below it: closed as the menu opens.
 */
@Stable
internal class MoreState {
    var isOpen by mutableStateOf(false)
        private set

    fun toggle() {
        isOpen = !isOpen
    }
}
