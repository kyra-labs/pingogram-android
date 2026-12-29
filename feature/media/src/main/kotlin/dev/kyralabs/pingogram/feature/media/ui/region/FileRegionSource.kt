package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.orientedSize
import java.io.File
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The file at a path through Android's `BitmapRegionDecoder`, which reads JPEG, PNG, WebP and HEIF in parts; one
 * decode at a time, as the decoder allows.
 */
internal class FileRegionSource private constructor(
    private val decoder: BitmapRegionDecoder,
    private val orientation: Int,
) : RegionSource {
    private val stored = IntSize(decoder.width, decoder.height)
    private val lock = ReentrantLock()

    @Volatile private var closed = false

    override val size: IntSize = orientedSize(stored.width, stored.height, orientation)

    override fun decode(
        rect: IntRect,
        sample: Int,
        config: Bitmap.Config,
    ): Bitmap? {
        val part = storedRect(rect, size, orientation)
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = config
            }
        val decoded =
            lock.withLock {
                try {
                    if (closed || decoder.isRecycled) null else decoder.decodeRegion(part.toAndroidRect(), options)
                } catch (_: IllegalArgumentException) {
                    // A rectangle outside the picture: the file is not what its header said.
                    null
                }
            }
        // Closed meanwhile: close() found the decoder busy and left it to this decode.
        if (closed) recycleIfFree()
        return decoded?.oriented(orientation)
    }

    override fun close() {
        closed = true
        recycleIfFree()
    }

    /** Lets the file go unless a region is being decoded; that decode then does it as it ends. Never waits. */
    private fun recycleIfFree() {
        if (lock.tryLock()) {
            try {
                if (!decoder.isRecycled) decoder.recycle()
            } finally {
                lock.unlock()
            }
        }
    }

    companion object {
        /**
         * The picture file at [path], which shows turned as EXIF [orientation] says, or null where it can't be decoded
         * in parts (a GIF, a BMP, a damaged file).
         */
        fun open(
            path: String,
            orientation: Int,
        ): FileRegionSource? =
            try {
                // Through a descriptor Android maps the file; given a path it copies the whole encoded file into
                // memory for as long as the decoder lives. The mapping outlives the descriptor and a deleted file.
                val decoder =
                    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            BitmapRegionDecoder.newInstance(file)
                        } else {
                            @Suppress("DEPRECATION") // The overload without isShareable exists from Android 12 only.
                            BitmapRegionDecoder.newInstance(file.fileDescriptor, false)
                        }
                    }
                FileRegionSource(decoder, orientation)
            } catch (_: IOException) {
                null
            }
    }
}
