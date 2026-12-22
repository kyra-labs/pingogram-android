package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.platform.InspectorInfo

/**
 * Marks what draws a bubble's media inside its [mediaOrigin] as the [picture] a flight leaves with: the decoded copy,
 * or, as a [placeholder], the blurred minithumbnail under it, which counts only while no copy is there. [picture] is
 * asked only when a flight needs it, never while the list scrolls; outside a [mediaOrigin] it is never asked. [dim]
 * is how much of its brightness the bubble takes from the picture as it draws it (the dark theme's dim of media, 0 for
 * none): the flight leaves with it and sheds it on the way.
 */
fun Modifier.mediaOriginPicture(
    placeholder: Boolean = false,
    dim: Float = 0f,
    picture: () -> ImageBitmap?,
): Modifier = this then MediaOriginPictureElement(placeholder, dim, picture)

private data class MediaOriginPictureElement(
    val placeholder: Boolean,
    val dim: Float,
    val picture: () -> ImageBitmap?,
) : ModifierNodeElement<MediaOriginPictureNode>() {
    override fun create() = MediaOriginPictureNode(placeholder, dim, picture)

    override fun update(node: MediaOriginPictureNode) {
        node.placeholder = placeholder
        node.dim = dim
        node.picture = picture
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaOriginPicture"
        properties["placeholder"] = placeholder
        properties["dim"] = dim
    }
}

/** A picture inside a bubble's media that its [MediaOriginNode] finds when a flight asks ([mediaOriginPicture]). */
internal class MediaOriginPictureNode(
    var placeholder: Boolean,
    var dim: Float,
    var picture: () -> ImageBitmap?,
) : Modifier.Node(),
    TraversableNode {
    override val traverseKey: Any = MEDIA_ORIGIN_PICTURE_KEY
}

internal const val MEDIA_ORIGIN_PICTURE_KEY = "dev.kyralabs.pingogram.core.ui.transition.MediaOriginPicture"
