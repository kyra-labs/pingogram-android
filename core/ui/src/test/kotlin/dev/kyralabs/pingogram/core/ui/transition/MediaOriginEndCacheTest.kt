package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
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

/** A bubble's [MediaFlightEnd] is kept while nothing it is made of changes, and made again when anything does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaOriginEndCacheTest {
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
    private val placeholder = ImageBitmap(PLACEHOLDER_SIZE, PLACEHOLDER_SIZE)
    private val decoded = ImageBitmap(DECODED_WIDTH, DECODED_HEIGHT)
    private var decodedResult: ImageBitmap? = null
    private var placeholderResult: ImageBitmap? = placeholder
    private var shape by mutableStateOf<CornerBasedShape>(RoundedCornerShape(SMALL_CORNER.dp))
    private var left by mutableStateOf(0)
    private var side by mutableStateOf(BOX_SIZE)
    private var present by mutableStateOf(true)
    private var withDecoded by mutableStateOf(true)
    private var withPlaceholder by mutableStateOf(true)

    private fun show() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight) {
                Box(Modifier.size(PARENT_SIZE.dp)) { if (present) Bubble() }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Bubble() {
        Box(
            Modifier
                .offset { IntOffset(left, 0) }
                .size(side.dp)
                .mediaOrigin(ID, shape),
        ) {
            if (withPlaceholder) {
                Box(Modifier.size(side.dp).mediaOriginPicture(placeholder = true) { placeholderResult })
            }
            if (withDecoded) Box(Modifier.size(side.dp).mediaOriginPicture { decodedResult })
        }
    }

    private fun end(): MediaFlightEnd = checkNotNull(flight.origin(KEY))

    @Test
    fun `asking twice with nothing changed answers the same end`() {
        show()

        assertSame(end(), end())
    }

    @Test
    fun `asking in many frames with nothing changed answers the same end`() {
        show()
        val first = end()

        repeat(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            assertSame(first, end())
        }
    }

    @Test
    fun `a bubble that moved answers a new end at the new bounds`() {
        show()
        val before = end()

        left = SHIFT
        composeRule.waitForIdle()
        val after = end()

        assertNotSame(before, after)
        assertEquals(before.visible.left + SHIFT, after.visible.left, 0f)
        assertSame(after, end())
    }

    @Test
    fun `a bubble that resized answers a new end at the new size`() {
        show()
        val before = end()

        side = BOX_SIZE * 2
        composeRule.waitForIdle()
        val after = end()

        assertNotSame(before, after)
        assertEquals(before.visible.width * 2, after.visible.width, 0f)
        assertEquals(before.visible.height * 2, after.visible.height, 0f)
    }

    @Test
    fun `a decoded picture replacing a placeholder answers a new end sized by the new picture`() {
        show()
        val before = end()
        assertEquals(cropFill(before.visible, PLACEHOLDER_SIZE, PLACEHOLDER_SIZE), before.picture)

        decodedResult = decoded
        val after = end()

        assertNotSame(before, after)
        assertEquals(cropFill(after.visible, DECODED_WIDTH, DECODED_HEIGHT), after.picture)
        assertNotEquals(before.picture, after.picture)
        assertSame(after, end())
    }

    @Test
    fun `a shape that changed answers a new end with the new corners`() {
        show()
        val before = end()

        shape = RoundedCornerShape(LARGE_CORNER.dp)
        composeRule.waitForIdle()
        val after = end()

        assertNotSame(before, after)
        assertNotEquals(before.corners, after.corners)
        assertEquals(after.corners.topLeft, after.corners.bottomRight, 0f)
        assertEquals(before.corners.topLeft * LARGE_CORNER / SMALL_CORNER, after.corners.topLeft, 0.01f)
    }

    @Test
    fun `a bubble that left the layout and came back answers its bounds of now`() {
        show()
        val before = end()

        present = false
        composeRule.waitForIdle()
        assertNull(flight.origin(KEY))
        left = SHIFT
        present = true
        composeRule.waitForIdle()
        val after = end()

        assertNotSame(before, after)
        assertEquals(before.visible.left + SHIFT, after.visible.left, 0f)
    }

    @Test
    fun `the picture asked for repeatedly is the same each time`() {
        decodedResult = decoded
        show()

        repeat(FRAMES) { assertSame(decoded, flight.originPicture(KEY)) }
    }

    @Test
    fun `a decoded picture that was removed leaves the placeholder to answer`() {
        decodedResult = decoded
        show()
        assertSame(decoded, flight.originPicture(KEY))

        withDecoded = false
        composeRule.waitForIdle()

        repeat(FRAMES) { assertSame(placeholder, flight.originPicture(KEY)) }
    }

    @Test
    fun `a bubble without any picture answers none after one that had one`() {
        decodedResult = decoded
        show()
        assertSame(decoded, flight.originPicture(KEY))

        withDecoded = false
        withPlaceholder = false
        composeRule.waitForIdle()

        repeat(FRAMES) { assertNull(flight.originPicture(KEY)) }
    }

    @Test
    fun `a decoded picture that goes while a placeholder stays gives a new end for the placeholder`() {
        decodedResult = decoded
        show()
        val before = end()

        decodedResult = null
        val after = end()

        assertNotSame(before, after)
        assertEquals(cropFill(after.visible, PLACEHOLDER_SIZE, PLACEHOLDER_SIZE), after.picture)
    }

    private companion object {
        const val ID = 7L
        val KEY = MediaFlightKey(0L, ID)
        const val PARENT_SIZE = 400
        const val BOX_SIZE = 100
        const val SHIFT = 60
        const val FRAMES = 4
        const val PLACEHOLDER_SIZE = 4
        const val DECODED_WIDTH = 16
        const val DECODED_HEIGHT = 8
        const val SMALL_CORNER = 8
        const val LARGE_CORNER = 24
    }
}
