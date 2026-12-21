package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color.Companion.Gray
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.ui.image.BlurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.image.blurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/**
 * What [sharedMediaBounds] adds beside the transform: the media is its flight's origin (ADR 0053), with or without the
 * shared-transition scopes, and a [BlurredMinithumbnail] inside it is the picture the flight leaves with.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharedMediaOriginTest {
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

    private val flight = MediaFlight()
    private val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 16.dp)

    private fun show(
        provided: MediaFlight? = flight,
        scopes: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalMediaFlight provides provided) {
                    if (scopes) InScopes(content) else content()
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** The scopes the app's `NavHost` provides, as in `SharedMediaTest`. */
    @Composable
    private fun InScopes(content: @Composable () -> Unit) {
        SharedTransitionLayout {
            ProvideSharedTransitionScope(this) {
                AnimatedVisibility(visible = true, label = "destination") {
                    ProvideNavAnimatedVisibilityScope(this) { content() }
                }
            }
        }
    }

    @Composable
    private fun Media(
        enabled: Boolean = true,
        content: @Composable () -> Unit = {},
    ) {
        Box(Modifier.size(BOX_SIZE.dp).sharedMediaBounds(ID, shape, enabled).testTag(TAG)) { content() }
    }

    private fun placeInWindow(): Rect {
        val coordinates =
            composeRule
                .onNodeWithTag(TAG)
                .fetchSemanticsNode()
                .layoutInfo.coordinates
        return Rect(coordinates.positionInWindow(), Size(PX, PX))
    }

    private fun minithumbnail(): Minithumbnail {
        val bitmap = Bitmap.createBitmap(THUMB_WIDTH, THUMB_HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        bitmap.setPixel(0, 0, Color.WHITE)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return Minithumbnail(THUMB_WIDTH, THUMB_HEIGHT, jpeg.toByteArray())
    }

    @Test
    fun `without the scopes the media is the flight's origin at its place with the shape's corners`() {
        show { Media() }

        val end = checkNotNull(flight.origin(KEY))

        assertEquals(placeInWindow(), end.visible)
        assertEquals(MediaFlightCorners(12f, 24f, 36f, 48f), end.corners)
    }

    @Test
    fun `with the scopes the media is also the flight's origin`() {
        show(scopes = true) { Media() }

        val end = checkNotNull(flight.origin(KEY))

        assertEquals(placeInWindow(), end.visible)
        assertEquals(MediaFlightCorners(12f, 24f, 36f, 48f), end.corners)
    }

    @Test
    fun `disabled, the media publishes no origin`() {
        show { Media(enabled = false) }

        assertNull(flight.origin(KEY))
    }

    @Test
    fun `disabled in the scopes, the media publishes no origin`() {
        show(scopes = true) { Media(enabled = false) }

        assertNull(flight.origin(KEY))
    }

    @Test
    fun `without a flight it composes and no flight has an origin`() {
        show(provided = null) { Media() }

        composeRule.onNodeWithTag(TAG).assertExists()
        assertNull(MediaFlight().origin(KEY))
        assertNull(flight.origin(KEY))
    }

    @Test
    fun `a blurred minithumbnail inside is the origin's picture`() {
        val minithumbnail = minithumbnail()
        show {
            Media { BlurredMinithumbnail(minithumbnail, fallback = Gray, modifier = Modifier.size(BOX_SIZE.dp)) }
        }

        val blurred = checkNotNull(blurredMinithumbnail(minithumbnail))

        assertSame(blurred, flight.originPicture(KEY))
        assertNotNull(flight.origin(KEY))
    }

    @Test
    fun `a blurred minithumbnail inside is the origin's picture with the scopes too`() {
        val minithumbnail = minithumbnail()
        show(scopes = true) {
            Media { BlurredMinithumbnail(minithumbnail, fallback = Gray, modifier = Modifier.size(BOX_SIZE.dp)) }
        }

        assertSame(blurredMinithumbnail(minithumbnail), flight.originPicture(KEY))
    }

    @Test
    fun `without a minithumbnail the origin has no picture`() {
        show {
            Media { BlurredMinithumbnail(null, fallback = Gray, modifier = Modifier.size(BOX_SIZE.dp)) }
        }

        assertNotNull(flight.origin(KEY))
        assertNull(flight.originPicture(KEY))
    }

    private companion object {
        const val ID = 5L
        val KEY = MediaFlightKey(0L, ID)
        const val TAG = "media"
        const val BOX_SIZE = 100
        const val PX = 300f
        const val THUMB_WIDTH = 40
        const val THUMB_HEIGHT = 30
        const val QUALITY = 80
    }
}
