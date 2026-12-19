package dev.kyralabs.pingogram.core.ui.transition

/**
 * The bubbles' media now in the layout, by message ([mediaOrigin]): where a flight leaves from and lands. A message
 * shown twice (a list recycling its items) is the one published last, and withdrawing the earlier one leaves it.
 */
internal class MediaOrigins {
    private val nodes = HashMap<Long, MediaOriginNode>()

    operator fun get(messageId: Long): MediaOriginNode? = nodes[messageId]

    fun publish(node: MediaOriginNode) {
        nodes[node.messageId] = node
    }

    fun withdraw(node: MediaOriginNode) {
        if (nodes[node.messageId] === node) nodes.remove(node.messageId)
    }
}
