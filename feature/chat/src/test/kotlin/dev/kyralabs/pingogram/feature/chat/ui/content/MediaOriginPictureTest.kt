package dev.kyralabs.pingogram.feature.chat.ui.content

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.hasContentDescription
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
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.image.blurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaBounds
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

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
                .serviceLoaderEnabled(false)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun noPictures() = SingletonImageLoader.reset()

    private fun show(
        provided: MediaFlight? = flight,
        content: @Composable () -> Unit,
    ) {
        pictures()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalMediaFlight provides provided) { Box { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    private fun minithumbnail(): Minithumbnail {
        val bitmap = Bitmap.createBitmap(THUMB_WIDTH, THUMB_HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        bitmap.setPixel(0, 0, Color.WHITE)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return Minithumbnail(THUMB_WIDTH, THUMB_HEIGHT, jpeg.toByteArray())
    }

    private fun blurred() = checkNotNull(blurredMinithumbnail(minithumbnail()))

    /** Lets the pictures load, and waits for the one a flight would leave with to be a decoded copy. */
    private fun loadAndAwaitDecoded(id: Long) {
        loaded.complete(Unit)
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            flight.originPicture(id)?.width == DECODED_WIDTH
        }
    }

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

        val end = checkNotNull(flight.origin(ID))

        assertEquals(displaySizeOf("Photo"), end.visible.size)
        assertSame(blurred(), flight.originPicture(ID))
    }

    @Test
    fun `a photo that has loaded leaves with its decoded copy instead of the minithumbnail`() {
        val content = ContentPreviewData.photo(minithumbnail())
        show { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        loadAndAwaitDecoded(ID)

        assertDecoded(flight.originPicture(ID))
    }

    @Test
    fun `a hidden photo keeps the minithumbnail as its picture`() {
        val content = ContentPreviewData.photo(minithumbnail(), hasSpoiler = true)
        show { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }
        loaded.complete(Unit)
        composeRule.waitForIdle()

        assertNotNull(flight.origin(ID))
        assertSame(blurred(), flight.originPicture(ID))
        assertEquals(0, fetches.get())
    }

    @Test
    fun `a video is its message's origin with the minithumbnail first and its thumbnail once loaded`() {
        val content = ContentPreviewData.video(minithumbnail())
        show { MessageVideo(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        val end = checkNotNull(flight.origin(ID))
        assertEquals(displaySizeOf("Video", substring = true), end.visible.size)
        assertSame(blurred(), flight.originPicture(ID))

        loadAndAwaitDecoded(ID)

        assertDecoded(flight.originPicture(ID))
    }

    @Test
    fun `each cell of an album is its own origin with its own place and picture`() {
        val items = ContentPreviewData.album(count = 3, minithumbnail = minithumbnail())
        show { MediaAlbum(items, onOpen = {}, messageIds = persistentListOf(ID, ID + 1, ID + 2)) }

        val ends = listOf(ID, ID + 1, ID + 2).map { checkNotNull(flight.origin(it)) }

        assertEquals(3, ends.map { it.visible }.toSet().size)
        for (first in ends.indices) {
            for (second in first + 1 until ends.size) {
                assertFalse("cells $first and $second overlap", ends[first].visible.overlaps(ends[second].visible))
            }
        }
        listOf(ID, ID + 1, ID + 2).forEach { assertSame(blurred(), flight.originPicture(it)) }
        assertNotEquals(flight.origin(ID), flight.origin(ID + 1))

        loadAndAwaitDecoded(ID)

        assertDecoded(flight.originPicture(ID))
    }

    @Test
    fun `an album cell without a message id is no origin`() {
        val items = ContentPreviewData.album(count = 2, minithumbnail = minithumbnail())
        show { MediaAlbum(items, onOpen = {}, messageIds = persistentListOf(ID)) }

        assertNotNull(flight.origin(ID))
        assertNull(flight.origin(0L))
    }

    @Test
    fun `without a flight a photo composes and its image loads as before`() {
        val content = ContentPreviewData.photo(minithumbnail())
        show(provided = null) { MessagePhoto(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        loaded.complete(Unit)
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            fetches.get() >= 1
        }

        composeRule.onNode(hasContentDescription("Photo")).assertExists()
        assertNull(flight.origin(ID))
    }

    private companion object {
        const val ID = 21L
        const val THUMB_WIDTH = 40
        const val THUMB_HEIGHT = 30
        const val DECODED_WIDTH = 37
        const val DECODED_HEIGHT = 23
        const val QUALITY = 80
        const val LOAD_TIMEOUT_MILLIS = 5_000L
    }
}
