package dev.kyralabs.pingogram.feature.media.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.core.graphics.scale
import dev.kyralabs.pingogram.feature.media.ui.region.SteppedDispatcher
import dev.kyralabs.pingogram.feature.media.ui.region.encoded
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.collections.immutable.persistentMapOf
import java.io.File

/** A page with a PNG sent as a file over the viewer's black, at rest from a copy a third of its size. */
internal class TransparentPicturePage(
    private val rule: ComposeContentTestRule,
) {
    val decoding = SteppedDispatcher()
    val zoom = ZoomState()

    fun show(
        picture: Bitmap,
        file: File,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
    ) {
        file.writeBytes(picture.encoded(Bitmap.CompressFormat.PNG))
        val atRest = BitmapFactory.decodeFile(file.path).scale(picture.width / SMALLER, picture.height / SMALLER)
        val files = persistentMapOf(FILE_PICTURE_ID to onDevice(file))
        rule.setContent {
            ScreenshotTheme(variant) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ZoomablePage(filePicture(), files, zoom, decoding, atRest)
                }
            }
        }
        rule.waitForIdle()
    }

    /** Zooms in on the middle; its squares wait for [settle]. */
    fun zoomIn() {
        rule.runOnIdle { zoom.transform(Offset.Zero, ZOOMED, Offset.Zero) }
        frames()
    }

    /** Frames and reads until the zoomed view has all it asks for; how many reads that took. */
    fun settle(): Int {
        var reads = 0
        var rounds = 0
        do {
            val before = reads
            while (decoding.step()) reads++
            frames()
            check(rounds++ < MOST_ROUNDS) { "never settled" }
        } while (reads != before)
        return reads
    }

    private fun frames() {
        repeat(SETTLING) { rule.mainClock.advanceTimeByFrame() }
        rule.waitForIdle()
    }

    private companion object {
        const val SMALLER = 3
        const val ZOOMED = 3f
        const val SETTLING = 6
        const val MOST_ROUNDS = 60
    }
}
