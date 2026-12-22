package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.unit.IntSize
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.memory.MemoryCache
import coil3.size.Size
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Which full-size decodes the viewer asks Coil for, at what size and when, on a low-RAM phone and on others
 * (`docs/adr/0053-media-viewer-flight.md`, decision 8). The window is a small phone's, 720 × 1600 px.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
@OptIn(ExperimentalCoilApi::class, DelicateCoilApi::class)
class MediaViewerLowRamTest : MediaViewerFlightScene() {
    /** A request for the full file: with a [cacheKey] it takes the copy in memory, without one it decodes. */
    private data class Asked(
        val size: Size,
        val cacheKey: String?,
        val phase: MediaFlightPhase,
    )

    private val context = RuntimeEnvironment.getApplication()
    private val memoryCache = MemoryCache.Builder().maxSizeBytes(MEMORY_BYTES).build()
    private val asked = mutableListOf<Asked>()
    private var window = IntSize.Zero

    private val recorder =
        AsyncImagePreviewHandler { request ->
            val data = request.data
            if (data is TdlibFileImage && data.fileId == FULL_FILE_ID) {
                asked += Asked(request.sizeResolver.size(), request.memoryCacheKey, flight.phase)
            }
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImage()
        }

    /** The scene's photo with a full size larger than the window, so fitting it and zooming it differ. */
    private val large =
        MediaPreviewData.photo.let { state ->
            val first = state.items.first()
            val image = first.media as ViewerMedia.Image
            val full = image.full.copy(width = LARGE_WIDTH, height = LARGE_HEIGHT)
            val photo = image.photo.copy(sizes = listOf(image.photo.sizes.first(), full).toImmutableList())
            val item = first.copy(media = image.copy(photo = photo, full = full))
            state.copy(items = (listOf(item) + state.items.drop(1)).toImmutableList())
        }

    @Before
    fun setUp() {
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(context)
                .memoryCache { memoryCache }
                .components { add(TdlibFileImageKeyer()) }
                .build(),
        )
    }

    @After
    fun tearDown() = SingletonImageLoader.reset()

    @Composable
    private fun Viewer(
        state: MediaViewerUiState,
        lowRam: Boolean,
    ) {
        window = LocalWindowInfo.current.containerSize
        CompositionLocalProvider(
            LocalAsyncImagePreviewHandler provides recorder,
            LocalCachedImages provides rememberCachedImages(),
            LocalLowRamDevice provides lowRam,
        ) {
            MediaViewerScreen(state = state, onEvent = {}, onBack = {})
        }
    }

    private fun openFlown(
        state: MediaViewerUiState,
        lowRam: Boolean = true,
    ) {
        showOverlay { Viewer(state, lowRam) }
        openViewer()
    }

    private fun decodes() = asked.filter { it.cacheKey == null }

    private fun fitted(
        width: Int,
        height: Int,
    ) = viewerDecodeSize(width, height, window, headroom = 1).let { Size(it.width, it.height) }

    private fun sharp(
        width: Int,
        height: Int,
    ) = viewerDecodeSize(width, height, window).let { Size(it.width, it.height) }

    private fun settle() = repeat(SETTLE_FRAMES) { frame() }

    private fun restOpen() {
        framesUntil { flight.phase == MediaFlightPhase.Open }
        settle()
    }

    private fun zoomIn() {
        val photo = hasContentDescription("Photo, ", substring = true)
        val page = composeRule.onNode(photo and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        val label = context.getString(R.string.media_zoom_in)
        val action = page.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        composeRule.runOnUiThread { action.action() }
        repeat(ZOOM_FRAMES) { frame() }
        assertEquals(
            context.getString(R.string.media_zoomed_in),
            page.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
        )
    }

    @Test
    fun `a low-RAM phone decodes the full size only once the flown photo rests open, to fit the window`() {
        openFlown(large)
        framesUntil { flight.phase == MediaFlightPhase.Opening }
        while (flight.phase == MediaFlightPhase.Opening) {
            assertEquals("asked during the flight", emptyList<Asked>(), asked)
            frame()
        }

        restOpen()

        assertNotEquals(sharp(LARGE_WIDTH, LARGE_HEIGHT), fitted(LARGE_WIDTH, LARGE_HEIGHT))
        assertEquals(listOf(Asked(fitted(LARGE_WIDTH, LARGE_HEIGHT), null, MediaFlightPhase.Open)), asked)
    }

    @Test
    fun `other phones decode the full size during the flight, at the zoom's size`() {
        openFlown(large, lowRam = false)

        framesUntil { asked.isNotEmpty() }

        assertEquals(listOf(Asked(sharp(LARGE_WIDTH, LARGE_HEIGHT), null, MediaFlightPhase.Opening)), asked)
    }

    @Test
    fun `a low-RAM phone shows the bubble's copy during the flight and decodes nothing until rest`() {
        val extras = mapOf("coil#size" to "320x240")
        val key = MemoryCache.Key(TdlibFileImageKeyer.keyOf(FULL_FILE_ID), extras)
        memoryCache[key] = MemoryCache.Value(Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888).asImage())
        openFlown(large)

        framesUntil { asked.isNotEmpty() }
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        while (flight.phase == MediaFlightPhase.Opening) {
            assertEquals("decoded during the flight", emptyList<Asked>(), decodes())
            frame()
        }
        assertEquals(listOf(key.key), asked.mapNotNull { it.cacheKey })

        restOpen()

        assertEquals(listOf(Asked(fitted(LARGE_WIDTH, LARGE_HEIGHT), null, MediaFlightPhase.Open)), decodes())
    }

    @Test
    fun `a low-RAM phone decodes the zoom's size only once the person zooms`() {
        openFlown(large)
        restOpen()
        assertEquals(listOf(fitted(LARGE_WIDTH, LARGE_HEIGHT)), decodes().map { it.size })

        zoomIn()

        assertEquals(
            listOf(fitted(LARGE_WIDTH, LARGE_HEIGHT), sharp(LARGE_WIDTH, LARGE_HEIGHT)),
            decodes().map { it.size },
        )
    }

    @Test
    fun `a low-RAM phone decodes a photo no larger than the window once, zoomed or not`() {
        openFlown(MediaPreviewData.photo)
        restOpen()
        assertEquals(sharp(FIXTURE_WIDTH, FIXTURE_HEIGHT), fitted(FIXTURE_WIDTH, FIXTURE_HEIGHT))

        zoomIn()

        assertEquals(listOf(fitted(FIXTURE_WIDTH, FIXTURE_HEIGHT)), decodes().map { it.size })
    }

    @Test
    fun `without a flight a low-RAM phone decodes the fitted size at once`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) { Viewer(large, lowRam = true) }
            }
        }

        frame()

        assertEquals(listOf(fitted(LARGE_WIDTH, LARGE_HEIGHT)), decodes().map { it.size })
    }

    private companion object {
        /** The full size of [MediaPreviewData.photo]. */
        const val FULL_FILE_ID = 11
        const val FIXTURE_WIDTH = 1280
        const val FIXTURE_HEIGHT = 960
        const val LARGE_WIDTH = 2560
        const val LARGE_HEIGHT = 1920
        const val MEMORY_BYTES = 16L * 1024 * 1024
        const val SETTLE_FRAMES = 3
        const val ZOOM_FRAMES = 90
    }
}
