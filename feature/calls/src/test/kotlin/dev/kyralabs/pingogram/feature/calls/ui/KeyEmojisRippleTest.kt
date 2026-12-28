package dev.kyralabs.pingogram.feature.calls.ui

import android.content.ComponentName
import android.graphics.drawable.RippleDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.allViews
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/**
 * [keyEmojisRippleRadius]: a tap on the call key's emojis highlights their whole pill, as large as the tap makes it
 * and as it gets small again. On Android 14 a ripple keeps the middle it started with; on Android 11 it follows the
 * pill's and has a hard edge, as Samsung's still does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xxhdpi", sdk = [ANDROID_11, ANDROID_14])
class KeyEmojisRippleTest {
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

    private val pill get() = composeRule.onNode(hasClickAction())

    // What Android keeps of a press: the ripple's middle and radius

    @Test
    fun `the ripple reaches the far corner of the large pill, and not further`() {
        val (needed, radius) = growUnderTheFinger()

        assertEquals(needed, radius, ROUNDING)
    }

    @Test
    fun `right to left, the ripple reaches the far corner of the large pill, and not further`() {
        val (needed, radius) = growUnderTheFinger(LayoutDirection.Rtl)

        assertEquals(needed, radius, ROUNDING)
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font size, the ripple reaches the far corner of the large pill`() {
        val (needed, radius) = growUnderTheFinger()

        assertTrue("$radius of $needed", radius >= needed - ROUNDING)
    }

    // What it covers, drawn

    @Test
    @Config(sdk = [ANDROID_11])
    fun `pressed at its start, the pill is covered to both ends once it is large`() {
        setKey()
        press { Offset(1f, centerY) }
        toggle()

        assertCovered()
    }

    @Test
    @Config(sdk = [ANDROID_11])
    fun `the large pill is covered to both ends`() {
        setKey()
        toggle()
        settle()
        press { Offset(width - 1f, centerY) }

        assertCovered()
    }

    @Test
    @Config(sdk = [ANDROID_11])
    fun `the large pill is covered to both ends as it gets small`() {
        setKey()
        toggle()
        settle()
        press { Offset(width - 1f, centerY) }
        toggle()

        assertCovered()
    }

    /** What the ripple of a press on the small pill needs to cover it once large, and the radius it has. */
    private fun growUnderTheFinger(direction: LayoutDirection = LayoutDirection.Ltr): Pair<Float, Float> {
        setKey(direction)
        press { Offset(1f, centerY) }
        composeRule.waitForIdle()
        val ripple = ripples().single()
        val middle = Offset(ripple.bounds.exactCenterX(), ripple.bounds.exactCenterY())
        val radius = ripple.radius.toFloat()
        val small = settle()

        toggle()
        val large = settle()

        assertTrue("It didn't grow", large.width > small.width && large.height > small.height)
        assertEquals("The same ripple while it grows", radius, ripples().single().radius.toFloat(), 0f)
        return hypot(large.width - middle.x, large.height - middle.y) to radius
    }

    /**
     * The whole pill shows the ripple of the finger held on it, once both stand still: every pixel around the symbol
     * and the emojis, which the ripple has the color of.
     */
    private fun assertCovered() {
        val held = settle()
        pill.performTouchInput { cancel() }
        val still = settle()

        assertEquals(still.width to still.height, held.width to held.height)
        val background = still[still.width / 2, 2]
        val around = still.pill().filter { (x, y) -> still[x, y] == background }
        val missing = around.filter { (x, y) -> still[x, y] == held[x, y] }
        assertTrue("${missing.size} of ${around.size} pixels not covered", missing.isEmpty())
    }

    /** The pixels of this picture of the pill within it, but for its edge. */
    private fun PixelMap.pill(): List<Pair<Int, Int>> {
        val radius = height / 2f
        val pixels = (0 until width).flatMap { x -> (0 until height).map { x to it } }
        return pixels.filter { (x, y) ->
            val pastStraight = maxOf(radius - x, x - (width - radius), 0f)
            hypot(pastStraight, y - radius) < radius - 2
        }
    }

    private fun setKey(direction: LayoutDirection = LayoutDirection.Ltr) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PingogramTheme(dynamicColor = false) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        KeyEmojis(listOf("😀", "🐶", "🍎", "🚗"), "Compare these")
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun press(at: TouchInjectionScope.() -> Offset) {
        pill.performTouchInput { down(at()) }
    }

    /** What a tap does, while the finger of [press] stays down. */
    private fun toggle() {
        pill.performSemanticsAction(SemanticsActions.OnClick)
    }

    /**
     * The pill once it and its ripple stand still. A ripple only moves on in frames that are drawn, and by the time
     * they really take, so no fixed number of them is enough.
     */
    private fun settle(): PixelMap {
        composeRule.mainClock.autoAdvance = false
        val first = List(GROWING_FRAMES) { frame() }
        var last = first.last()
        var still = 0
        var drawn = first.size
        while (still < STILL_FRAMES) {
            val next = frame()
            still = if (next.buffer.contentEquals(last.buffer)) still + 1 else 0
            last = next
            drawn++
            check(drawn < MOST_FRAMES) { "Still moving after $drawn frames" }
        }
        composeRule.mainClock.autoAdvance = true
        return last
    }

    /** Draws the next frame of the pill's clock and of Android's. */
    private fun frame(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        ShadowLooper.idleMainLooper(FRAME_MILLIS, TimeUnit.MILLISECONDS)
        return pill.captureToImage().toPixelMap()
    }

    /** The ripples Compose has Android draw, each the background of a view of its own. */
    private fun ripples(): List<RippleDrawable> =
        composeRule.activity.window.decorView.allViews
            .mapNotNull { it.background as? RippleDrawable }
            .toList()

    private companion object {
        /** Of the pill's size and of the radius to whole pixels. */
        const val ROUNDING = 2f
        const val FRAME_MILLIS = 16L

        /** Enough for the pill's spring to play out. */
        const val GROWING_FRAMES = 40

        /** The ripple changes in every few frames until it is done. */
        const val STILL_FRAMES = 15
        const val MOST_FRAMES = 1000
    }
}

private const val ANDROID_11 = 30
private const val ANDROID_14 = 34
