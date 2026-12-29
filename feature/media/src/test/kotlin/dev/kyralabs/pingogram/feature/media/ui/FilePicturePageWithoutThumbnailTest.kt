package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.region.SteppedDispatcher
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.PictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import kotlin.random.Random

/** [MediaPage] with a picture sent as a file that came without a thumbnail: no shape until its file was read. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoilApi::class)
class FilePicturePageWithoutThumbnailTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val reading = StandardTestDispatcher()
    private var files by mutableStateOf(persistentMapOf<Int, FileState>())
    private val asked = mutableListOf<Int>()
    private val zoom = ZoomState()

    private val handler =
        AsyncImagePreviewHandler { request ->
            (request.data as? TdlibFileImage)?.let { asked += it.fileId }
            createBitmap(72, 1000).asImage()
        }

    private val media: ViewerMedia.Image =
        MessageContent
            .Document(
                Document("long.png", "image/png", null, null, FileRef(FILE_PICTURE_ID, 4_000_000)),
                MediaFixtures.text(""),
            ).toViewerMedia() as ViewerMedia.Image

    /** A first composition with nothing known of the file, as after the process was killed. */
    private fun show(lowRam: Boolean = false) {
        val item = MediaItem(1, media, UiText.Plain("Ada"), "today", MediaFixtures.text(""), isHidden = false)
        val sizes = PictureSizes(reading)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides handler,
                LocalPictureSizes provides sizes,
                LocalRegionReads provides SteppedDispatcher(),
                LocalLowRamDevice provides lowRam,
            ) {
                PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                    Box(Modifier.requiredSize(360.dp, 780.dp)) {
                        MediaPage(item, files, null, onTap = {}, onPlay = {}, videoSurface = {}, zoom = zoom)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun finishReading() {
        repeat(READS) {
            reading.scheduler.runCurrent()
            composeRule.waitForIdle()
        }
    }

    private fun download(file: File) {
        files = persistentMapOf(FILE_PICTURE_ID to onDevice(file))
        composeRule.waitForIdle()
    }

    private fun longPicture(): File = folder.newFile("long.png").apply { writeBytes(pngHeader(1440, 20_000)) }

    private fun noise(): File = folder.newFile("broken.png").apply { writeBytes(Random(7).nextBytes(4_096)) }

    /** Fitted in the page, which stands for no shape: the whole page, with its own size unknown. */
    private fun assertNoShape() {
        val bounds = requireNotNull(zoom.bounds)
        assertEquals(bounds.container, bounds.content)
        assertTrue("asked without a shape: $asked", asked.isEmpty())
    }

    private fun assertRealShape() {
        val bounds = requireNotNull(zoom.bounds)
        assertEquals(168.48f, bounds.content.width, DELTA)
        assertEquals(2340f, bounds.content.height, DELTA)
        assertEquals(17.09f, bounds.maxScale, DELTA)
        assertEquals(6.41f, bounds.doubleTapScale, DELTA)
        assertTrue("never asked: $asked", FILE_PICTURE_ID in asked)
    }

    private fun assertNothingUntilDownloadedThenTheRealShape() {
        finishReading()
        assertNoShape()

        files = persistentMapOf(FILE_PICTURE_ID to FileState.Downloading(1, 4_000_000, isActive = true))
        finishReading()
        assertNoShape()

        download(longPicture())
        finishReading()

        assertRealShape()
    }

    @Test
    fun `from a cold start without the file, the page waits, then takes the downloaded picture's shape`() {
        show()

        assertNothingUntilDownloadedThenTheRealShape()
        composeRule.onNodeWithText("This photo can't be shown").assertDoesNotExist()
    }

    @Test
    fun `on a low-RAM phone the page waits for the file too, then takes its shape`() {
        show(lowRam = true)

        assertNothingUntilDownloadedThenTheRealShape()
    }

    @Test
    fun `a broken file leaves the page without a shape, asks for no picture, and says so`() {
        show()
        download(noise())
        finishReading()

        assertNoShape()
        composeRule.onNodeWithText("This photo can't be shown").assertExists()
        composeRule.runOnIdle { zoom.transform(Offset.Zero, 3f, Offset.Zero) }
        finishReading()
        assertNoShape()
    }

    @Test
    fun `on a low-RAM phone a broken file asks for no picture either`() {
        show(lowRam = true)
        download(noise())
        finishReading()

        assertNoShape()
    }

    /** A PNG whose header says [width] by [height], with no pixels: all a read of the size needs. */
    private fun pngHeader(
        width: Int,
        height: Int,
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)

        fun chunk(
            type: String,
            data: ByteArray,
        ) {
            val body = type.toByteArray(Charsets.US_ASCII) + data
            out.writeInt(data.size)
            out.write(body)
            out.writeInt(CRC32().apply { update(body) }.value.toInt())
        }
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val header = ByteArrayOutputStream()
        DataOutputStream(header).apply {
            writeInt(width)
            writeInt(height)
            // Eight bits of RGB, the usual compression and filter, not interlaced.
            write(byteArrayOf(8, 2, 0, 0, 0))
        }
        chunk("IHDR", header.toByteArray())
        chunk("IDAT", ByteArray(0))
        chunk("IEND", ByteArray(0))
        return bytes.toByteArray()
    }

    private companion object {
        const val DELTA = 0.01f

        /** More than the reads a page starts: its shape's, and a failed one's again. */
        const val READS = 3
    }
}
