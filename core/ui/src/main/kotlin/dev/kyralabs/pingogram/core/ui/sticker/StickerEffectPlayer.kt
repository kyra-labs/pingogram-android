package dev.kyralabs.pingogram.core.ui.sticker

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/**
 * Plays TDLib file [fileId] once as an effect over the item [over], whose own place it borrows last
 * ([AnimationPlaces.borrow]), handing its frames to [show]; [draws] counts their draws, as for a [StickerPlayer].
 *
 * It is one of the [AnimatedStickers.MAX_EFFECTS] effects from the start, while it waits for its file, at most
 * [LOAD_LIMIT]. It takes a place only once it can play, so no sticker holds still for a file that never comes.
 */
internal class StickerEffectPlayer(
    private val stickers: AnimatedStickers,
    private val fileId: Int,
    private val over: Any?,
    private val draws: StateFlow<Long>,
    private val show: (ImageBitmap) -> Unit,
) {
    /**
     * Plays over [size] pixels and returns once it is over: at once, without [onStart], where it may not play. [onStart]
     * runs once its first frame is on screen.
     */
    suspend fun play(
        size: IntSize,
        windowInfo: WindowInfo,
        onStart: () -> Unit,
    ) {
        if (!stickers.effects.tryAcquire()) return
        try {
            val player = loadPlayer(frameSize(size))
            if (player != null && player.mayPlay(windowInfo)) {
                stickers.slots.borrow(over)?.use { player.playOnce(windowInfo, onStart) }
            }
        } finally {
            stickers.effects.release()
        }
    }

    /** What plays the file at [size]; null where it comes too late, cannot be drawn or does not animate. */
    private suspend fun loadPlayer(size: IntSize): StickerPlayer? =
        withTimeoutOrNull(LOAD_LIMIT) { stickers.animation(fileId) }
            ?.takeIf { !it.isVideo && stickers.plays(it) }
            ?.let { StickerPlayer(stickers, it, size.width, size.height, draws, show = show) }

    /** The bitmaps' size for an effect over [size] pixels: its own shape, at most [MAX_SIDE] a side. */
    private fun frameSize(size: IntSize): IntSize {
        val scale = minOf(1f, MAX_SIDE / maxOf(size.width, size.height).toFloat())
        return IntSize(
            width = (size.width * scale).roundToInt().coerceAtLeast(1),
            height = (size.height * scale).roundToInt().coerceAtLeast(1),
        )
    }

    companion object {
        /** The largest side of an effect's bitmaps, in pixels, scaled up to draw: two of them take 2 MB. */
        const val MAX_SIDE = 512

        /** An effect whose file is not there in time does not play: the tap it answers is long past. */
        val LOAD_LIMIT = 2.seconds
    }
}
