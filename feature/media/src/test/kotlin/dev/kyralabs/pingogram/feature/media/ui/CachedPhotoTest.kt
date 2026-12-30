package dev.kyralabs.pingogram.feature.media.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.createBitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.memory.MemoryCache
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A photo the conversation already decoded shows in the viewer's first frame, at full opacity, while its full size
 * still decodes: here it never finishes ([PendingFetcher]), so all that shows comes from Coil's memory cache, but for
 * the files [onDevice].
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@OptIn(DelicateCoilApi::class)
class CachedPhotoTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = RuntimeEnvironment.getApplication()
    private val memoryCache = MemoryCache.Builder().maxSizeBytes(MEMORY_BYTES).build()

    /** The files that load, in [LOADED_COLOR]. */
    private val onDevice = mutableSetOf<Int>()

    @Before
    fun setUp() {
        val loader =
            ImageLoader
                .Builder(context)
                .memoryCache { memoryCache }
                .components {
                    add(TdlibFileImageKeyer())
                    add(PendingFetcher.Factory(onDevice))
                }.build()
        SingletonImageLoader.setUnsafe(loader)
    }

    @After
    fun tearDown() = SingletonImageLoader.reset()

    @Test
    fun `the bubble's copy of the full size shows at full opacity from the first frame`() {
        decoded(FULL_FILE_ID, width = 1280, height = 960)

        showViewer(MediaPreviewData.photo)

        assertEquals(CACHED_COLOR, centerPixel())
    }

    @Test
    fun `a smaller size in memory shows before the viewer knows which files are on the device`() {
        decoded(PREVIEW_FILE_ID, width = 320, height = 240)

        showViewer(MediaPreviewData.photo.copy(files = persistentMapOf()))

        assertEquals(CACHED_COLOR, centerPixel())
    }

    @Test
    fun `the bubble's thumbnail of a picture sent as a file shows from the first frame`() {
        decoded(FILE_PICTURE_THUMBNAIL_ID, width = 13, height = 144)

        showViewer(filePictureState(FILE_PICTURE_ID))

        assertEquals(CACHED_COLOR, centerPixel())
    }

    @Test
    fun `the thumbnail itself takes the place of the bubble's small copy while the file is decoded`() {
        decoded(FILE_PICTURE_THUMBNAIL_ID, width = 13, height = 144)
        onDevice += FILE_PICTURE_THUMBNAIL_ID

        showViewer(filePictureState(FILE_PICTURE_ID, FILE_PICTURE_THUMBNAIL_ID))

        composeRule.waitUntil(WAIT_MILLIS) { centerPixel() == LOADED_COLOR }
    }

    /** The viewer on [filePicture], with the files [downloaded] on the device. */
    private fun filePictureState(vararg downloaded: Int): MediaViewerUiState.Content {
        val photo = MediaPreviewData.photo
        return photo.copy(
            items = persistentListOf(photo.items.first().copy(media = filePicture())),
            count = null,
            files = downloaded.associateWith { FileState.Downloaded("/files/$it", 900) }.toPersistentMap(),
        )
    }

    /** Caches TDLib file [fileId] decoded at [width] × [height], as the conversation's bubble would. */
    private fun decoded(
        fileId: Int,
        width: Int,
        height: Int,
    ) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(CACHED_COLOR) }
        val key = MemoryCache.Key(TdlibFileImageKeyer.keyOf(fileId), mapOf("coil#size" to "${width}x$height"))
        memoryCache[key] = MemoryCache.Value(bitmap.asImage())
    }

    private fun showViewer(state: MediaViewerUiState) {
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                CompositionLocalProvider(LocalCachedImages provides rememberCachedImages()) {
                    MediaViewerScreen(state = state, onEvent = {}, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun centerPixel(): Int {
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }

    /** Fetches the files [onDevice] and no other, ever: the full size stays decoding for the whole test. */
    private class PendingFetcher(
        private val fileId: Int,
        private val onDevice: Set<Int>,
    ) : Fetcher {
        override suspend fun fetch(): FetchResult {
            if (fileId !in onDevice) awaitCancellation()
            val bitmap = createBitmap(29, 320).apply { eraseColor(LOADED_COLOR) }
            return ImageFetchResult(bitmap.asImage(), isSampled = false, DataSource.DISK)
        }

        class Factory(
            private val onDevice: Set<Int>,
        ) : Fetcher.Factory<TdlibFileImage> {
            override fun create(
                data: TdlibFileImage,
                options: coil3.request.Options,
                imageLoader: ImageLoader,
            ): Fetcher = PendingFetcher(data.fileId, onDevice)
        }
    }

    private companion object {
        /** The full size and the smaller one of [MediaPreviewData.photo]. */
        const val FULL_FILE_ID = 11
        const val PREVIEW_FILE_ID = 10

        val CACHED_COLOR = Color(0xFFE53935).toArgb()
        val LOADED_COLOR = Color(0xFF43A047).toArgb()
        const val WAIT_MILLIS = 5_000L
        const val MEMORY_BYTES = 64L * 1024 * 1024
    }
}
