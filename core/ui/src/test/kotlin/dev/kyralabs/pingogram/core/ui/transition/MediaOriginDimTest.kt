package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The dim a bubble's [MediaFlightEnd] carries: that of the picture the flight leaves with ([mediaOriginPicture]). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaOriginDimTest {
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
    private val decoded = ImageBitmap(PICTURE_SIZE, PICTURE_SIZE)
    private val blurred = ImageBitmap(PICTURE_SIZE, PICTURE_SIZE)
    private var decodedResult: ImageBitmap? = decoded
    private var shownDim by mutableStateOf(SHOWN_DIM)
    private var placeholderDim by mutableStateOf(PLACEHOLDER_DIM)

    private fun show(
        placeholder: Boolean = true,
        shown: Boolean = true,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight) {
                Box(Modifier.size(BOX_SIZE.dp).mediaOrigin(ID, RoundedCornerShape(8.dp))) {
                    if (placeholder) {
                        Box(
                            Modifier
                                .size(BOX_SIZE.dp)
                                .mediaOriginPicture(placeholder = true, dim = placeholderDim) { blurred },
                        )
                    }
                    if (shown) Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture(dim = shownDim) { decodedResult })
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun end(): MediaFlightEnd = checkNotNull(flight.origin(KEY))

    @Test
    fun `the end's dim is the shown picture's over a placeholder's`() {
        show()

        assertEquals(SHOWN_DIM, end().dim, 0f)
    }

    @Test
    fun `the end's dim is the shown picture's when there is no placeholder`() {
        show(placeholder = false)

        assertEquals(SHOWN_DIM, end().dim, 0f)
    }

    @Test
    fun `with only a placeholder the end's dim is the placeholder's`() {
        show(shown = false)

        assertEquals(PLACEHOLDER_DIM, end().dim, 0f)
    }

    @Test
    fun `while the shown picture has nothing yet the end's dim is the placeholder's`() {
        decodedResult = null
        show()
        assertEquals(PLACEHOLDER_DIM, end().dim, 0f)

        decodedResult = decoded

        assertEquals(SHOWN_DIM, end().dim, 0f)
    }

    @Test
    fun `without a picture the end has no dim, even after one that had a dim`() {
        show(placeholder = false)
        assertEquals(SHOWN_DIM, end().dim, 0f)

        decodedResult = null

        assertEquals(0f, end().dim, 0f)
    }

    @Test
    fun `a changed dim answers a new end with the new dim`() {
        show()
        val before = end()
        assertSame(before, end())

        shownDim = OTHER_DIM
        composeRule.waitForIdle()
        val after = end()

        assertNotSame(before, after)
        assertEquals(OTHER_DIM, after.dim, 0f)
        assertEquals(before.picture, after.picture)
        assertSame(after, end())
    }

    private companion object {
        const val ID = 7L
        val KEY = MediaFlightKey(0L, ID)
        const val BOX_SIZE = 100
        const val PICTURE_SIZE = 8
        const val SHOWN_DIM = 0.1f
        const val PLACEHOLDER_DIM = 0.2f
        const val OTHER_DIM = 0.3f
    }
}
