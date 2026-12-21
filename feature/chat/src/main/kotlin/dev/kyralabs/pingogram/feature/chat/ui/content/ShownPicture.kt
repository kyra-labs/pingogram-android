package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.compose.ui.graphics.ImageBitmap

/**
 * The decoded copy an image in a bubble shows, once it is loaded: what core:ui's `mediaOriginPicture` answers a flight
 * to the media viewer with. Not state: a flight asks for it as it starts and in each of its frames, and nothing
 * redraws when it is set. The app's bitmaps are hardware ones (`ImageLoaderModule`), so a flight can draw this copy
 * but nothing can read its pixels.
 */
internal class ShownPicture : () -> ImageBitmap? {
    var bitmap: ImageBitmap? = null

    override fun invoke(): ImageBitmap? = bitmap
}
