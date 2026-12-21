package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.platform.InspectorInfo

/**
 * Marks what draws a bubble's media inside its [mediaOrigin] as the [picture] a flight leaves with: the decoded copy,
 * or, as a [placeholder], the blurred minithumbnail under it, which counts only while no copy is there. [picture] is
 * asked only when a flight needs it, never while the list scrolls; outside a [mediaOrigin] it is never asked.
 */
fun Modifier.mediaOriginPicture(
    placeholder: Boolean = false,
    picture: () -> ImageBitmap?,
): Modifier = this then MediaOriginPictureElement(placeholder, picture)

private data class MediaOriginPictureElement(
    val placeholder: Boolean,
    val picture: () -> ImageBitmap?,
) : ModifierNodeElement<MediaOriginPictureNode>() {
    override fun create() = MediaOriginPictureNode(placeholder, picture)

    override fun update(node: MediaOriginPictureNode) {
        node.placeholder = placeholder
        node.picture = picture
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaOriginPicture"
        properties["placeholder"] = placeholder
    }
}

/** A picture inside a bubble's media that its [MediaOriginNode] finds when a flight asks ([mediaOriginPicture]). */
internal class MediaOriginPictureNode(
    var placeholder: Boolean,
    var picture: () -> ImageBitmap?,
) : Modifier.Node(),
    TraversableNode {
    override val traverseKey: Any = MEDIA_ORIGIN_PICTURE_KEY
}

internal const val MEDIA_ORIGIN_PICTURE_KEY = "dev.kyralabs.pingogram.core.ui.transition.MediaOriginPicture"
