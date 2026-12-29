package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Calls [onReveal] when a key that clicks is pressed and released while something inside has the keyboard's focus,
 * before that sees it: a photo, a link or a button of a hidden message is not opened by it. It acts when released, as
 * Material's buttons do, so that a key held down does not go on to click what it has just shown.
 */
internal fun Modifier.revealOnKeys(onReveal: () -> Unit): Modifier = this then RevealKeysElement(onReveal)

private data class RevealKeysElement(
    private val onReveal: () -> Unit,
) : ModifierNodeElement<RevealKeysNode>() {
    override fun create() = RevealKeysNode(onReveal)

    override fun update(node: RevealKeysNode) {
        node.onReveal = onReveal
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "revealOnKeys"
    }
}

private class RevealKeysNode(
    var onReveal: () -> Unit,
) : Modifier.Node(),
    KeyInputModifierNode {
    /** The key whose press this node took, until it is released. */
    private var pressed: Key? = null

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        val key = event.key
        if (key !in ClickKeys) return false
        val isDown = event.type == KeyEventType.KeyDown
        val isReleased = !isDown && pressed == key
        pressed = key.takeIf { isDown }
        if (isReleased) onReveal()
        return isDown || isReleased
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}

/** The keys Compose's clickables take as a click. */
internal val ClickKeys = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)
