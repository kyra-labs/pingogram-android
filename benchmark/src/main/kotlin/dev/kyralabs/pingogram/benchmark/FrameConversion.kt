package dev.kyralabs.pingogram.benchmark

import android.graphics.Bitmap
import android.media.Image

/** One video sticker frame's conversion to a bitmap on the CPU, timed stage by stage, for [VideoStickerFramesProbe]. */
internal fun interface FrameConversion {
    /** Converts [colour] and the alpha stream's [mask] into a bitmap, timing each stage in [stages]. */
    fun convert(
        colour: Image,
        mask: Image,
        stages: Stages,
    )
}

/** Each pixel read from the decoder's buffers with `ByteBuffer.get(index)` ([toArgb]), into a [size] square bitmap. */
internal fun directConversion(size: Int): FrameConversion {
    val pixels = IntArray(size * size)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    return FrameConversion { colour, mask, stages ->
        stages.time("convert from the decoder's buffers") { toArgb(colour, mask, pixels, size) }
        stages.time("setPixels") { bitmap.setPixels(pixels, 0, size, 0, 0, size, size) }
    }
}

/** Each plane copied once, then converted from the copies ([CopiedPlanes]), into a [size] square bitmap. */
internal fun copiedConversion(size: Int): FrameConversion {
    val planes = CopiedPlanes(size)
    val pixels = IntArray(size * size)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    return FrameConversion { colour, mask, stages ->
        stages.time("copy planes") { planes.copy(colour, mask) }
        stages.time("convert from arrays") { planes.toArgb(pixels) }
        stages.time("setPixels") { bitmap.setPixels(pixels, 0, size, 0, 0, size, size) }
    }
}
