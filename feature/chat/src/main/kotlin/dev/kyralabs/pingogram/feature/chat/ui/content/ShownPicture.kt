package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.compose.ui.graphics.ImageBitmap

/**
 * The decoded copy an image in a bubble shows, once it is loaded: what core:ui's `mediaOriginPicture` answers a flight
 * to the media viewer with. Not state: it is asked for only as a flight starts, and nothing redraws when it is set.
 */
internal class ShownPicture : () -> ImageBitmap? {
    var bitmap: ImageBitmap? = null

    override fun invoke(): ImageBitmap? = bitmap
}
