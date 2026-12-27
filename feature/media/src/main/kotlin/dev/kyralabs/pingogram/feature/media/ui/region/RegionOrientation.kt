package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface

// A file stores its pixels as the camera's sensor read them and says in EXIF how to turn them; a region decoder
// reads the stored pixels. These map between the picture as it shows and as it is stored; pure but for the bitmap.

/** [stored] as it shows under EXIF [orientation]: the sides swap for a quarter turn. */
internal fun orientedSize(
    stored: IntSize,
    orientation: Int,
): IntSize = if (orientation.isQuarterTurn) IntSize(stored.height, stored.width) else stored

/**
 * Where [rect] of a picture that shows as [shown] pixels lies in the stored pixels, under EXIF [orientation]: the
 * turn and the mirroring undone.
 */
internal fun storedRect(
    rect: IntRect,
    shown: IntSize,
    orientation: Int,
): IntRect {
    val (w, h) = shown
    return when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> IntRect(w - rect.right, rect.top, w - rect.left, rect.bottom)
        ExifInterface.ORIENTATION_ROTATE_180 -> IntRect(w - rect.right, h - rect.bottom, w - rect.left, h - rect.top)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> IntRect(rect.left, h - rect.bottom, rect.right, h - rect.top)
        ExifInterface.ORIENTATION_TRANSPOSE -> IntRect(rect.top, rect.left, rect.bottom, rect.right)
        ExifInterface.ORIENTATION_ROTATE_90 -> IntRect(rect.top, w - rect.right, rect.bottom, w - rect.left)
        ExifInterface.ORIENTATION_TRANSVERSE -> IntRect(h - rect.bottom, w - rect.right, h - rect.top, w - rect.left)
        ExifInterface.ORIENTATION_ROTATE_270 -> IntRect(h - rect.bottom, rect.left, h - rect.top, rect.right)
        else -> rect
    }
}

/** These stored pixels as they show under EXIF [orientation]; this bitmap itself where nothing turns. */
internal fun Bitmap.oriented(orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(HALF_TURN)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> matrix.apply { setRotate(QUARTER_TURN) }.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(QUARTER_TURN)
        ExifInterface.ORIENTATION_TRANSVERSE -> matrix.apply { setRotate(-QUARTER_TURN) }.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-QUARTER_TURN)
        else -> return this
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true).also { if (it !== this) recycle() }
}

private val Int.isQuarterTurn: Boolean
    get() =
        this == ExifInterface.ORIENTATION_ROTATE_90 ||
            this == ExifInterface.ORIENTATION_ROTATE_270 ||
            this == ExifInterface.ORIENTATION_TRANSPOSE ||
            this == ExifInterface.ORIENTATION_TRANSVERSE

private const val QUARTER_TURN = 90f
private const val HALF_TURN = 180f
