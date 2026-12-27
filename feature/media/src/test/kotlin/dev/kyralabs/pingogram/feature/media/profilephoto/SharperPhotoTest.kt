package dev.kyralabs.pingogram.feature.media.profilephoto

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.memory.MemoryCache
import coil3.request.Options
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.largestFile
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.photo
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.shown
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.shownFile
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import dev.kyralabs.pingogram.feature.media.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.media.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.media.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.media.ui.LocalCachedImages
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures
import dev.kyralabs.pingogram.feature.media.ui.MediaItemMapper
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerScreen
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState
import dev.kyralabs.pingogram.feature.media.ui.rememberCachedImages
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The photo the profile shows, at 640 px, is there until its sharpest size has come over it: in no frame a blank page,
 * the blurred minithumbnail's place or the header's smaller copy, whose colors here are others.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@OptIn(DelicateCoilApi::class)
class SharperPhotoTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val memoryCache = MemoryCache.Builder().maxSizeBytes(MEMORY_BYTES).build()
    private val sharpDownload = CompletableDeferred<Unit>()
    private val mapper = MediaItemMapper(FakeWallClock(MediaFixtures.NOW), FakeTimePatterns()) { Locale.US }

    /** Before the full info: the header's own photo alone. */
    private val opened = ProfilePhotoPages(currentId = ID, shown = shown(ID))
    private var pages by mutableStateOf(opened)

    @Before
    fun setUp() {
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(RuntimeEnvironment.getApplication())
                .coroutineContext(Dispatchers.Unconfined)
                .memoryCache { memoryCache }
                .components {
                    add(TdlibFileImageKeyer())
                    add(Files())
                }.build(),
        )
        // The header's copy of the same file, decoded smaller than the page's own, under the key a load gives it.
        val header = MemoryCache.Value(picture(HEADER, 360).asImage(), mapOf("coil#is_sampled" to true))
        memoryCache[MemoryCache.Key(TdlibFileImageKeyer.keyOf(shownFile(ID)))] = header
    }

    @After
    fun tearDown() = SingletonImageLoader.reset()

    @Test
    fun `the header's photo stays until its sharpest size has faded in over it`() {
        show()
        composeRule.waitForIdle()
        assertEquals(MEDIUM, centerPixel())

        composeRule.mainClock.autoAdvance = false
        pages = opened.copy(unlisted = photo(ID))
        val waiting = List(WAITING_FRAMES) { nextFrame() }
        assertEquals(setOf(MEDIUM), waiting.toSet())

        sharpDownload.complete(Unit)
        val fading = List(FADING_FRAMES) { nextFrame() }
        assertEquals(SHARP, fading.last())
        val between =
            fading.filterNot {
                it.red() + it.green() in FULL - ROUNDING..FULL + ROUNDING &&
                    it.blue() <= ROUNDING
            }
        assertTrue("something else shows: ${between.map(Integer::toHexString)}", between.isEmpty())
    }

    private fun show() =
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                CompositionLocalProvider(LocalCachedImages provides rememberCachedImages()) {
                    val state =
                        MediaViewerUiState.Content(
                            items = mapper.map(pages.photos, UiText.Plain("Ada")),
                            currentIndex = 0,
                            count = null,
                            files =
                                persistentMapOf(
                                    shownFile(ID) to FileState.Downloaded("shown", 1),
                                    largestFile(ID) to FileState.Downloaded("largest", 1),
                                ),
                            homes = pages.homes,
                        )
                    MediaViewerScreen(state = state, onEvent = {}, onBack = {})
                }
            }
        }

    private fun nextFrame(): Int {
        composeRule.mainClock.advanceTimeByFrame()
        return centerPixel()
    }

    private fun centerPixel(): Int {
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }

    /**
     * The profile's 640 px at once, but only once: what needs it again must have it in memory. The sharpest size once
     * [sharpDownload] is done. Both as from the disk.
     */
    private inner class Files : Fetcher.Factory<TdlibFileImage> {
        private var shownLoads = 0

        override fun create(
            data: TdlibFileImage,
            options: Options,
            imageLoader: ImageLoader,
        ) = Fetcher {
            val isSharp = data.fileId == largestFile(ID)
            if (isSharp) {
                sharpDownload.await()
            } else if (shownLoads++ > 0) {
                awaitCancellation()
            }
            val image = if (isSharp) picture(SHARP, 1280) else picture(MEDIUM, 640)
            ImageFetchResult(image.asImage(), isSampled = false, DataSource.DISK)
        }
    }

    private companion object {
        const val ID = 7L
        const val MEMORY_BYTES = 64L * 1024 * 1024
        const val WAITING_FRAMES = 20
        const val FADING_FRAMES = 60

        /** The red and green of a frame in the fade from [MEDIUM] to [SHARP] add up to this. */
        const val FULL = 0xFF
        const val ROUNDING = 3

        val HEADER = Color.Blue.toArgb()
        val MEDIUM = Color.Red.toArgb()
        val SHARP = Color.Green.toArgb()

        fun picture(
            color: Int,
            side: Int,
        ): Bitmap = createBitmap(side, side).apply { eraseColor(color) }

        fun Int.red() = android.graphics.Color.red(this)

        fun Int.green() = android.graphics.Color.green(this)

        fun Int.blue() = android.graphics.Color.blue(this)
    }
}
