package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

/** [MediaOrigins]: one message shown by two bubbles at once, and the [MediaOrigins.placed] gate. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaOriginsTest {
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
    private val shape = RoundedCornerShape(8.dp)
    private val real = ImageBitmap(REAL_WIDTH, REAL_HEIGHT)
    private var earlier by mutableStateOf(true)
    private var later by mutableStateOf(true)

    private fun show() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight) {
                Box(Modifier.size(PARENT_SIZE.dp)) {
                    if (earlier) Bubble(EARLIER_LEFT)
                    if (later) Bubble(LATER_LEFT)
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Bubble(left: Int) {
        Box(
            Modifier
                .offset { IntOffset(left, 0) }
                .size(BOX_SIZE.dp)
                .mediaOrigin(ID, shape),
        ) {
            Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture { real })
        }
    }

    private fun left(): Float? = flight.origin(KEY)?.visible?.left

    @Test
    fun `two bubbles of one message answer with the one published last`() {
        show()

        assertEquals(LATER_LEFT.toFloat(), left())
    }

    @Test
    fun `withdrawing the later bubble while the earlier is on screen answers with the earlier`() {
        show()

        later = false
        composeRule.waitForIdle()

        assertEquals(EARLIER_LEFT.toFloat(), left())
        assertSame(real, flight.originPicture(KEY))
    }

    @Test
    fun `withdrawing the earlier bubble while the later stays still answers with the later`() {
        show()

        earlier = false
        composeRule.waitForIdle()

        assertEquals(LATER_LEFT.toFloat(), left())
    }

    @Test
    fun `withdrawing both bubbles leaves no origin`() {
        show()

        later = false
        composeRule.waitForIdle()
        earlier = false
        composeRule.waitForIdle()

        assertNull(flight.origin(KEY))
        assertNull(flight.originPicture(KEY))
    }

    @Test
    fun `withdrawing the earlier then the later leaves no origin`() {
        show()

        earlier = false
        composeRule.waitForIdle()
        later = false
        composeRule.waitForIdle()

        assertNull(flight.origin(KEY))
    }

    @Test
    fun `a bubble coming back after both left is the origin again`() {
        show()
        later = false
        earlier = false
        composeRule.waitForIdle()

        earlier = true
        composeRule.waitForIdle()

        assertEquals(EARLIER_LEFT.toFloat(), left())
    }

    @Test
    fun `an origin is answered by default`() {
        show()

        assertTrue(flight.origins.placed())
        assertEquals(LATER_LEFT.toFloat(), left())
    }

    @Test
    fun `while the screen is not placed no origin and no picture is answered`() {
        show()

        flight.origins.placed = { false }

        assertNull(flight.origin(KEY))
        assertNull(flight.originPicture(KEY))
        assertNull(flight.origins[KEY])
    }

    @Test
    fun `the origin answers again once the screen is placed again`() {
        show()
        flight.origins.placed = { false }
        assertNull(flight.origin(KEY))

        flight.origins.placed = { true }

        assertEquals(LATER_LEFT.toFloat(), left())
        assertSame(real, flight.originPicture(KEY))
    }

    @Test
    fun `the placed gate is asked at every lookup`() {
        show()
        var placed = true
        flight.origins.placed = { placed }

        assertEquals(LATER_LEFT.toFloat(), left())
        placed = false
        assertNull(flight.origin(KEY))
        placed = true
        assertEquals(LATER_LEFT.toFloat(), left())
    }

    private companion object {
        const val ID = 7L
        val KEY = MediaFlightKey(0L, ID)
        const val PARENT_SIZE = 400
        const val BOX_SIZE = 100
        const val EARLIER_LEFT = 0
        const val LATER_LEFT = 600
        const val REAL_WIDTH = 16
        const val REAL_HEIGHT = 8
    }
}
