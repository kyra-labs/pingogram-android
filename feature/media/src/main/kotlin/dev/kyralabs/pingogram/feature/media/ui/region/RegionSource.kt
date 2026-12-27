package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

/** A picture file that can be decoded in parts, as it shows (turned as its EXIF orientation says). */
internal interface RegionSource {
    /** The picture's size in pixels, as it shows. */
    val size: IntSize

    /**
     * [rect] of the picture, read at every [sample]-th pixel, in [config] where the picture allows it (`RGB_565` is
     * given for opaque pictures only); null if it can't be decoded. Blocking.
     */
    fun decode(
        rect: IntRect,
        sample: Int,
        config: Bitmap.Config,
    ): Bitmap?

    /** Lets the file go; [decode] gives null from then on. */
    fun close()
}
