package dev.kyralabs.pingogram.feature.chat.ui.content

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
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
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaBounds
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * What a video or GIF bubble draws over its media (the duration or size label, the play or GIF badge) is not drawn in
 * place while its media is away (`docs/adr/0053-media-viewer-flight.md`, decision 4) and is drawn again, as it was,
 * when it is not. There is no host in these bubbles, so nothing flies: only what the bubble itself draws is checked.
 * The images never load (their fetch waits for ever), so every frame is deterministic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaOriginOverlayBubbleTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val shape = RoundedCornerShape(12.dp)

    @OptIn(DelicateCoilApi::class)
    private fun noPicturesYet() {
        val picture = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val never = CompletableDeferred<Unit>()
        val fetcher =
            Fetcher {
                never.await()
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

    private fun minithumbnail(): Minithumbnail {
        val bitmap = Bitmap.createBitmap(THUMB_WIDTH, THUMB_HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return Minithumbnail(THUMB_WIDTH, THUMB_HEIGHT, jpeg.toByteArray())
    }

    private fun show(content: @Composable () -> Unit) {
        noPicturesYet()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalMediaFlight provides flight) {
                    Box(Modifier.testTag(BUBBLE).background(BACKDROP)) { content() }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun drawn(): PixelMap = composeRule.onNodeWithTag(BUBBLE).captureToImage().toPixelMap()

    private fun away(id: Long?) {
        composeRule.runOnIdle { flight.away = id?.let { MediaFlightKey(0L, it) } }
        composeRule.waitForIdle()
    }

    private fun PixelMap.coloured(): Set<ComposeColor> =
        (0 until height).flatMapTo(mutableSetOf()) { y -> (0 until width).map { x -> this[x, y] } }

    private fun PixelMap.sameAs(other: PixelMap) =
        width == other.width && height == other.height &&
            (0 until height).all { y -> (0 until width).all { x -> this[x, y] == other[x, y] } }

    private fun assertDrawnInPlaceOnlyWhileNotAway() {
        val before = drawn()
        assertTrue("the bubble draws nothing of its own: ${before.coloured()}", before.coloured().size > 1)

        away(ID)
        val gone = drawn()

        // Not the media, not the label, not the badge: the backdrop and nothing else, over the whole bubble.
        assertEquals(setOf(BACKDROP), gone.coloured())

        away(null)
        assertTrue("the bubble is drawn differently after being away", before.sameAs(drawn()))
    }

    @Test
    fun `a video bubble draws its label and play badge in place only while its media is not away`() {
        val content = ContentPreviewData.video(minithumbnail())
        show { MessageVideo(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        assertDrawnInPlaceOnlyWhileNotAway()
    }

    @Test
    fun `a GIF bubble draws its badge and size label in place only while its media is not away`() {
        val content = ContentPreviewData.animation(minithumbnail())
        show { MessageAnimation(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }

        assertDrawnInPlaceOnlyWhileNotAway()
    }

    @Test
    fun `another message being away leaves a video bubble's label and badge as they were`() {
        val content = ContentPreviewData.video(minithumbnail())
        show { MessageVideo(content, onOpen = {}, modifier = Modifier.sharedMediaBounds(ID, shape)) }
        val before = drawn()

        away(ID + 1)

        assertTrue("an unrelated message's flight changed the bubble", before.sameAs(drawn()))
    }

    private companion object {
        const val ID = 21L
        const val THUMB_WIDTH = 40
        const val THUMB_HEIGHT = 30
        const val QUALITY = 80
        const val BUBBLE = "bubble"
        val BACKDROP = ComposeColor(0xFF123456)
    }
}
