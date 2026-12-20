package dev.kyralabs.pingogram.core.ui.image

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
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

    private fun show(provided: MediaFlight?) {
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides provided) {
                Box(Modifier.size(BOX_SIZE.dp).mediaOrigin(ID, RoundedCornerShape(8.dp))) {
                    BlurredMinithumbnail(
                        minithumbnail,
                        fallback = ComposeColor.Gray,
                        modifier = Modifier.size(BOX_SIZE.dp).testTag(TAG),
                    )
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
