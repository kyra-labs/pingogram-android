package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap

/** Records what it is asked for and gives real bitmaps of the size and format a decoder would. */
internal class FakeRegionSource(
    override val size: IntSize = IntSize(1080, 12000),
    private val opaque: Boolean = true,
) : RegionSource {
    val asked = mutableListOf<Pair<IntRect, Int>>()
    val configs = mutableListOf<Bitmap.Config>()
    val broken = mutableSetOf<IntRect>()

    /** The bitmaps given, in the order asked for. */
    val given = mutableListOf<Bitmap>()
    var closed = false

    /** Whether there is no memory for another decode. */
    var outOfMemory = false

    /** Run inside the next decode, as what the main thread does meanwhile. */
    var meanwhile: (() -> Unit)? = null

    override fun decode(
        rect: IntRect,
        sample: Int,
        config: Bitmap.Config,
    ): Bitmap? {
        asked += rect to sample
        configs += config
        meanwhile?.also { meanwhile = null }?.invoke()
        if (outOfMemory) throw OutOfMemoryError("no room for the region")
        if (rect in broken) return null
        val format = if (opaque) config else Bitmap.Config.ARGB_8888
        return createBitmap(decoded(rect.width, sample), decoded(rect.height, sample), format).also { given += it }
    }

    override fun close() {
        closed = true
    }
}
