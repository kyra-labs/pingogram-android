package dev.kyralabs.pingogram.feature.media.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.media.ui.region.SteppedDispatcher
import dev.kyralabs.pingogram.feature.media.ui.region.encoded
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Golden of a tall picture of text sent as a file, zoomed in to fill the width: its lines are read from the file,
 * sharp, though the picture at rest under them is a small copy.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZoomedFilePictureScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val decoding = SteppedDispatcher()
    private val zoom = ZoomState()

    /** A page of numbered lines of text, dark on light, opaque as a screenshot is. */
    private fun page(): Bitmap {
        val bitmap = createBitmap(WIDTH, HEIGHT)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = TEXT_SIZE }
        paint.color = Color.DKGRAY
        for (line in 1..HEIGHT / LINE - 1) {
            val number = line.toString().padStart(3, '0')
            canvas.drawText("Line $number The quick brown fox jumps over the lazy dog", MARGIN, line * LINE * 1f, paint)
        }
        bitmap.setHasAlpha(false)
        return bitmap
    }

    /** Frames and reads until the zoomed view has all it asks for. */
    private fun settle() {
        var rounds = 0
        var ran: Boolean
        do {
            repeat(SETTLING) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.waitForIdle()
            ran = false
            while (decoding.step()) ran = true
            composeRule.waitForIdle()
            check(rounds++ < MOST_ROUNDS) { "never settled" }
        } while (ran)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun zoomed() {
        val file = folder.newFile("page.png").apply { writeBytes(page().encoded(Bitmap.CompressFormat.PNG)) }
        val atRest = BitmapFactory.decodeFile(file.path).scale(WIDTH / SMALLER, HEIGHT / SMALLER)
        val files = persistentMapOf(FILE_PICTURE_ID to onDevice(file))
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                ZoomablePage(filePicture(), files, zoom, decoding, atRest)
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            zoom.transform(Offset.Zero, requireNotNull(zoom.bounds).doubleTapScale, Offset.Zero)
        }
        settle()

        captureScreenRoboImage(goldenPath(javaClass, "zoomed"))
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 6000
        const val SMALLER = 3
        const val LINE = 64
        const val TEXT_SIZE = 40f
        const val MARGIN = 24f
        const val SETTLING = 6
        const val MOST_ROUNDS = 60
    }
}
