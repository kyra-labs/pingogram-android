package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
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

/**
 * A flight that stays at a bubble with rounded corners whose lower part is over a bar, while the scrim rises: the
 * bands around the message area still clip to the corners, and the bands meet without a seam.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightUnderBarsCornersTest {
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
    private val end = MediaFlightEnd(BUBBLE, BUBBLE, MediaFlightCorners(RADIUS, RADIUS, RADIUS, RADIUS))
    private lateinit var scope: CoroutineScope
    private var origin = Offset.Zero

    private fun show() {
        flight.still =
            ImageBitmap(STILL_SIZE, STILL_SIZE).also {
                Canvas(it).drawRect(0f, 0f, STILL_SIZE.toFloat(), STILL_SIZE.toFloat(), Paint().apply { color = STILL })
            }
        composeRule.setContent {
            scope = rememberCoroutineScope()
            val density = LocalDensity.current
            val width = with(density) { WIDTH.toDp() }
            val height = with(density) { HEIGHT.toDp() }
            val bar = with(density) { BAR_HEIGHT.toDp() }
            CompositionLocalProvider(LocalMediaFlight provides flight) {
                Box(Modifier.size(width, height).background(BACKGROUND).testTag(TAG)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .sharedMediaViewport(PaddingValues(bottom = bar))
                            .drawBehind {
                                drawRect(
                                    BAR,
                                    Offset(0f, HEIGHT - BAR_HEIGHT.toFloat()),
                                    Size(size.width, BAR_HEIGHT.toFloat()),
                                )
                            },
                    )
                    MediaFlightStandIn(flight)
                }
            }
        }
        composeRule.mainClock.autoAdvance = false
        origin =
            composeRule
                .onNodeWithTag(TAG)
                .fetchSemanticsNode()
                .layoutInfo.coordinates
                .positionInWindow()
        composeRule.runOnIdle {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                flight.open({ end.shifted(origin) }, { end.shifted(origin) }, specs)
            }
        }
    }

    private fun MediaFlightEnd.shifted(by: Offset) =
        copy(picture = picture.translate(by), visible = visible.translate(by))

    private fun step(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
    }

    private fun PixelMap.assertAt(
        x: Int,
        y: Int,
        expected: Color,
    ) {
        val actual = this[x, y]
        val off =
            maxOf(
                abs(actual.red - expected.red),
                abs(actual.green - expected.green),
                abs(actual.blue - expected.blue),
            )
        assertTrue("($x, $y) is $actual, expected $expected", off <= TOLERANCE)
    }

    private fun stepToMidScrim(): PixelMap {
        var pixels = step()
        var frames = 0
        while (!(flight.scrim > 0.3f && flight.scrim < 0.8f) && frames < MAX_FRAMES) {
            pixels = step()
            frames++
        }
        assertTrue("scrim never mid: ${flight.scrim}", frames < MAX_FRAMES)
        return pixels
    }

    @Test
    fun `the outside band is clipped to the rounded corners and the bands meet without a seam`() {
        show()

        val pixels = stepToMidScrim()

        val a = flight.scrim
        val blend =
            Color(
                STILL.red * a + BAR.red * (1f - a),
                STILL.green * a + BAR.green * (1f - a),
                STILL.blue * a + BAR.blue * (1f - a),
            )
        val left = BUBBLE.left.toInt()
        val bottom = BUBBLE.bottom.toInt()
        val centre = BUBBLE.center.x.toInt()
        // Over the bar the picture is a blend, and the corner outside the arc is the bar alone.
        pixels.assertAt(centre, bottom - INSET, blend)
        pixels.assertAt(left + 2, bottom - 2, BAR)
        pixels.assertAt(BUBBLE.right.toInt() - 3, bottom - 2, BAR)
        // In the message area the corner outside the arc is the backdrop, and inside it the picture.
        pixels.assertAt(left + 2, BUBBLE.top.toInt() + 2, BACKGROUND)
        pixels.assertAt(centre, BUBBLE.top.toInt() + INSET, STILL)
        // The seam between the area and the bar: every column of the picture changes at the same row.
        for (x in listOf(left + RADIUS.toInt(), centre, BUBBLE.right.toInt() - RADIUS.toInt() - 1)) {
            pixels.assertAt(x, EDGE_ROW - 1, STILL)
            pixels.assertAt(x, EDGE_ROW, blend)
        }
    }

    private companion object {
        const val TAG = "scene"
        const val WIDTH = 400
        const val HEIGHT = 800
        const val BAR_HEIGHT = 100
        const val EDGE_ROW = HEIGHT - BAR_HEIGHT
        const val RADIUS = 40f
        const val INSET = 10
        const val STILL_SIZE = 8
        const val MAX_FRAMES = 300
        const val TOLERANCE = 3f / 255f
        val BUBBLE = Rect(100f, 640f, 300f, 760f)
        val BACKGROUND = Color.Blue
        val BAR = Color(0xFF808080)
        val STILL = Color.Red
    }
}
