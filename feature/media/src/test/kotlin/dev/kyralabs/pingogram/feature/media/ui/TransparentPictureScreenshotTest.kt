package dev.kyralabs.pingogram.feature.media.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.createBitmap
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Goldens of a dark and a white drawing without a background, sent as files: on light checks, at rest and zoomed. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransparentPictureScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val page by lazy { TransparentPicturePage(composeRule) }

    /** Lines and a word in [ink], and a disc of it at half strength, on nothing. */
    private fun drawing(ink: Int): Bitmap {
        val bitmap = createBitmap(SIDE, SIDE)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        paint.alpha = HALF
        canvas.drawCircle(SIDE * 0.5f, SIDE * 0.42f, SIDE * 0.2f, paint)
        paint.alpha = OPAQUE
        paint.textSize = SIDE * 0.14f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Drawing", SIDE * 0.5f, SIDE * 0.84f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = SIDE * 0.02f
        canvas.drawCircle(SIDE * 0.5f, SIDE * 0.42f, SIDE * 0.3f, paint)
        canvas.drawLine(SIDE * 0.1f, SIDE * 0.92f, SIDE * 0.9f, SIDE * 0.92f, paint)
        return bitmap
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureAtRestAndZoomed(
        ink: Int,
        name: String,
    ) {
        page.show(drawing(ink), folder.newFile("$name.png"))
        captureScreenRoboImage(goldenPath(javaClass, name))

        page.zoomIn()
        page.settle()
        captureScreenRoboImage(goldenPath(javaClass, "${name}Zoomed"))
    }

    @Test
    fun dark() = captureAtRestAndZoomed(DARK_INK, "dark")

    @Test
    fun white() = captureAtRestAndZoomed(Color.WHITE, "white")

    private companion object {
        const val SIDE = 1200
        const val HALF = 0x80
        const val OPAQUE = 0xFF
        const val DARK_INK = 0xFF202124.toInt()
    }
}
