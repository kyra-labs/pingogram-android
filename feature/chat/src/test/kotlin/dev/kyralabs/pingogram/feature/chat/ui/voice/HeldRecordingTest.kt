package dev.kyralabs.pingogram.feature.chat.ui.voice

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.VoiceEvent
import dev.kyralabs.pingogram.feature.chat.ui.composer.COMPOSER_BAR_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatBottomBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.reflector.Direct
import org.robolectric.util.reflector.ForType
import org.robolectric.util.reflector.Reflector.reflector
import org.robolectric.util.reflector.Static
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The record button while a finger holds it: it grows into a cookie that swells with the voice, past the bar's edges
 * but not off the screen, and where the finger can slide shows above the bar without moving it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = NARROW)
class HeldRecordingTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var recording by mutableStateOf<VoiceRecordingUiState?>(null)
    private val events = mutableListOf<VoiceEvent>()
    private var primary = Color.Unspecified

    @After
    fun animationsOn() = setAnimations(on = true)

    @Test
    fun `the loudest voice swells the button past the bar, cut off nowhere and clear of the screen's edges`() {
        setBar(level = LOUD)

        val cookie = cookie()

        assertEquals(70f, cookie.diameter.value, 2f)
        // The bar is 64 dp tall and ends 16 dp from the button: cut off there, it would be no larger than that.
        assertTrue("${cookie.bounds}", cookie.bounds.width > 65.dp && cookie.bounds.height > 65.dp)
        assertTrue("${cookie.bounds}", cookie.bounds.right < 360.dp && cookie.bounds.bottom < 640.dp)
    }

    @Test
    fun `right to left it swells the same at the other edge`() {
        setBar(level = LOUD, LayoutDirection.Rtl)

        val cookie = cookie()

        assertEquals(70f, cookie.diameter.value, 2f)
        assertTrue("${cookie.bounds}", cookie.bounds.width > 65.dp && cookie.bounds.height > 65.dp)
        assertTrue("${cookie.bounds}", cookie.bounds.left > 0.dp)
    }

    @Test
    fun `in silence it is as tall as the bar`() {
        setBar(level = 0f)

        assertEquals(64f, cookie().diameter.value, 2f)
    }

    @Test
    fun `with animations off it is there but stays still`() {
        setAnimations(on = false)
        setBar(level = LOUD)

        assertEquals(64f, cookie().diameter.value, 2f)
    }

    @Test
    fun `the bar and the messages above it stay in place as holding starts and ends`() {
        setBar(level = null)
        val before = composeRule.onNodeWithTag(COMPOSER_BAR_TEST_TAG).getBoundsInRoot()
        val area = composeRule.onNodeWithTag(AREA).getBoundsInRoot()

        recording = held(LOUD)
        composeRule.waitForIdle()

        assertEquals(before, composeRule.onNodeWithTag(COMPOSER_BAR_TEST_TAG).getBoundsInRoot())
        assertEquals(area, composeRule.onNodeWithTag(AREA).getBoundsInRoot())
    }

    @Test
    fun `slide to cancel and the lock show above the bar, side by side, while held only`() {
        setBar(level = 0f)
        assertHintsAboveBar()

        recording = VoiceRecordingUiState(isLocked = true)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.voice_slide_to_cancel)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.voice_slide_to_lock)).assertDoesNotExist()
    }

    @Test
    fun `the trash is in its place and works from the first frame after the recording locks`() {
        setBar(level = LOUD)
        val trash = composeRule.onNodeWithContentDescription(string(R.string.voice_delete))
        trash.assertDoesNotExist()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { recording = VoiceRecordingUiState(isLocked = true) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        trash.assertIsDisplayed().performClick()
        val place = trash.getBoundsInRoot()
        repeat(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            assertEquals("frame $it", place, trash.getBoundsInRoot())
        }

        assertEquals(listOf(VoiceEvent.Cancel), events)
    }

    @Test
    fun `nothing shows through slide to cancel until the finger is halfway there`() {
        val drag = RecordDrag()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                drag.towardStart = with(LocalDensity.current) { MaterialTheme.sizes.recordingCancelDistance.toPx() / 2 }
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        HeldRecordingHints(held = true, drag)
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val text = composeRule.onNodeWithText(string(R.string.voice_slide_to_cancel)).captureToImage().toPixelMap()

        val reddest = (0 until text.width).maxOf { x -> (0 until text.height).maxOf { text[x, it].redness() } }
        assertTrue("$reddest", reddest < NEAR)
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font scale they still fit side by side`() {
        setBar(level = 0f)

        assertHintsAboveBar()
    }

    private fun assertHintsAboveBar() {
        val bar = composeRule.onNodeWithTag(COMPOSER_BAR_TEST_TAG).getBoundsInRoot()
        val cancel = composeRule.onNodeWithText(string(R.string.voice_slide_to_cancel)).getBoundsInRoot()
        val lock = composeRule.onNodeWithContentDescription(string(R.string.voice_slide_to_lock)).getBoundsInRoot()
        assertTrue("$cancel $bar", cancel.bottom < bar.top && cancel.left > bar.left)
        assertTrue("$lock $bar", lock.bottom < bar.top && lock.right < bar.right)
        assertTrue("$cancel $lock", cancel.right < lock.left)
        val button = composeRule.onNodeWithContentDescription(string(R.string.voice_record)).getBoundsInRoot()
        assertEquals((button.left + button.right) / 2, (lock.left + lock.right) / 2)
    }

    /** The bar at the bottom of a narrow phone, held at [level], or at rest without one. */
    private fun setBar(
        level: Float?,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        recording = level?.let(::held)
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                PingogramTheme(dynamicColor = false) {
                    primary = MaterialTheme.colorScheme.primary
                    Box(Modifier.fillMaxSize()) {
                        ChatBottomBar(
                            composer = ComposerUiState.Available(canSchedule = true),
                            text = ComposerText(),
                            onSend = {},
                            onFocusChanged = {},
                            modifier = Modifier.align(Alignment.BottomCenter).testTag(AREA),
                            recording = recording,
                            onVoiceEvent = { events += it },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun held(level: Float) = VoiceRecordingUiState(meter = RecordingMeter(recent = floatArrayOf(level)))

    /** Where the solid color is around the button's middle, without the lighter cookie, and the circle around it. */
    private class Cookie(
        val bounds: DpRect,
        val diameter: Dp,
    )

    private fun cookie(): Cookie {
        val button = composeRule.onNodeWithContentDescription(string(R.string.voice_record)).getBoundsInRoot()
        val picture = composeRule.onRoot().captureToImage().asAndroidBitmap()
        return with(composeRule.density) {
            val reach = 44.dp.roundToPx()
            val x = ((button.left + button.right) / 2).roundToPx()
            val y = ((button.top + button.bottom) / 2).roundToPx()
            val solid =
                (x - reach..x + reach)
                    .flatMap { column ->
                        (y - reach..y + reach).map { IntOffset(column, it) }
                    }.filter {
                        it.x in 0 until picture.width && it.y in 0 until picture.height && picture.isSolid(it.x, it.y)
                    }
            val radius = solid.maxOf { hypot((it.x - x).toFloat(), (it.y - y).toFloat()) }
            val bounds =
                DpRect(
                    solid.minOf { it.x }.toDp(),
                    solid.minOf { it.y }.toDp(),
                    solid.maxOf { it.x }.toDp(),
                    solid.maxOf { it.y }.toDp(),
                )
            Cookie(bounds, (radius * 2).toDp())
        }
    }

    private fun Bitmap.isSolid(
        x: Int,
        y: Int,
    ): Boolean {
        val pixel = Color(getPixel(x, y))
        return abs(pixel.red - primary.red) + abs(pixel.green - primary.green) + abs(pixel.blue - primary.blue) < NEAR
    }

    private fun Color.redness() = red - blue

    private fun setAnimations(on: Boolean) =
        reflector(ValueAnimatorDirect::class.java).setDurationScale(if (on) 1f else 0f)

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val AREA = "area"
        const val LOUD = 1f

        /** Frames of the change from held to locked, well past its slowest spring. */
        const val FRAMES = 40

        /** How far a color may be off, over its three channels. */
        const val NEAR = 0.05f
    }
}

/** The platform's own setter, which tells its listeners; Robolectric's only sets the field. */
@ForType(ValueAnimator::class)
internal interface ValueAnimatorDirect {
    @Static
    @Direct
    fun setDurationScale(scale: Float)
}

private const val NARROW = "w360dp-h640dp-xxhdpi"
