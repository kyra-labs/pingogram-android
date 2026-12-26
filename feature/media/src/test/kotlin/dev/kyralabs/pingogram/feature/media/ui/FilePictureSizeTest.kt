package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.MAX_SCALE
import dev.kyralabs.pingogram.feature.media.ui.zoom.PictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The page's bounds for a picture sent as a file, before and after its file's size was read (faked here). */
@RunWith(RobolectricTestRunner::class)
class FilePictureSizeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val reading = StandardTestDispatcher()
    private var files by mutableStateOf(persistentMapOf<Int, FileState>())
    private var real = REAL
    private var reads = 0
    private lateinit var bounds: ZoomBounds
    private var awaits = false

    private fun show(media: ViewerMedia.Image) {
        val sizes =
            PictureSizes(reading) {
                reads++
                real
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalPictureSizes provides sizes) {
                bounds = rememberPageBounds(media, files, PAGE)
                awaits = awaitsPictureSize(media, files)
            }
        }
        composeRule.waitForIdle()
    }

    private fun downloaded(fileId: Int) {
        files = persistentMapOf(fileId to FileState.Downloaded("picture", 4_000_000))
        composeRule.waitForIdle()
    }

    private fun finishReading() {
        reading.scheduler.runCurrent()
        composeRule.waitForIdle()
    }

    private fun assertThumbnailShape() {
        // The shape the viewer makes of the thumbnail's, in whole pixels.
        val shape = filePicture()
        assertEquals(fittedSize(shape.width, shape.height, PAGE), bounds.content)
        // Filling the width of the thumbnail's shape takes a little over five times, but its real size is not known.
        assertEquals(MAX_SCALE, bounds.doubleTapScale)
        assertEquals(MAX_SCALE, bounds.maxScale)
    }

    @Test
    fun `a file not downloaded yet has its thumbnail's shape and limit, and is not read`() {
        files = persistentMapOf(FILE to FileState.NotDownloaded(4_000_000, canBeDownloaded = true))
        show(filePicture())
        finishReading()

        assertThumbnailShape()
        assertFalse(awaits)
        assertEquals(0, reads)
    }

    @Test
    fun `a downloaded file is awaited while read, then gives the page its own shape and limit`() {
        show(filePicture())
        downloaded(FILE)
        assertTrue(awaits)
        assertThumbnailShape()

        finishReading()

        assertFalse(awaits)
        assertEquals(fittedSize(REAL.width, REAL.height, PAGE), bounds.content)
        assertEquals(5.13f, bounds.doubleTapScale, DELTA)
        assertEquals(10.26f, bounds.maxScale, DELTA)
    }

    @Test
    fun `a file that can't be read keeps the thumbnail's shape`() {
        real = IntSize.Zero
        show(filePicture())
        downloaded(FILE)

        finishReading()
        // A failed read is not kept: what waits for the picture reads for itself, after what shapes the page.
        finishReading()

        assertEquals(2, reads)
        assertFalse(awaits)
        assertThumbnailShape()
    }

    @Test
    fun `a file is read once, though the page asks for its shape and waits for it`() {
        show(filePicture())
        downloaded(FILE)

        finishReading()

        assertEquals(1, reads)
    }

    @Test
    fun `a photo sent as a photo has its own size, and its file is not read`() {
        val photo = MediaFixtures.photoContent(1).toViewerMedia() as ViewerMedia.Image
        show(photo)
        downloaded(photo.fileId)
        finishReading()

        assertEquals(fittedSize(1280, 960, PAGE), bounds.content)
        assertFalse(awaits)
        assertEquals(0, reads)
    }

    private companion object {
        val PAGE = Size(1080f, 2340f)
        val REAL = IntSize(1080, 12_000)
        const val FILE = FILE_PICTURE_ID
        const val DELTA = 0.05f
    }
}
