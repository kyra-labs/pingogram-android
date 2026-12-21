package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.focused

/**
 * Where focus goes as a media lands in its bubble (`docs/adr/0053-media-viewer-flight.md`, decision 10). With a
 * keyboard it is the bubble's own focus stop. In touch mode, which is how a screen reader is used, a bubble takes no
 * focus, so the media itself takes it for the landing: a stop only until focus moves on, reported as focused so the
 * screen reader follows it there.
 */
internal class MediaOriginFocusNode :
    DelegatingNode(),
    FocusRequesterModifierNode,
    SemanticsModifierNode,
    CompositionLocalConsumerModifierNode {
    private val target =
        delegate(
            FocusTargetModifierNode(focusability = Focusability.Never) { _, now ->
                if (!now.isFocused) release()
                invalidateSemantics()
            },
        )

    /** Asks focus for the media that lands here; false where nothing took it. */
    fun request(): Boolean {
        val touch = currentValueOf(LocalInputModeManager).inputMode == InputMode.Touch
        val taken =
            if (!touch && requestFocus()) {
                true
            } else {
                target.focusability = Focusability.Always
                target.requestFocus()
            }
        if (!target.focusState.isFocused) release()
        return taken
    }

    private fun release() {
        target.focusability = Focusability.Never
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        if (target.focusState.isFocused) focused = true
    }
}
