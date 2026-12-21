package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.platform.InspectorInfo

/**
 * Marks a picture inside a viewer's page ([mediaFlightPage]) that says, with [shown], when it has something to draw:
 * from then the page draws the flying media itself and the host's still stops.
 */
fun Modifier.mediaFlightPagePicture(shown: () -> Boolean): Modifier = this then MediaFlightPagePictureElement(shown)

private data class MediaFlightPagePictureElement(
    val shown: () -> Boolean,
) : ModifierNodeElement<MediaFlightPagePictureNode>() {
    override fun create() = MediaFlightPagePictureNode(shown)

    override fun update(node: MediaFlightPagePictureNode) {
        node.shown = shown
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaFlightPagePicture"
    }
}

/** A picture inside a viewer's page that its [MediaFlightPageNode] asks before it takes over. */
internal class MediaFlightPagePictureNode(
    var shown: () -> Boolean,
) : Modifier.Node(),
    TraversableNode {
    override val traverseKey: Any = MEDIA_FLIGHT_PAGE_PICTURE_KEY
}

internal const val MEDIA_FLIGHT_PAGE_PICTURE_KEY = "dev.kyralabs.pingogram.core.ui.transition.MediaFlightPagePicture"
