// Lint's warning is about the platform class before Android 7; minSdk is 26, and the AndroidX one is not a
// dependency of this project.
@file:Suppress("ExifInterface")

package dev.kyralabs.pingogram.feature.media.ui.zoom

import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The real size of picture files on the device, as they show: read from the file's header only, turned as its EXIF
 * orientation says, off the main thread ([of]), and kept so a page that comes back has it at once ([known]).
 * [IntSize.Zero] for a file that can't be read as a picture.
 */
internal class PictureSizes(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val read: (path: String) -> IntSize = ::readPictureSize,
) {
    private val sizes = LruCache<String, IntSize>(KEPT_SIZES)
    private val reading = Mutex()

    /** The size of the file at [path] if it was read before. */
    fun known(path: String): IntSize? = sizes.get(path)

    /** The size of the file at [path], read once, also when two ask at the same time. */
    suspend fun of(path: String): IntSize =
        known(path) ?: reading.withLock {
            known(path) ?: withContext(dispatcher) { read(path) }.also { sizes.put(path, it) }
        }

    private companion object {
        /** More than the pages a viewer holds at once; a size is two numbers. */
        const val KEPT_SIZES = 64
    }
}

/** The viewer's [PictureSizes]. */
internal val LocalPictureSizes = staticCompositionLocalOf { PictureSizes() }

/** The size of the picture file at [path] as it shows; [IntSize.Zero] if Android can't read it. Blocking. */
internal fun readPictureSize(path: String): IntSize {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return IntSize.Zero
    val orientation =
        try {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
    return orientedSize(bounds.outWidth, bounds.outHeight, orientation)
}

/** [width] × [height] as stored, turned as EXIF [orientation] says: the sides swap for a quarter turn. */
internal fun orientedSize(
    width: Int,
    height: Int,
    orientation: Int,
): IntSize =
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
        -> IntSize(height, width)

        else -> IntSize(width, height)
    }
