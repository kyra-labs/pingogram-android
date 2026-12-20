package dev.kyralabs.pingogram.core.ui.transition

/**
 * The bubbles' media now in the layout, by chat and message ([mediaOrigin]): where a flight leaves from and lands.
 * A message shown twice (a list recycling its items, two panes) is the one published last; withdrawing either
 * leaves the other.
 * While the screen they are on is not placed ([placed], which its host says), no bubble shows anything: a bubble
 * that is attached but not placed would answer with the bounds it had when it last was.
 */
internal class MediaOrigins {
    private val nodes = HashMap<MediaFlightKey, ArrayList<MediaOriginNode>>()

    /** Whether the screen the bubbles are on is placed; true until a host says otherwise. */
    var placed: () -> Boolean = { true }

    operator fun get(key: MediaFlightKey): MediaOriginNode? = nodes[key]?.lastOrNull()?.takeIf { placed() }

    fun publish(node: MediaOriginNode) {
        val shown = nodes.getOrPut(node.key) { ArrayList(1) }
        shown.remove(node)
        shown.add(node)
    }

    fun withdraw(node: MediaOriginNode) {
        val shown = nodes[node.key] ?: return
        shown.remove(node)
        if (shown.isEmpty()) nodes.remove(node.key)
    }
}
