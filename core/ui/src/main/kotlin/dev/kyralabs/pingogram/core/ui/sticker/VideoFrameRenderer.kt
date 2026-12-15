package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.Picture
import kotlin.math.min

/**
 * Draws the frames of a video sticker ([video]): its VP9 frames go through a decoder of their own, and those of its
 * alpha stream through another, both from [open] (`docs/adr/0048-animated-content-plays-in-the-chat.md`). A frame
 * asked for ahead is reached by decoding every frame up to it, as each depends on the ones before, but only the one
 * asked for is converted ([VideoFramePixels]): a late sticker skips frames instead of converting them. A frame behind
 * the last one decoded, as when the sticker loops, starts again from the keyframe before it.
 *
 * The decoders stay open between frames and are closed by [release]; the next frame opens them again. Where [open]
 * gives none (the device has no decoder free), the frame is not drawn; nor is one whose planes do not fit the size the
 * decoder gives ([problem]): the file's header is never trusted for it.
 */
internal class VideoFrameRenderer(
    private val video: WebmVideo,
    private val open: () -> VideoFrameStream?,
) : StickerFrameRenderer {
    /** Only a sticker whose every frame has alpha is drawn with it: a stream with gaps cannot be decoded. */
    private val transparent = video.frames.all { it.alpha != null }
    private val pixels = VideoFramePixels()

    // Sized from the frames the decoder gives, which need not be the size the file's header says.
    private var argb = IntArray(0)
    private var frameBitmap: Bitmap? = null
    private val canvas = Canvas()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    private var colour: VideoFrameStream? = null
    private var alpha: VideoFrameStream? = null

    /** The last frame decoded since the decoders opened or restarted; -1 for none. */
    private var decoded = -1

    /** The frame [frameBitmap] holds; -1 for none. */
    private var converted = -1

    override var problem: String? = null
        private set

    override fun render(
        frame: Int,
        bitmap: Bitmap,
    ): Boolean {
        problem = null
        val ready = frame == converted || convert(frame)
        if (ready) draw(bitmap, checkNotNull(frameBitmap) { "no frame converted" })
        return ready
    }

    /**
     * Decodes [frame] and converts it into [frameBitmap]; false, its decoders closed, if it does not decode or its
     * planes do not fit its size ([problem]).
     */
    private fun convert(frame: Int): Boolean {
        converted = -1
        val reached = decode(frame)
        if (reached && !pixels.ready) problem = "declared ${video.width}×${video.height}, ${pixels.describe()}"
        val ready = reached && pixels.ready
        if (ready) {
            toBitmap()
            converted = frame
        } else {
            release()
        }
        return ready
    }

    /** Converts the frame [pixels] holds into [frameBitmap], made again only when the frames change size. */
    private fun toBitmap() {
        val width = pixels.width
        val height = pixels.height
        if (argb.size != width * height) argb = IntArray(width * height)
        val frameBitmap =
            frameBitmap?.takeIf { it.width == width && it.height == height }
                ?: createBitmap(width, height).also { frameBitmap = it }
        pixels.toArgb(argb)
        frameBitmap.setPixels(argb, 0, width, 0, 0, width, height)
    }

    override fun release() {
        colour?.close()
        alpha?.close()
        colour = null
        alpha = null
        decoded = -1
    }

    /** Decodes up to [frame], keeping its planes in [pixels]; false if it cannot be. */
    private fun decode(frame: Int): Boolean {
        val keyframe = (frame downTo 0).firstOrNull { video.frames[it].keyframe }
        val first =
            when {
                keyframe == null -> null
                colour != null && decoded in keyframe until frame -> decoded + 1
                restart() -> keyframe
                else -> null
            }
        // Stops at the first frame that does not decode.
        return first != null &&
            (first..frame).all { index -> decodeOne(index, keep = index == frame).also { if (it) decoded = index } }
    }

    /** Opens the decoders it lacks and has them forget every frame; false if one cannot be opened. */
    private fun restart(): Boolean {
        decoded = -1
        colour = colour ?: open()
        if (transparent) alpha = alpha ?: open()
        val ready = colour != null && (!transparent || alpha != null)
        if (ready) {
            colour?.restart()
            alpha?.restart()
        }
        return ready
    }

    private fun decodeOne(
        index: Int,
        keep: Boolean,
    ): Boolean {
        val source = video.frames[index]
        val colourRead: ((Picture) -> Unit)? = if (keep) pixels::colour else null
        val alphaRead: ((Picture) -> Unit)? = if (keep) pixels::alpha else null
        val alphaStream = alpha
        return when {
            !checkNotNull(colour).decode(index, source.data, colourRead) -> false
            alphaStream != null -> alphaStream.decode(index, checkNotNull(source.alpha), alphaRead)
            else -> true.also { if (keep) pixels.alpha(null) }
        }
    }

    /** Erases [bitmap] and draws [frame] into it, scaled to fit and centred. */
    private fun draw(
        bitmap: Bitmap,
        frame: Bitmap,
    ) {
        bitmap.eraseColor(Color.TRANSPARENT)
        val scale = min(bitmap.width.toFloat() / frame.width, bitmap.height.toFloat() / frame.height)
        val width = frame.width * scale
        val height = frame.height * scale
        target.set(0f, 0f, width, height)
        target.offset((bitmap.width - width) / 2, (bitmap.height - height) / 2)
        canvas.setBitmap(bitmap)
        canvas.drawBitmap(frame, null, target, paint)
        canvas.setBitmap(null)
    }
}

/** One VP9 stream of a video sticker through a decoder, a frame at a time, in order from a keyframe. */
internal interface VideoFrameStream : AutoCloseable {
    /** Forgets every frame decoded: the next one must be a keyframe. */
    fun restart()

    /**
     * Decodes [data], frame [index] of the stream, and hands its picture, at the size the decoder gave it, to [read]
     * when given, before giving its planes back to the decoder. False when the decoder failed or gave no picture.
     */
    fun decode(
        index: Int,
        data: ByteArray,
        read: ((Picture) -> Unit)?,
    ): Boolean

    override fun close()
}
