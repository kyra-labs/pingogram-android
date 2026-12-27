package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.unit.IntRect
import androidx.core.graphics.createBitmap
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/**
 * An indication only, on the build machine's decoder, of what a region of a long PNG costs by where it lies and how
 * the squares are grouped. It prints the numbers and asserts only that every read succeeds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionReadTimingTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** A 1080 x 12000 PNG with dark marks of a text's size on white. */
    private fun screenshot(): File {
        val bitmap = createBitmap(1080, 12000).apply { eraseColor(Color.WHITE) }
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { color = Color.DKGRAY }
        val random = Random(5)
        for (top in 20 until 11980 step 36) {
            var left = 40f
            while (left < 1040f) {
                val width = 2f + random.nextInt(14)
                val y = top + random.nextInt(8).toFloat()
                canvas.drawRect(left, y, left + width, y + 6 + random.nextInt(16), paint)
                left += width + 2 + random.nextInt(8)
            }
        }
        return folder.newFile("long.png").apply { writeBytes(bitmap.encoded(Bitmap.CompressFormat.PNG)) }
    }

    @Test
    fun `timing of region reads of a long PNG, printed, not judged`() {
        val file = screenshot()
        val source = requireNotNull(FileRegionSource.open(file.path, 1))

        fun median(vararg rects: IntRect): Double {
            val times =
                List(RUNS) {
                    val start = System.nanoTime()
                    rects.forEach { assertNotNull(source.decode(it, 1, Bitmap.Config.ARGB_8888)) }
                    (System.nanoTime() - start) / 1e6
                }
            return times.sorted()[RUNS / 2]
        }
        median(IntRect(0, 0, 1080, 512)) // Warm up.
        val cases =
            mapOf(
                "(a) row at the top" to median(IntRect(0, 0, 1080, 512)),
                "(b) row at the bottom" to median(IntRect(0, 11488, 1080, 12000)),
                "(c) three squares at the bottom, three calls" to
                    median(
                        IntRect(0, 11488, 512, 12000),
                        IntRect(512, 11488, 1024, 12000),
                        IntRect(1024, 11488, 1080, 12000),
                    ),
                "(d) two rows at the bottom, one call" to median(IntRect(0, 10976, 1080, 12000)),
                "(d) two rows at the bottom, two calls" to
                    median(IntRect(0, 10976, 1080, 11488), IntRect(0, 11488, 1080, 12000)),
            )
        println("TIMING file ${file.length()} bytes")
        cases.forEach { (name, millis) -> println("TIMING $name: ${"%.1f".format(millis)} ms") }
        source.close()
    }

    private companion object {
        const val RUNS = 5
    }
}
