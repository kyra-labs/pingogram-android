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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.compose.asPainter
import coil3.decode.DataSource
import coil3.request.SuccessResult
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.region.SteppedDispatcher
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.MAX_SCALE
import dev.kyralabs.pingogram.feature.media.ui.zoom.PictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [MediaPage] with a picture sent as a file: when it asks for the full file, and how far the page then zooms. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
@OptIn(ExperimentalCoilApi::class)
class FilePicturePageTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val reading = StandardTestDispatcher()
    private var files by mutableStateOf(persistentMapOf<Int, FileState>())
    private var reads = 0
    private val asked = mutableListOf<Int>()
    private val zoom = ZoomState()
    private val regionReads = SteppedDispatcher()
    private var readSize = IntSize(1080, 12_000)

    private val recorder = loadedAs(IntSize(9, 100))

    /** Answers as a load from disk does, which the page fades in. */
    private val fromDisk = fromDisk(IntSize(9, 100))

    /** A picture of [shape], the file's own unless it shows turned. */
    private fun loadedAs(shape: IntSize) =
        AsyncImagePreviewHandler { request ->
            (request.data as? TdlibFileImage)?.let { asked += it.fileId }
            createBitmap(shape.width, shape.height).asImage()
        }

    private fun fromDisk(shape: IntSize) =
        AsyncImagePreviewHandler { _, request ->
            (request.data as? TdlibFileImage)?.let { asked += it.fileId }
            val image = createBitmap(shape.width, shape.height).apply { eraseColor(PICTURE_COLOR) }.asImage()
            val result = SuccessResult(image, request, dataSource = DataSource.DISK)
            AsyncImagePainter.State.Success(image.asPainter(request.context), result)
        }

    private fun show(
        media: ViewerMedia.Image,
        handler: AsyncImagePreviewHandler = recorder,
    ) {
        val item = MediaItem(1, media, UiText.Plain("Ada"), "today", MediaFixtures.text(""), isHidden = false)
        val sizes =
            PictureSizes(reading) {
                reads++
                readSize
            }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides handler,
                LocalPictureSizes provides sizes,
                LocalRegionReads provides regionReads,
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

    private fun downloaded(fileId: Int) = persistentMapOf<Int, FileState>(fileId to FileState.Downloaded("p", 1))

    private fun finishReading() {
        reading.scheduler.runCurrent()
        composeRule.waitForIdle()
    }

    @Test
    fun `a downloaded file picture is asked for only once its size was read`() {
        files = downloaded(FILE_PICTURE_ID)
        show(filePicture())
        assertFalse("asked before the size was read: $asked", FILE_PICTURE_ID in asked)

        finishReading()

        assertTrue("never asked: $asked", FILE_PICTURE_ID in asked)
        assertEquals(10.26f, requireNotNull(zoom.bounds).maxScale, DELTA)
        assertEquals(5.13f, requireNotNull(zoom.bounds).doubleTapScale, DELTA)
    }

    @Test
    fun `a file picture not on the device is asked for at once, which downloads it`() {
        files = persistentMapOf(FILE_PICTURE_ID to FileState.NotDownloaded(4_000_000, canBeDownloaded = true))
        show(filePicture())

        assertTrue("never asked: $asked", FILE_PICTURE_ID in asked)
        assertEquals(0, reads)
    }

    @Test
    fun `a photo sent as a photo is asked for at once, without reading its file`() {
        val photo = MediaFixtures.photoContent(1).toViewerMedia() as ViewerMedia.Image
        files = downloaded(photo.fileId)
        show(photo)

        assertTrue("never asked: $asked", photo.fileId in asked)
        assertEquals(0, reads)
    }

    /** A pixel of the picture above the page's center, where the download indicator is not. */
    private fun picturePixel(): Int {
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 4)
    }

    private fun frames(count: Int) = repeat(count) { composeRule.mainClock.advanceTimeByFrame() }

    @Test
    fun `a file picture that began to fade in stays when its download is reported`() {
        composeRule.mainClock.autoAdvance = false
        files = persistentMapOf(FILE_PICTURE_ID to FileState.NotDownloaded(4_000_000, canBeDownloaded = true))
        show(filePicture(), fromDisk)
        val under = picturePixel()
        var frames = 0
        while (picturePixel() == under && frames++ < MOST_FRAMES) frames(1)
        val fading = picturePixel()
        assertNotEquals("never began to show", under, fading)
        assertNotEquals("faded in all at once", PICTURE_COLOR, fading)

        files = downloaded(FILE_PICTURE_ID)
        frames(2)

        assertEquals("never read", IntSize.Zero, zoom.bounds?.pixels)
        assertNotEquals("taken away while its size is read", under, picturePixel())

        finishReading()
        frames(MOST_FRAMES)

        assertEquals("asked again: $asked", 1, asked.count { it == FILE_PICTURE_ID })
        assertEquals(PICTURE_COLOR, picturePixel())
    }

    private fun zoomIn() {
        composeRule.runOnIdle { zoom.transform(Offset.Zero, ZOOMED, Offset.Zero) }
        composeRule.waitForIdle()
    }

    @Test
    fun `a picture at rest that is turned is fitted as it shows, with its size unknown and no regions`() {
        readSize = IntSize(300, 400)
        files = downloaded(FILE_PICTURE_ID)
        show(filePicture(), fromDisk(IntSize(400, 300)))

        finishReading()

        val bounds = requireNotNull(zoom.bounds)
        assertEquals(IntSize.Zero, bounds.pixels)
        assertEquals(1080f, bounds.content.width, 1f)
        assertEquals(810f, bounds.content.height, 1f)
        assertEquals(MAX_SCALE, bounds.maxScale, DELTA)

        zoomIn()

        assertTrue(zoom.isZoomed)
        assertFalse("the file was opened for regions", regionReads.step())
    }

    @Test
    fun `a picture at rest in the shape read keeps the real size and opens its file for regions`() {
        readSize = IntSize(300, 400)
        files = downloaded(FILE_PICTURE_ID)
        show(filePicture(), fromDisk(IntSize(150, 200)))

        finishReading()

        assertEquals(readSize, zoom.bounds?.pixels)

        zoomIn()

        assertTrue("the file was not opened for regions", regionReads.step())
    }

    private companion object {
        const val DELTA = 0.01f
        const val ZOOMED = 3f
        const val MOST_FRAMES = 120
        val PICTURE_COLOR = Color(0xFFE53935).toArgb()
    }
}
