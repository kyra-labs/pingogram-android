package dev.kyralabs.pingogram.ui

import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage

/** What this node draws, one color for each pixel. */
internal fun SemanticsNodeInteraction.pixels(): IntArray {
    val image = captureToImage().asAndroidBitmap()
    return IntArray(image.width * image.height).also {
        image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
    }
}

/** Most of what this node draws is of a warm wallpaper's scheme; the app's own is blue. */
internal fun SemanticsNodeInteraction.isWarm(): Boolean =
    pixels().let { pixels -> pixels.count { Color.red(it) > Color.blue(it) } > pixels.size / 2 }
