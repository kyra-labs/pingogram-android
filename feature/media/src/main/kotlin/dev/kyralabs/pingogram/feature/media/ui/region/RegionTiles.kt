package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Bitmap.Config.RGB_565
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The decoded squares of one zoomed picture, from [source]: [want] says which the page shows, most wanted first, and
 * one worker decodes them on [dispatcher], a row at a time ([nextRead]), always from the first wanted square that is
 * missing, so a view that moved is followed at once and a part that left it is never started. A decoded square no
 * longer wanted goes once every wanted one is there (the coarser squares stay under the finer ones until those are
 * ready) or when together they would pass [budget] bytes. They belong to the page that shows the picture, never to
 * the image loader's cache. Each is kept in graphics memory only ([hardware]): kept in software it took the native
 * heap and, once drawn, a texture of the same size again. A square that goes is recycled at once. Where the phone has
 * no memory left for one, all of them go and no more is decoded: the picture under them stays. Used from the main
 * thread; [shown] is read where the page draws.
 */
@Stable
internal class RegionTiles(
    private val source: RegionSource,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val budget: Long,
    private val config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    private val hardware: (Bitmap) -> Bitmap? = { it.copy(Bitmap.Config.HARDWARE, false) },
) {
    private val ready = mutableStateMapOf<RegionTile, ImageBitmap>()
    private val sizes = HashMap<RegionTile, Int>()
    private val failed = HashSet<RegionTile>()
    private var wanted: List<RegionTile> = emptyList()
    private var inView: Set<RegionTile>? = null
    private var worker: Job? = null
    private var outOfMemory = false

    /** The picture's size in pixels, as it shows. */
    val picture: IntSize get() = source.size

    /** The squares decoded so far. */
    val shown: Map<RegionTile, ImageBitmap> get() = ready

    /**
     * The bytes a decoded pixel takes, for the plan: two where `RGB_565` was asked for, else four, until a region
     * comes back taking more (a picture with transparency keeps Android's usual format, a 16-bit one takes eight):
     * the page then plans again with what it really takes.
     */
    var bytesPerPixel by mutableIntStateOf(if (config == RGB_565) LOW_RAM_PIXEL_BYTES else FULL_PIXEL_BYTES)
        private set

    /** The memory the decoded squares take, as Android counts it. */
    val bytes: Long get() = sizes.values.sumOf { it.toLong() }

    /** The page now shows [tiles], most wanted first: these are decoded, and no other is started. */
    fun want(tiles: List<RegionTile>) {
        if (outOfMemory) return
        wanted = tiles
        inView = null
        dropUnwanted()
        if (worker?.isActive != true && next() != null) worker = scope.launch { decodeWanted() }
    }

    /**
     * The view moves and now shows [tiles]: of the squares asked for, only these are still started, and nothing
     * decoded goes for it, until the page says what it [want]s where the view rests.
     */
    fun narrow(tiles: List<RegionTile>) {
        inView = tiles.toSet()
    }

    /** Lets every square go and stops decoding: the picture is fitted again, its page left, or memory is short. */
    fun clear() {
        wanted = emptyList()
        inView = null
        worker?.cancel()
        worker = null
        ready.keys.toList().forEach(::release)
        failed.clear()
    }

    /** [clear], and the file is let go: the picture's page is gone. */
    fun close() {
        clear()
        source.close()
    }

    private fun next(): RegionRead? =
        nextRead(wanted) { it !in ready && it !in failed && inView?.contains(it) != false }

    private suspend fun decodeWanted() {
        var read = next()
        while (read != null) {
            val parts =
                try {
                    decode(read)
                } catch (_: OutOfMemoryError) {
                    outOfMemory = true
                    clear()
                    return
                }
            // A part that can't be decoded is not asked for again; the picture under it stays.
            if (parts == null) failed += read.tiles
            bytesPerPixel = maxOf(bytesPerPixel, parts?.first ?: 0)
            parts?.second?.forEach { (tile, square) ->
                // A square the view has left meanwhile never shows.
                if (tile in wanted) show(tile, square) else square.first.recycle()
            }
            dropUnwanted()
            read = next()
        }
    }

    /**
     * The squares of [read] with the bytes a pixel of it takes, decoded on [dispatcher]; null where it can't be
     * decoded. A read whose worker was cancelled meanwhile is thrown away by `withContext`: its squares go here.
     */
    private suspend fun decode(read: RegionRead): Pair<Int, Map<RegionTile, Pair<Bitmap, Int>>>? {
        var parts: Pair<Int, Map<RegionTile, Pair<Bitmap, Int>>>? = null
        try {
            withContext(dispatcher) {
                parts =
                    source.decode(read.rect(source.size), read.sample, config)?.let { whole ->
                        // What a pixel really takes: more than asked for where the picture has transparency or
                        // 16 bits.
                        val pixels = whole.width * whole.height
                        val perPixel = (whole.allocationByteCount + pixels - 1) / pixels
                        val cut = whole.cut(read, source.size)
                        // The budget counts what was decoded, whatever the copy in graphics memory says it takes.
                        val squares = cut.mapValues { (_, square) -> square.kept(hardware) }
                        // Cut into copies, the read itself is let go here; where it is the one square, with that.
                        if (cut.values.none { it === whole }) whole.recycle()
                        perPixel to squares
                    }
            }
        } catch (cancelled: CancellationException) {
            parts?.second?.values?.forEach { it.first.recycle() }
            throw cancelled
        }
        return parts
    }

    /** [square] shows as [tile]; what showed there before is let go. */
    private fun show(
        tile: RegionTile,
        square: Pair<Bitmap, Int>,
    ) {
        val before = ready.put(tile, square.first.asImageBitmap())?.asAndroidBitmap()
        sizes[tile] = square.second
        if (before !== square.first) before?.recycle()
    }

    /**
     * [tile]'s square no longer shows and its memory is freed now, not when the collector finds it: taken out of
     * what the page draws first, as drawing a recycled bitmap throws. The bytes it took.
     */
    private fun release(tile: RegionTile): Int {
        ready.remove(tile)?.asAndroidBitmap()?.recycle()
        return sizes.remove(tile) ?: 0
    }

    private fun dropUnwanted() {
        val keep = wanted.toSet()
        val complete = wanted.all { it in ready || it in failed }
        // Under a part that can't be decoded, what was decoded before stays: coarser, but sharper than the copy
        // at rest.
        val gaps = wanted.filter { it in failed }.map { it.rect(source.size) }
        // Over the budget, the squares no longer wanted go first, however many of the wanted ones are still missing:
        // the read to come counts too.
        val coming = next()?.tiles?.sumOf { it.bytes(source.size, bytesPerPixel) } ?: 0L
        var over = bytes + coming - budget
        // Squares outside the view go before the coarser ones still under it.
        val view = wanted.map { it.rect(source.size) }
        val unwanted = ready.keys.filterNot { it in keep }.sortedBy { view.any(it.rect(source.size)::overlaps) }
        unwanted.forEach { tile ->
            val covers = gaps.isNotEmpty() && tile.rect(source.size).let { rect -> gaps.any(rect::overlaps) }
            if (over > 0 || (complete && !covers)) {
                over -= release(tile)
            }
        }
    }
}

/**
 * This square's copy in graphics memory ([hardware]), with the square recycled, or the square itself where none can
 * be made; and the bytes the square took as decoded, read before it is let go.
 */
private fun Bitmap.kept(hardware: (Bitmap) -> Bitmap?): Pair<Bitmap, Int> {
    val bytes = allocationByteCount
    return (hardware(this)?.also { recycle() } ?: this) to bytes
}
