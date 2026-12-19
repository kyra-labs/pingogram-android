package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
import kotlin.math.abs

/** A bubble's [mediaOrigin] in a real layout: what the flight reads from it, and the hole it leaves while away. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaOriginTest {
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
    private val specs =
        MediaFlightSpecs(
            ExpressiveMotionScheme.defaultSpatialSpec(),
            ExpressiveMotionScheme.defaultEffectsSpec(),
            ExpressiveMotionScheme.fastEffectsSpec(),
        )
    private val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 16.dp)
    private var picture: ImageBitmap? = null
    private var messageId by mutableStateOf(ID)
    private var present by mutableStateOf(true)
    private var left by mutableStateOf(LEFT)
    private lateinit var scope: CoroutineScope
    private var compositions = 0

    private fun show(
        provided: MediaFlight? = flight,
        framesByHand: Boolean = false,
    ) {
        composeRule.setContent {
            scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalMediaFlight provides provided) {
                Box(Modifier.size(PARENT_SIZE.dp).background(BACKGROUND).testTag(PARENT)) {
                    if (present) Media(messageId, shape)
                }
            }
        }
        composeRule.mainClock.autoAdvance = !framesByHand
    }

    @Composable
    private fun Media(
        id: Long,
        shape: CornerBasedShape,
    ) {
        SideEffect { compositions++ }
        Box(
            Modifier
                .offset { IntOffset(left, TOP) }
                .size(with(LocalDensity.current) { WIDTH.toDp() }, with(LocalDensity.current) { HEIGHT.toDp() })
                .mediaOrigin(id, shape)
                .background(FILL),
        ) {
            Box(Modifier.matchParentSize().mediaOriginPicture { picture })
        }
    }

    private fun parentOrigin(): Offset =
        composeRule
            .onNodeWithTag(PARENT)
            .fetchSemanticsNode()
            .layoutInfo.coordinates
            .positionInWindow()

    private fun pixels(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return composeRule.onNodeWithTag(PARENT).captureToImage().toPixelMap()
    }

    private fun PixelMap.assertCentre(expected: Color) {
        val x = left + WIDTH / 2
        val y = TOP + HEIGHT / 2
        val actual = this[x, y]
        val off =
            maxOf(
                abs(actual.red - expected.red),
                abs(actual.green - expected.green),
                abs(actual.blue - expected.blue),
            )
        assertTrue("($x, $y) is $actual, expected $expected", off <= TOLERANCE)
    }

    private fun bitmap(
        width: Int,
        height: Int,
    ) = ImageBitmap(width, height)

    private fun expectedVisible() =
        Rect(Offset(left.toFloat(), TOP.toFloat()) + parentOrigin(), Size(WIDTH.toFloat(), HEIGHT.toFloat()))

    @Test
    fun `the origin is the box's place in the window with the shape's corners in pixels`() {
        show()
        composeRule.waitForIdle()

        val end = checkNotNull(flight.origin(ID))

        assertEquals(expectedVisible(), end.visible)
        assertEquals(MediaFlightCorners(12f, 24f, 36f, 48f), end.corners)
    }

    @Test
    fun `without a picture the picture is the visible part`() {
        picture = null
        show()
        composeRule.waitForIdle()

        val end = checkNotNull(flight.origin(ID))

        assertEquals(end.visible, end.picture)
    }

    @Test
    fun `a picture of another aspect ratio is cropped to fill the visible part`() {
        picture = bitmap(WIDTH * 2, HEIGHT)
        show()
        composeRule.waitForIdle()

        val end = checkNotNull(flight.origin(ID))

        assertEquals(cropFill(end.visible, WIDTH * 2, HEIGHT), end.picture)
        assertTrue(end.picture.width > end.visible.width)
    }

    @Test
    fun `the origin picture is the one the lambda returns`() {
        val still = bitmap(8, 8)
        picture = still
        show()
        composeRule.waitForIdle()

        assertSame(still, flight.originPicture(ID))
    }

    @Test
    fun `an unknown message has no origin and no picture`() {
        picture = bitmap(8, 8)
        show()
        composeRule.waitForIdle()

        assertNull(flight.origin(OTHER_ID))
        assertNull(flight.originPicture(OTHER_ID))
    }

    @Test
    fun `moving the box moves the origin on the next read without recomposing`() {
        show()
        composeRule.waitForIdle()
        val before = checkNotNull(flight.origin(ID)).visible
        val count = compositions

        composeRule.runOnIdle { left += SHIFT }
        composeRule.waitForIdle()

        val after = checkNotNull(flight.origin(ID)).visible
        assertEquals(before.left + SHIFT, after.left, 0.5f)
        assertEquals(before.top, after.top, 0.5f)
        assertEquals(count, compositions)
    }

    @Test
    fun `while its message is away the box draws nothing and is drawn again when it is not`() {
        show(framesByHand = true)
        composeRule.waitForIdle()
        val count = compositions
        pixels().assertCentre(FILL)

        flight.away = ID
        pixels().assertCentre(BACKGROUND)

        flight.away = null
        pixels().assertCentre(FILL)
        assertEquals(count, compositions)
    }

    @Test
    fun `another message away leaves the box drawn`() {
        show(framesByHand = true)
        composeRule.waitForIdle()
        val count = compositions

        flight.away = OTHER_ID

        pixels().assertCentre(FILL)
        assertEquals(count, compositions)
    }

    @Test
    fun `once the closing media has landed the box draws again though its message is still away`() {
        show(framesByHand = true)
        composeRule.waitForIdle()
        flight.away = ID
        val viewer = MediaFlightEnd(Rect(0f, 0f, 1f, 1f).translate(Offset(0f, VIEWER_TOP)))
        launch { flight.open({ flight.origin(ID) }, { viewer }, specs) }
        stepWhile { flight.phase == MediaFlightPhase.Opening }
        pixels().assertCentre(BACKGROUND)

        launch { flight.close(specs) }
        stepWhile { !flight.landed && flight.phase == MediaFlightPhase.Closing }

        assertTrue("never landed", flight.landed)
        assertEquals(ID, flight.away)
        pixels().assertCentre(FILL)
    }

    @Test
    fun `a box taken out of the composition is no longer an origin`() {
        show()
        composeRule.waitForIdle()
        assertNotNull(flight.origin(ID))

        composeRule.runOnIdle { present = false }
        composeRule.waitForIdle()

        assertNull(flight.origin(ID))
    }

    @Test
    fun `changing the message moves the registration to the new one`() {
        show()
        composeRule.waitForIdle()

        composeRule.runOnIdle { messageId = OTHER_ID }
        composeRule.waitForIdle()

        assertNull(flight.origin(ID))
        assertNotNull(flight.origin(OTHER_ID))
    }

    @Test
    fun `without a flight in the composition the box draws normally`() {
        show(provided = null, framesByHand = true)
        composeRule.waitForIdle()

        pixels().assertCentre(FILL)
        assertNull(flight.origin(ID))
    }

    private fun launch(block: suspend () -> Unit) {
        composeRule.runOnIdle { scope.launch(start = CoroutineStart.UNDISPATCHED) { block() } }
    }

    private fun stepWhile(condition: () -> Boolean) {
        var frames = 0
        while (condition() && frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            frames++
        }
        assertTrue("still going after $frames frames", frames < MAX_FRAMES)
    }

    private companion object {
        const val PARENT = "parent"
        const val ID = 7L
        const val OTHER_ID = 8L
        const val PARENT_SIZE = 300
        const val LEFT = 90
        const val TOP = 120
        const val WIDTH = 300
        const val HEIGHT = 240
        const val SHIFT = 60
        const val VIEWER_TOP = 600f
        const val MAX_FRAMES = 300
        const val TOLERANCE = 2f / 255f
        val BACKGROUND = Color.Blue
        val FILL = Color.Red
    }
}
