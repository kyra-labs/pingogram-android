package dev.kyralabs.pingogram.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import org.robolectric.RuntimeEnvironment
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * A row that opens a chat or a topic. A message's row can be clicked too, and may say the same name, but opens its own
 * actions.
 */
internal fun isListRow(): SemanticsMatcher =
    hasClickAction() and
        SemanticsMatcher("is no message") { node ->
            val label = node.config.getOrNull(SemanticsActions.OnClick)?.label
            label != RuntimeEnvironment.getApplication().getString(ChatR.string.message_actions_open)
        }
