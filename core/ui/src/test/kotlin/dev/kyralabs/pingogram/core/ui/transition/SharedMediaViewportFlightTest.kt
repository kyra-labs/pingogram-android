package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

/**
 * A placed [sharedMediaViewport] registers with the flight in `LocalMediaFlight`: the flight's [MediaFlight.viewports]
 * give the last placed one's bounds in the window without its padding, as placed now, and nothing once it leaves.
 */
@RunWith(RobolectricTestRunner::class)
class SharedMediaViewportFlightTest {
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
    private var density = 1f
    private var firstBounds = Rect.Zero
    private var secondBounds = Rect.Zero

    private var firstShown by mutableStateOf(true)
    private var secondShown by mutableStateOf(false)
    private var shift by mutableStateOf(0)
    private var height by mutableStateOf(300)
    private var topPadding by mutableStateOf(40)
    private var bottomPadding by mutableStateOf(60)
    private var scale by mutableStateOf(1f)

    private fun window(): Rect? = composeRule.runOnIdle { flight.viewports.window }

    @Composable
    private fun Viewports() {
        density = LocalDensity.current.density
        Column(
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            if (firstShown) {
                Box(
                    Modifier
                        .offset(x = shift.dp)
                        .size(200.dp, height.dp)
                        .onGloballyPositioned { firstBounds = it.boundsInWindow(clipBounds = false) }
                        .sharedMediaViewport(PaddingValues(top = topPadding.dp, bottom = bottomPadding.dp)),
                )
            }
            if (secondShown) {
                Box(
                    Modifier
                        .size(150.dp, 100.dp)
                        .onGloballyPositioned { secondBounds = it.boundsInWindow(clipBounds = false) }
                        .sharedMediaViewport(PaddingValues(top = 5.dp, bottom = 10.dp)),
                )
            }
        }
    }

    private fun show(flight: MediaFlight? = this.flight) {
        composeRule.setContent {
            if (flight == null) {
                Viewports()
            } else {
                CompositionLocalProvider(LocalMediaFlight provides flight) { Viewports() }
            }
        }
        composeRule.waitForIdle()
    }

    private fun Rect.withoutPadding(
        top: Int,
        bottom: Int,
    ) = Rect(left, this.top + top * density, right, this.bottom - bottom * density)

    @Test
    fun `a placed viewport is the flight's window rect without its padding`() {
        assertNull(flight.viewports.window)

        show()

        assertEquals(firstBounds.withoutPadding(40, 60), window())
        assertNotNull(window())
    }

    @Test
    fun `the flight's viewport follows the box's size and position`() {
        show()

        shift = 30
        height = 380
        composeRule.waitForIdle()

        assertEquals(firstBounds.withoutPadding(40, 60), window())
        assertEquals(firstBounds.height, 380 * density, 0.5f)
        assertEquals(firstBounds.left, 30 * density, 0.5f)
    }

    @Test
    fun `of two placed viewports the last placed wins, and removing it falls back to the other`() {
        secondShown = true
        show()

        assertEquals(secondBounds.withoutPadding(5, 10), window())

        secondShown = false
        composeRule.waitForIdle()
        assertEquals(firstBounds.withoutPadding(40, 60), window())
    }

    @Test
    fun `removing every viewport leaves none`() {
        secondShown = true
        show()

        secondShown = false
        firstShown = false
        composeRule.waitForIdle()

        assertNull(window())
    }

    @Test
    fun `without a flight in the composition a viewport places without a trace on any flight`() {
        show(flight = null)

        assertNull(window())
        assertNotNull(firstBounds)
    }

    @Test
    fun `the window rect is placed from the node's window position, its size and its padding`() {
        shift = 30
        show()

        val rect = checkNotNull(window())
        assertEquals(30 * density, rect.left, 0.5f)
        assertEquals(30 * density + 200 * density, rect.right, 0.5f)
        assertEquals(firstBounds.top + 40 * density, rect.top, 0.5f)
        assertEquals(firstBounds.top + (300 - 60) * density, rect.bottom, 0.5f)
    }

    @Test
    fun `under an ancestor's scale the window rect is the scaled list without its scaled padding`() {
        scale = 0.5f
        show()

        val rect = checkNotNull(window())
        assertEquals(200 * density * 0.5f, firstBounds.width, 0.5f)
        assertEquals(firstBounds.left, rect.left, 0.5f)
        assertEquals(firstBounds.right, rect.right, 0.5f)
        assertEquals(firstBounds.top + 40 * density * 0.5f, rect.top, 0.5f)
        assertEquals(firstBounds.bottom - 60 * density * 0.5f, rect.bottom, 0.5f)
    }

    @Test
    fun `the same rect instance is returned while the list has not moved or changed`() {
        show()

        val first = checkNotNull(window())
        composeRule.waitForIdle()

        assertSame(first, window())
        assertSame(first, window())
    }

    @Test
    fun `a moved list gives a new rect at its new position`() {
        show()
        val before = checkNotNull(window())

        shift = 25
        composeRule.waitForIdle()

        val after = checkNotNull(window())
        assertNotSame(before, after)
        assertEquals(before.left + 25 * density, after.left, 0.5f)
        assertEquals(before.right + 25 * density, after.right, 0.5f)
        assertEquals(before.top, after.top, 0.5f)
        assertEquals(before.bottom, after.bottom, 0.5f)
        assertSame(after, window())
    }

    @Test
    fun `a resized list gives a new rect with its new height`() {
        show()
        val before = checkNotNull(window())

        height = 380
        composeRule.waitForIdle()

        val after = checkNotNull(window())
        assertNotSame(before, after)
        assertEquals(before.top, after.top, 0.5f)
        assertEquals(before.bottom + 80 * density, after.bottom, 0.5f)
        assertSame(after, window())
    }

    @Test
    fun `changed padding gives a new rect with the new insets`() {
        show()
        val before = checkNotNull(window())

        topPadding = 70
        bottomPadding = 20
        composeRule.waitForIdle()

        val after = checkNotNull(window())
        assertNotSame(before, after)
        assertEquals(before.left, after.left, 0.5f)
        assertEquals(before.right, after.right, 0.5f)
        assertEquals(before.top + 30 * density, after.top, 0.5f)
        assertEquals(before.bottom + 40 * density, after.bottom, 0.5f)
        assertEquals(firstBounds.withoutPadding(70, 20), after)
    }

    @Test
    fun `a node that is not attached has no window rect`() {
        assertNull(SharedMediaViewportNode(PaddingValues(top = 40.dp, bottom = 60.dp)).windowBounds())
    }
}
