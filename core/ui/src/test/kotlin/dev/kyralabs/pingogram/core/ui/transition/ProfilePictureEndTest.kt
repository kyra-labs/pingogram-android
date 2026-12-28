package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Where a profile picture's flight leaves from and lands: the part of the picture that shows, cut as it is now. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ProfilePictureEndTest {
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
    private var at by mutableStateOf(IntOffset(100, 200))
    private var mask by mutableStateOf<Rect?>(null)
    private var radius by mutableFloatStateOf(60f)
    private var place by mutableStateOf(MediaFlightPlace.ProfileCarousel)
    private var compositions = 0

    /** How far below the window's top the page begins: the activity has a title bar. */
    private var top = 0f

    /** A square picture whose corners are as round as [radius] says when they are asked. */
    @Before
    fun showPicture() {
        val corner =
            object : CornerSize {
                override fun toPx(
                    shapeSize: Size,
                    density: Density,
                ) = radius
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight, LocalMediaFlightChat provides USER) {
                Box(Modifier.fillMaxSize().onGloballyPositioned { top = it.positionInWindow().y }) {
                    SideEffect { compositions++ }
                    val cut = mask
                    Box(
                        Modifier
                            .offset { at }
                            .size(with(LocalDensity.current) { SIDE.toDp() })
                            .mediaOrigin(PHOTO, RoundedCornerShape(corner), place, cut?.let { { it } }),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a picture that shows whole is an end as it is`() {
        assertEquals(onPage(100f, 200f, 100f + SIDE), end()?.visible)
        assertEquals(end()?.visible, end()?.picture)
        // Half the picture's side is 150 px.
        assertEquals(MediaFlightCorners.all(0.4f), end()?.corners)
    }

    @Test
    fun `cut off at the window's edge, only what shows of it flies, square where it is cut`() {
        at = IntOffset(-200, 200)
        composeRule.waitForIdle()

        assertEquals(onPage(0f, 200f, 100f), end()?.visible)
        assertEquals(onPage(-200f, 200f, 100f), end()?.picture)
        // The part is 100 px wide: its largest radius, 50 px, is less than the corners'.
        assertEquals(MediaFlightCorners(0f, 1f, 1f, 0f), end()?.corners)
    }

    @Test
    fun `narrowed by a carousel's mask, the part inside it flies with all its corners round`() {
        mask = Rect(50f, 0f, 250f, SIDE)
        composeRule.waitForIdle()

        assertEquals(onPage(150f, 200f, 350f), end()?.visible)
        assertEquals(MediaFlightCorners.all(0.6f), end()?.corners)
    }

    @Test
    fun `a picture that is off the screen is no end, while a message's media still is`() {
        at = IntOffset(0, -SIDE.toInt() - 1)
        composeRule.waitForIdle()
        assertNull(end())

        place = MediaFlightPlace.Message
        composeRule.waitForIdle()
        assertNotNull(end())
    }

    @Test
    fun `its corners are those of the moment, with nothing composed for them`() {
        val composed = compositions

        radius = 150f

        assertEquals(MediaFlightCorners.all(1f), end()?.corners)
        composeRule.waitForIdle()
        assertEquals(composed, compositions)
    }

    private fun end(): MediaFlightEnd? = flight.origin(MediaFlightKey(USER, PHOTO, place))

    /** The window's rectangle for one as high as the picture on the page. */
    private fun onPage(
        left: Float,
        y: Float,
        right: Float,
    ) = Rect(left, top + y, right, top + y + SIDE)

    private companion object {
        const val USER = 42L
        const val PHOTO = 7L
        const val SIDE = 300f
    }
}
