package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Draws the frames of [animation] at [width] × [height] pixels on [dispatcher], each into the one of two bitmaps that
 * does not show. The renderer and the bitmaps are made once they are needed.
 */
internal class StickerFrames(
    private val animation: StickerAnimation,
    private val width: Int,
    private val height: Int,
    private val dispatcher: CoroutineDispatcher,
) {
    private val rendererBuilt = lazy { animation.newRenderer() }
    private val renderer by rendererBuilt
    private val buffers = arrayOfNulls<Bitmap>(2)
    private val images = arrayOfNulls<ImageBitmap>(2)
    private var next = 0

    /** How many bitmaps it holds; for tests. */
    val bitmapCount: Int get() = buffers.count { it != null }

    /**
     * Frame [frame], to show until the one after the next is drawn; null where it cannot be drawn. It is returned after
     * [awaitShow]: stopped before, what shows stays, and the next frame is not drawn into it.
     */
    suspend fun draw(
        frame: Int,
        awaitShow: suspend () -> Unit = {},
    ): ImageBitmap? {
        val index = next
        val drawn =
            withContext(dispatcher) {
                val bitmap = buffers[index] ?: createBitmap(width, height).also { buffers[index] = it }
                renderer.render(frame, bitmap)
            }
        if (!drawn) return null
        awaitShow()
        next = 1 - index
        return images[index] ?: checkNotNull(buffers[index]).asImageBitmap().also { images[index] = it }
    }

    /** Frees what the renderer holds, if there is one, off the main thread even while cancelled. */
    suspend fun releaseRenderer() {
        if (rendererBuilt.isInitialized()) withContext(NonCancellable + dispatcher) { renderer.release() }
    }

    /** Lets go of the bitmaps: nothing it drew shows any more. */
    fun freeBitmaps() {
        buffers.fill(null)
        images.fill(null)
    }
}
