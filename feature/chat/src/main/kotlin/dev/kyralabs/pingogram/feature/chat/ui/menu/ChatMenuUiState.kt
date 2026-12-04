package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.ui.component.DeleteKind

/**
 * The end of "More options": "Report" ([canReport]), "Clear history" ([canClearHistory]), and "Leave group", "Leave
 * channel" or "Delete chat" ([deleteKind]; none where null).
 */
@Immutable
data class ChatMenuUiState(
    val canReport: Boolean = false,
    val canClearHistory: Boolean = false,
    val deleteKind: DeleteKind? = null,
)
