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
    var closed = false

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
        if (rect in broken) return null
        val given = if (opaque) config else Bitmap.Config.ARGB_8888
        return createBitmap(decoded(rect.width, sample), decoded(rect.height, sample), given)
    }

    override fun close() {
        closed = true
    }
}
