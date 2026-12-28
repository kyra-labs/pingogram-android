package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput

/**
 * Holds the bubble of the message whose text has [text] in the padding beside that text, where a long press opens the
 * message's actions and selects no word.
 */
internal fun SemanticsNodeInteractionsProvider.holdBubble(text: String) {
    onNodeWithText(text, substring = true, useUnmergedTree = true)
        .performTouchInput { longClick(Offset(-BESIDE_TEXT, centerY)) }
}

private const val BESIDE_TEXT = 4f
