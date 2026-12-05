package dev.kyralabs.pingogram.core.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * A [width] × [height] JPEG in [folder]: a sky-to-ground gradient under thin stripes of four colors, a few pixels wide
 * and apart, so a column drawn even a fraction of a pixel off shows.
 */
internal fun stripedPhoto(
    folder: File,
    width: Int,
    height: Int,
): File {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawPaint(
        Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), SKY, GROUND, Shader.TileMode.CLAMP)
        },
    )
    val stripe = Paint()
    var x = 0
    var index = 0
    while (x < width) {
        stripe.color = STRIPES[index % STRIPES.size]
        val stripeWidth = STRIPE_MIN + index % STRIPE_WIDTHS
        canvas.drawRect(x.toFloat(), 0f, (x + stripeWidth).toFloat(), height.toFloat(), stripe)
        x += STRIPE_STEP + index % STRIPE_GAPS
        index++
    }
    return File(folder, "photo-$width-$height.jpg").also { file ->
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }
}

/** The largest difference of any red, green or blue level (0 to 255) between [a] and [b]. */
internal fun levelDifference(
    a: Int,
    b: Int,
): Int =
    max(
        abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
        max(
            abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
            abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
        ),
    )

private const val SKY = 0xFF6FA8DC.toInt()
private const val GROUND = 0xFFE6B87A.toInt()
private val STRIPES = intArrayOf(0x80FF0000.toInt(), 0x8000FF00.toInt(), 0x800000FF.toInt(), 0x80FFFFFF.toInt())
private const val STRIPE_MIN = 3
private const val STRIPE_WIDTHS = 5
private const val STRIPE_STEP = 7
private const val STRIPE_GAPS = 3
private const val JPEG_QUALITY = 90
