package dev.kyralabs.pingogram.core.ui.wallpaper

import android.content.ComponentName
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A sharp photo wallpaper decoded to its centre columns ([WallpaperPhotoDecoder]) draws what Coil's decode of the whole
 * photo draws, in each box the layer is drawn in: the window, a narrower pane in its frame, and a phone-shaped preview.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WallpaperPhotoDrawnTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    @OptIn(DelicateCoilApi::class)
    @After
    fun noLoader() = SingletonImageLoader.reset()

    @Test
    fun `a landscape photo in the window`() = assertDrawnAsWhole(LANDSCAPE) { Layer(it, Modifier.fillMaxSize()) }

    @Test
    fun `a portrait photo scaled down, in the window`() =
        assertDrawnAsWhole(PORTRAIT) { Layer(it, Modifier.fillMaxSize()) }

    @Test
    fun `a landscape photo in a narrower pane`() = assertDrawnAsWhole(LANDSCAPE) { Pane(it) }

    @Test
    fun `a portrait photo scaled down, in a narrower pane`() = assertDrawnAsWhole(PORTRAIT) { Pane(it) }

    @Test
    fun `a landscape photo in a phone-shaped preview`() = assertDrawnAsWhole(LANDSCAPE) { Preview(it) }

    @Test
    fun `a portrait photo scaled down, in a phone-shaped preview`() = assertDrawnAsWhole(PORTRAIT) { Preview(it) }

    @Composable
    private fun Layer(
        path: String,
        modifier: Modifier,
        frame: WallpaperFrame? = null,
    ) = PhotoPreviewWallpaperLayer(path, isBlurred = false, darkThemeDimming = 0, modifier = modifier, frame = frame)

    /** The right two fifths of the window, its frame: a conversation beside the chat list. */
    @Composable
    private fun Pane(path: String) =
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(LIST_SHARE))
            val frame = rememberWallpaperFrame()
            Box(Modifier.weight(1f - LIST_SHARE).fillMaxHeight().wallpaperFrame(frame)) {
                Layer(path, Modifier.fillMaxSize(), frame)
            }
        }

    /** A preview frame sized in whole pixels a little wider than 9 : 19.5, as the wallpaper page's can be. */
    @Composable
    private fun Preview(path: String) {
        val frame = rememberWallpaperFrame()
        val size = with(LocalDensity.current) { Modifier.size(PREVIEW_WIDTH.toDp(), PREVIEW_HEIGHT.toDp()) }
        Box(size.wallpaperFrame(frame)) { Layer(path, Modifier.fillMaxSize(), frame) }
    }

    /**
     * Draws a [photo] in [content] as the layer decodes it, then with Coil's decode of the whole photo in its place,
     * and compares the two.
     */
    @OptIn(DelicateCoilApi::class, ExperimentalCoilApi::class)
    private fun assertDrawnAsWhole(
        photo: Pair<Int, Int>,
        content: @Composable (String) -> Unit,
    ) {
        val file = stripedPhoto(folder.root, photo.first, photo.second)
        val loader =
            ImageLoader
                .Builder(composeRule.activity)
                .serviceLoaderEnabled(false)
                .allowHardware(false)
                .build()
        SingletonImageLoader.setUnsafe(loader)
        var whole by mutableStateOf<Bitmap?>(null)
        var window = IntSize.Zero
        composeRule.setContent {
            window = LocalWindowInfo.current.containerSize
            PingogramTheme(dynamicColor = false) {
                val image = whole
                if (image == null) {
                    content(file.path)
                } else {
                    CompositionLocalProvider(
                        LocalInspectionMode provides true,
                        LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { image.asImage() },
                    ) { content(file.path) }
                }
            }
        }
        composeRule.waitUntil(LOAD_TIMEOUT_MS) { loader.memoryCache!!.keys.isNotEmpty() }
        composeRule.waitForIdle()
        val cut = loader.memoryCache!![loader.memoryCache!!.keys.single()]!!.image
        val drawnCut = composeRule.onRoot().captureToImage().toPixelMap()

        val request =
            ImageRequest
                .Builder(composeRule.activity)
                .data(file)
                .size(window.width, window.height)
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build()
        whole = runBlocking { (loader.execute(request) as SuccessResult).image.toBitmap() }
        composeRule.waitForIdle()
        val drawnWhole = composeRule.onRoot().captureToImage().toPixelMap()

        assertTrue("$photo was not cut: ${cut.width}", cut.width < whole!!.width)
        assertEquals(drawnWhole.width to drawnWhole.height, drawnCut.width to drawnCut.height)
        val worst = worstDifference(drawnCut, drawnWhole)
        assertTrue("$photo is drawn up to $worst levels apart", worst <= DRAWN_TOLERANCE)
    }

    private fun worstDifference(
        a: PixelMap,
        b: PixelMap,
    ): Int {
        var worst = 0
        for (x in 0 until a.width) {
            for (y in 0 until a.height) {
                worst = maxOf(worst, levelDifference(a[x, y].toArgb(), b[x, y].toArgb()))
            }
        }
        return worst
    }

    private companion object {
        val LANDSCAPE = 1920 to 1080
        val PORTRAIT = 3000 to 4000
        const val LIST_SHARE = 0.6f
        const val PREVIEW_WIDTH = 230
        const val PREVIEW_HEIGHT = 498

        /**
         * Levels (of 255) the two may differ by: where ImageDecoder's scaler rounds a column of the cut a level apart,
         * and the floating point of where the drawing starts.
         */
        const val DRAWN_TOLERANCE = 7
        const val LOAD_TIMEOUT_MS = 20_000L
    }
}
