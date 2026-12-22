package dev.kyralabs.pingogram.feature.chat.ui.content

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.image.BlurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.image.blurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaBounds
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.EmptyCoroutineContext
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * The picture a flight to the media viewer leaves a bubble with (ADR 0053): the blurred minithumbnail until the image
 * has loaded, the decoded copy after, and the minithumbnail for ever while the media is hidden; and each album cell as
 * its own origin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaOriginPictureTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val shape = RoundedCornerShape(12.dp)
    private val fade = Animatable(0f)

    /** Completed when the pictures may load: until then Coil waits for it, as for a download. */
    private val loaded = CompletableDeferred<Unit>()
    private val fetches = AtomicInteger()

    @OptIn(DelicateCoilApi::class)
    private fun pictures() {
        val picture = Bitmap.createBitmap(DECODED_WIDTH, DECODED_HEIGHT, Bitmap.Config.ARGB_8888)
        val fetcher =
            Fetcher {
                loaded.await()
                fetches.incrementAndGet()
                ImageFetchResult(picture.asImage(), isSampled = false, DataSource.DISK)
            }
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(composeRule.activity)
                .components {
                    add(TdlibFileImageKeyer())
                    add(Fetcher.Factory<TdlibFileImage> { _, _, _ -> fetcher })
                }.allowHardware(false)
                // Nothing of a load runs on a background thread: it runs where the caller is, on the main looper that
                // the compose rule idles, so a load finishes inside waitForIdle once its gate is open.
                .coroutineContext(Dispatchers.Main.immediate)
                .interceptorCoroutineContext(EmptyCoroutineContext)
                .fetcherCoroutineContext(EmptyCoroutineContext)
                .decoderCoroutineContext(EmptyCoroutineContext)
                .serviceLoaderEnabled(false)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun noPictures() = SingletonImageLoader.reset()

    /** The dim the theme gave the last composition. */
    private var themeDim = 0f

    private fun show(
        provided: MediaFlight? = flight,
        themeMode: ThemeMode = ThemeMode.Light,
        content: @Composable () -> Unit,
    ) {
        pictures()
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                themeDim = MaterialTheme.pingogramColors.mediaDim
                CompositionLocalProvider(LocalMediaFlight provides provided) { Box { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    private fun showImage(
        themeMode: ThemeMode,
        filtered: Boolean,
    ) = show(themeMode = themeMode) {
        val filter = if (filtered) MaterialTheme.pingogramColors.mediaColorFilter else null
        Box(Modifier.sharedMediaBounds(ID, shape)) {
            val size = Modifier.size(IMAGE_SIDE.dp)
            TdlibImage(IMAGE_FILE, DECODED_WIDTH, DECODED_HEIGHT, fade, size, colorFilter = filter)
        }
    }

    private fun minithumbnail(): Minithumbnail {
        val bitmap = Bitmap.createBitmap(THUMB_WIDTH, THUMB_HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        bitmap.setPixel(0, 0, Color.WHITE)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return Minithumbnail(THUMB_WIDTH, THUMB_HEIGHT, jpeg.toByteArray())
    }

    private fun key(messageId: Long) = MediaFlightKey(0L, messageId)

    private fun blurred() = checkNotNull(blurredMinithumbnail(minithumbnail()))

    /** Lets the pictures load, and waits for the one a flight would leave with to be a decoded copy. */
    private fun loadAndAwaitDecoded(id: Long) {
        loaded.complete(Unit)
        settle()
        assertEquals(DECODED_WIDTH, flight.originPicture(key(id))?.width)
    }

    /** Lets what the open gate released run: the compose rule's idle and the main looper, a fixed number of times. */
    private fun settle() =
        repeat(SETTLE_PASSES) {
            composeRule.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
        }

    /** The names of the modifiers on the layout node of the element tagged [tag] (those that say one). */
    private fun modifierNames(tag: String): List<String> =
        composeRule
            .onNode(hasTestTag(tag), useUnmergedTree = true)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .mapNotNull { (it.modifier as? InspectableValue)?.nameFallback }

    private fun displaySizeOf(
        description: String,
        substring: Boolean = false,
    ): Size =
        composeRule
            .onNode(hasContentDescription(description, substring))
            .fetchSemanticsNode()
            .size
            .toSize()

    private fun assertDecoded(picture: ImageBitmap?) {
        val decoded = checkNotNull(picture)
        assertEquals(DECODED_WIDTH, decoded.width)
        assertEquals(DECODED_HEIGHT, decoded.height)
        assertNotSame(blurred(), decoded)
    }

    @Test
    fun `a photo is its message's origin as large as it shows, with the blurred minithumbnail before it loads`() {
        val content = ContentPreviewData.photo(minithumbnail())
        show { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        val end = checkNotNull(flight.origin(key(ID)))

        assertEquals(displaySizeOf("Photo"), end.visible.size)
        assertSame(blurred(), flight.originPicture(key(ID)))
    }

    @Test
    fun `a photo that has loaded leaves with its decoded copy instead of the minithumbnail`() {
        val content = ContentPreviewData.photo(minithumbnail())
        show { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        loadAndAwaitDecoded(ID)

        assertDecoded(flight.originPicture(key(ID)))
    }

    @Test
    fun `a hidden photo keeps the minithumbnail as its picture`() {
        val content = ContentPreviewData.photo(minithumbnail(), hasSpoiler = true)
        show { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }
        loaded.complete(Unit)
        composeRule.waitForIdle()

        assertNotNull(flight.origin(key(ID)))
        assertSame(blurred(), flight.originPicture(key(ID)))
        assertEquals(0, fetches.get())
    }

    @Test
    fun `a video is its message's origin with the minithumbnail first and its thumbnail once loaded`() {
        val content = ContentPreviewData.video(minithumbnail())
        show { MessageVideo(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        val end = checkNotNull(flight.origin(key(ID)))
        assertEquals(displaySizeOf("Video", substring = true), end.visible.size)
        assertSame(blurred(), flight.originPicture(key(ID)))

        loadAndAwaitDecoded(ID)

        assertDecoded(flight.originPicture(key(ID)))
    }

    @Test
    fun `each cell of an album is its own origin with its own place and picture`() {
        val items = ContentPreviewData.album(count = 3, minithumbnail = minithumbnail())
        show { MediaAlbum(items, onOpen = {}, messageIds = persistentListOf(ID, ID + 1, ID + 2)) }

        val ends = listOf(ID, ID + 1, ID + 2).map { checkNotNull(flight.origin(key(it))) }

        assertEquals(3, ends.map { it.visible }.toSet().size)
        for (first in ends.indices) {
            for (second in first + 1 until ends.size) {
                assertFalse("cells $first and $second overlap", ends[first].visible.overlaps(ends[second].visible))
            }
        }
        listOf(ID, ID + 1, ID + 2).forEach { assertSame(blurred(), flight.originPicture(key(it))) }
        assertNotEquals(flight.origin(key(ID)), flight.origin(key(ID + 1)))

        loadAndAwaitDecoded(ID)

        assertDecoded(flight.originPicture(key(ID)))
    }

    @Test
    fun `an album cell without a message id is no origin`() {
        val items = ContentPreviewData.album(count = 2, minithumbnail = minithumbnail())
        show { MediaAlbum(items, onOpen = {}, messageIds = persistentListOf(ID)) }

        assertNotNull(flight.origin(key(ID)))
        assertNull(flight.origin(key(0L)))
    }

    @Test
    fun `without a flight a photo composes and its image loads as before`() {
        val content = ContentPreviewData.photo(minithumbnail())
        show(provided = null) { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        loaded.complete(Unit)
        settle()

        composeRule.onNode(hasContentDescription("Photo")).assertExists()
        assertEquals(1, fetches.get())
    }

    @Test
    fun `without a flight a photo's bounds and its image carry no marking of a flight`() {
        show(provided = null) {
            Box(Modifier.testTag(BOUNDS).sharedMediaBounds(ID, shape)) {
                TdlibImage(IMAGE_FILE, DECODED_WIDTH, DECODED_HEIGHT, fade, Modifier.testTag(IMAGE))
                BlurredMinithumbnail(minithumbnail(), ComposeColor.Gray, Modifier.testTag(PLACEHOLDER))
            }
        }

        assertFalse(modifierNames(BOUNDS).any { it == "mediaOrigin" })
        assertFalse(modifierNames(IMAGE).any { it == "mediaOriginPicture" })
        assertFalse(modifierNames(PLACEHOLDER).any { it == "mediaOriginPicture" })
    }

    @Test
    fun `with a flight a photo's bounds and its image carry the marking a flight reads`() {
        show {
            Box(Modifier.testTag(BOUNDS).sharedMediaBounds(ID, shape)) {
                TdlibImage(IMAGE_FILE, DECODED_WIDTH, DECODED_HEIGHT, fade, Modifier.testTag(IMAGE))
                BlurredMinithumbnail(minithumbnail(), ComposeColor.Gray, Modifier.testTag(PLACEHOLDER))
            }
        }

        assertTrue(modifierNames(BOUNDS).any { it == "mediaOrigin" })
        assertTrue(modifierNames(IMAGE).any { it == "mediaOriginPicture" })
        assertTrue(modifierNames(PLACEHOLDER).any { it == "mediaOriginPicture" })
    }

    @Test
    fun `in dark theme a filtered image tells the flight how much it is dimmed`() {
        showImage(ThemeMode.Dark, filtered = true)
        loadAndAwaitDecoded(ID)

        assertTrue("the dark theme dims nothing", themeDim > 0f)
        assertEquals(themeDim, checkNotNull(flight.origin(key(ID))).dim, 0f)
    }

    @Test
    fun `in dark theme an image drawn without a filter tells the flight of no dim`() {
        showImage(ThemeMode.Dark, filtered = false)
        loadAndAwaitDecoded(ID)

        assertEquals(0f, checkNotNull(flight.origin(key(ID))).dim, 0f)
    }

    @Test
    fun `in light theme an image tells the flight of no dim`() {
        showImage(ThemeMode.Light, filtered = true)
        loadAndAwaitDecoded(ID)

        assertEquals(0f, checkNotNull(flight.origin(key(ID))).dim, 0f)
    }

    @Test
    fun `in dark theme a photo is dimmed for the flight both before and after it loads`() {
        val content = ContentPreviewData.photo(minithumbnail())
        show(themeMode = ThemeMode.Dark) {
            MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape))
        }
        assertSame(blurred(), flight.originPicture(key(ID)))
        assertTrue("the dark theme dims nothing", themeDim > 0f)
        assertEquals(themeDim, checkNotNull(flight.origin(key(ID))).dim, 0f)

        loadAndAwaitDecoded(ID)

        assertEquals(themeDim, checkNotNull(flight.origin(key(ID))).dim, 0f)
    }

    private companion object {
        const val IMAGE_SIDE = 100
        const val ID = 21L
        const val THUMB_WIDTH = 40
        const val THUMB_HEIGHT = 30
        const val DECODED_WIDTH = 37
        const val DECODED_HEIGHT = 23
        const val QUALITY = 80
        const val SETTLE_PASSES = 5
        const val IMAGE_FILE = 7
        const val BOUNDS = "bounds"
        const val IMAGE = "image"
        const val PLACEHOLDER = "placeholder"
    }
}
