package dev.kyralabs.pingogram.core.ui.image

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * [BlurredMinithumbnail] and a flight to the media viewer (ADR 0053): the minithumbnail is marked as the picture a
 * flight leaves with only where there is a flight in the composition.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BlurredMinithumbnailFlightTest {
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
    private val minithumbnail = minithumbnail()

    /** The dim the theme gave the last composition. */
    private var themeDim = 0f

    private fun show(
        provided: MediaFlight?,
        themeMode: ThemeMode = ThemeMode.Light,
        filtered: Boolean = false,
    ) {
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                themeDim = MaterialTheme.pingogramColors.mediaDim
                val filter = if (filtered) MaterialTheme.pingogramColors.mediaColorFilter else null
                CompositionLocalProvider(LocalMediaFlight provides provided) {
                    Box(Modifier.size(BOX_SIZE.dp).mediaOrigin(ID, RoundedCornerShape(8.dp))) {
                        BlurredMinithumbnail(
                            minithumbnail,
                            fallback = ComposeColor.Gray,
                            modifier = Modifier.size(BOX_SIZE.dp).testTag(TAG),
                            colorFilter = filter,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun modifierNames(): List<String> =
        composeRule
            .onNode(hasTestTag(TAG), useUnmergedTree = true)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .mapNotNull { (it.modifier as? InspectableValue)?.nameFallback }

    @Test
    fun `without a flight the minithumbnail carries no marking of a flight`() {
        show(provided = null)

        assertFalse(modifierNames().contains("mediaOriginPicture"))
    }

    @Test
    fun `with a flight the minithumbnail carries the marking a flight reads`() {
        show(provided = flight)

        assertTrue(modifierNames().contains("mediaOriginPicture"))
    }

    @Test
    fun `with a flight the minithumbnail is the picture a bubble answers with, as a placeholder`() {
        show(provided = flight)

        assertSame(blurredMinithumbnail(minithumbnail), flight.originPicture(KEY))
    }

    @Test
    fun `in dark theme a filtered minithumbnail tells the flight how much it is dimmed`() {
        show(provided = flight, themeMode = ThemeMode.Dark, filtered = true)

        assertTrue("the dark theme dims nothing", themeDim > 0f)
        assertEquals(themeDim, checkNotNull(flight.origin(KEY)).dim, 0f)
    }

    @Test
    fun `in dark theme a minithumbnail drawn without a filter tells the flight of no dim`() {
        show(provided = flight, themeMode = ThemeMode.Dark, filtered = false)

        assertEquals(0f, checkNotNull(flight.origin(KEY)).dim, 0f)
    }

    @Test
    fun `in light theme a minithumbnail tells the flight of no dim`() {
        show(provided = flight, themeMode = ThemeMode.Light, filtered = true)

        assertEquals(0f, checkNotNull(flight.origin(KEY)).dim, 0f)
    }

    private fun minithumbnail(): Minithumbnail {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return Minithumbnail(WIDTH, HEIGHT, jpeg.toByteArray())
    }

    private companion object {
        const val ID = 31L
        val KEY = MediaFlightKey(0L, ID)
        const val TAG = "placeholder"
        const val BOX_SIZE = 60
        const val WIDTH = 40
        const val HEIGHT = 30
        const val QUALITY = 80
    }
}
