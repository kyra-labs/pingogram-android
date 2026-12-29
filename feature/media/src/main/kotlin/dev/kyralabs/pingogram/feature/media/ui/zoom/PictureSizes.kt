package dev.kyralabs.pingogram.feature.media.ui.zoom

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs

/**
 * The real size of picture files on the device, as they show: read from the file's header only, turned as its EXIF
 * orientation says, off the main thread ([of]), and kept so a page that comes back has it at once ([known]).
 * [IntSize.Zero] for a file that can't be read as a picture, which is not kept: the next page reads it again. Kept
 * by the file and its path together: after the storage was cleared, another file can be saved under the same path.
 */
internal class PictureSizes(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val read: (path: String) -> IntSize = ::readPictureSize,
) {
    private val sizes = LruCache<Pair<Int, String>, IntSize>(KEPT_SIZES)
    private val reading = Mutex()
    private val decoded = LruCache<Int, IntSize>(KEPT_SIZES)
    private val otherShapes = mutableStateMapOf<Int, IntSize>()

    /** The size of file [fileId] at [path] if it was read before. */
    fun known(
        fileId: Int,
        path: String,
    ): IntSize? = sizes.get(fileId to path)

    /** The size of file [fileId] at [path], read once, also when two ask at the same time. */
    suspend fun of(
        fileId: Int,
        path: String,
    ): IntSize =
        known(fileId, path) ?: reading.withLock {
            known(fileId, path) ?: withContext(dispatcher) { read(path) }.also {
                if (it != IntSize.Zero) sizes.put(fileId to path, it)
                decoded.get(fileId)?.let { shown -> compare(fileId, it, shown) }
            }
        }

    /** Whether a file is at [path]: the storage may have been cleared since it was downloaded. */
    suspend fun isOnDevice(path: String): Boolean = withContext(dispatcher) { File(path).isFile }

    /** The image loader decoded file [fileId]'s picture at [size], turned as this phone's decoder turns it. */
    fun decoded(
        fileId: Int,
        size: IntSize,
    ) {
        decoded.put(fileId, size)
        val read =
            sizes
                .snapshot()
                .entries
                .firstOrNull { it.key.first == fileId }
                ?.value
        if (read != null) compare(fileId, read, size)
    }

    /**
     * The shape file [fileId]'s picture shows in where that is another than the size read from it: this phone's
     * decoder turns it otherwise (a newer PNG decoder turns by EXIF, the older one does not). Its page then fits
     * the picture as it shows and decodes no regions, which would be turned as the size was. Null where they agree.
     */
    fun shapeAtRest(fileId: Int): IntSize? = otherShapes[fileId]

    private fun compare(
        fileId: Int,
        read: IntSize,
        shown: IntSize,
    ) {
        val across = read.width.toLong() * shown.height
        val along = read.height.toLong() * shown.width
        val same = read == IntSize.Zero || abs(across - along) <= maxOf(across, along) * SHAPE_TOLERANCE
        if (same) otherShapes.remove(fileId) else otherShapes[fileId] = shown
    }

    private companion object {
        /** More than the pages a viewer holds at once; a size is two numbers. */
        const val KEPT_SIZES = 64

        /** How far two sizes' shapes may differ and count as one: a picture decoded smaller has rounded sides. */
        const val SHAPE_TOLERANCE = 0.05f
    }
}

/** The viewer's [PictureSizes]. */
internal val LocalPictureSizes = staticCompositionLocalOf { PictureSizes() }

/**
 * The size of the picture file at [path] as it shows; [IntSize.Zero] if Android can't read it. Blocking. Turned as
 * [shownOrientation] says, with the file's EXIF orientation from [orientation].
 */
internal fun readPictureSize(
    path: String,
    orientation: (path: String) -> Int = ::readExifOrientation,
): IntSize {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return IntSize.Zero
    return orientedSize(bounds.outWidth, bounds.outHeight, shownOrientation(bounds.outMimeType) { orientation(path) })
}

/** The EXIF orientation the picture file at [path] shows with ([shownOrientation]). Blocking. */
internal fun readPictureOrientation(
    path: String,
    orientation: (path: String) -> Int = ::readExifOrientation,
): Int {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    return shownOrientation(bounds.outMimeType) { orientation(path) }
}

/**
 * The orientation a picture of [mimeType] shows with, [read] from its EXIF: only for the formats the image loader
 * turns (JPEG, WebP, HEIF; not PNG), so the size, the regions and the picture at rest agree. Normal where it can't
 * be read: the file comes from other people, and a reader may throw on a damaged one.
 */
@Suppress("TooGenericExceptionCaught") // A reader of a damaged file may throw any RuntimeException.
internal fun shownOrientation(
    mimeType: String?,
    read: () -> Int,
): Int =
    try {
        if (mimeType in TURNED_TYPES) read() else ExifInterface.ORIENTATION_NORMAL
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    } catch (_: RuntimeException) {
        ExifInterface.ORIENTATION_NORMAL
    }

/** The picture formats the image loader turns as their EXIF orientation says. */
private val TURNED_TYPES = setOf("image/jpeg", "image/webp", "image/heic", "image/heif")

/** The EXIF orientation of the file at [path], read as the image loader reads it; throws for no file. Blocking. */
internal fun readExifOrientation(path: String): Int =
    ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)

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
