package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.unit.toSize

/** Marks what a message shows in its row (its bubble, its sender's avatar, its share button) for [isBesideMessage]. */
internal fun Modifier.messageArea(): Modifier = this then MessageAreaElement

/** Whether [windowPosition] is in the empty space of this row, beside all its message shows ([messageArea]). */
internal fun DelegatableNode.isBesideMessage(windowPosition: Offset): Boolean {
    var isBeside = true
    traverseDescendants(MessageAreaKey) { node ->
        isBeside = !(node as MessageAreaNode).contains(windowPosition)
        when {
            // Nothing marked is inside another marked part.
            isBeside -> TraverseDescendantsAction.SkipSubtreeAndContinueTraversal

            else -> TraverseDescendantsAction.CancelTraversal
        }
    }
    return isBeside
}

private object MessageAreaKey

private data object MessageAreaElement : ModifierNodeElement<MessageAreaNode>() {
    override fun create() = MessageAreaNode()

    override fun update(node: MessageAreaNode) = Unit
}

private class MessageAreaNode :
    Modifier.Node(),
    TraversableNode {
    override val traverseKey: Any get() = MessageAreaKey

    fun contains(windowPosition: Offset): Boolean {
        val coordinates = requireLayoutCoordinates()
        return windowPosition in Rect(coordinates.positionInWindow(), coordinates.size.toSize())
    }
}
