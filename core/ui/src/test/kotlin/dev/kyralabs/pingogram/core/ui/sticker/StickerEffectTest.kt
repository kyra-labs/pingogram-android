package dev.kyralabs.pingogram.core.ui.sticker

import android.content.ComponentName
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FileState
import kotlinx.coroutines.Dispatchers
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
import org.robolectric.annotation.GraphicsMode
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit

/** [StickerEffect] on screen: it fills its size from smaller bitmaps, reports its start and end, lets taps through. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class StickerEffectTest {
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

    private val files = FakeStickerFiles().apply { state.value = FileState.Downloaded("effect.tgs", size = 100) }

    // The frames follow the clock that the test moves.
    private val clock =
        object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
            override fun read() = composeRule.mainClock.currentTime
        }
    private val stickers by lazy {
        AnimatedStickers(files, { Red }, renderDispatcher = Dispatchers.Unconfined, timeSource = clock)
    }
    private var starts = 0
    private var ends = 0
    private var taps = 0
    private var shows by mutableStateOf(true)

    @Test
    fun `fills its whole size, starts once, then ends once and shows nothing`() {
        show()
        drawUntil { starts > 0 }

        val playing = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        assertEquals(EFFECT_DP * 3, playing.width)
        // Below the shadow that the test window's title bar casts on its top.
        for (y in listOf(playing.height / 2, playing.height - 1)) {
            assertEquals(listOf(Color.Red, Color.Red), listOf(playing[0, y], playing[playing.width - 1, y]))
        }

        drawUntil { ends > 0 }
        composeRule.mainClock.advanceTimeBy(AFTER_MILLIS)
        assertEquals(listOf(1, 1), listOf(starts, ends))
        val over = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        assertTrue(over[0, over.height / 2] != Color.Red)
    }

    @Test
    fun `a tap on it reaches what is below`() {
        show()
        drawUntil { starts > 0 }

        composeRule.onNodeWithTag(BELOW).performClick()

        assertEquals(1, taps)
    }

    @Test
    fun `says nothing more once it left, and gives its place back`() {
        show()
        drawUntil { starts > 0 }

        shows = false
        composeRule.mainClock.advanceTimeBy(AFTER_MILLIS)

        assertEquals(0, ends)
        assertEquals(AnimatedStickers.MAX_ANIMATING, stickers.slots.availablePermits)
        assertEquals(AnimatedStickers.MAX_EFFECTS, stickers.effects.availablePermits)
    }

    private fun show() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { Content() }
    }

    /** Moves the clock a frame at a time; Robolectric draws nothing by itself, only for a picture. */
    private fun drawUntil(condition: () -> Boolean) {
        repeat(MAX_FRAMES) {
            if (condition()) return
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onRoot().captureToImage()
        }
        assertTrue("Not in time", condition())
    }

    @Composable
    private fun Content() {
        Box {
            Box(Modifier.size(EFFECT_DP.dp).testTag(BELOW).clickable { taps++ })
            Box(Modifier.size(EFFECT_DP.dp).testTag(TAG)) {
                if (shows) {
                    StickerEffect(
                        stickers = stickers,
                        fileId = 1,
                        onEnd = { ends++ },
                        modifier = Modifier.fillMaxSize(),
                        onStart = { starts++ },
                    )
                }
            }
        }
    }

    /** Half a second of red. */
    private object Red : StickerAnimation {
        override val frameCount = 15
        override val frameRate = 30f
        override val byteCount = 1

        override fun newRenderer() =
            StickerFrameRenderer { _: Int, bitmap: Bitmap ->
                bitmap.eraseColor(Color.Red.toArgb())
                true
            }
    }

    private companion object {
        const val TAG = "effect"
        const val BELOW = "below"

        /** 1,008 pixels at 3 pixels per dp: more than the bitmaps' 512. */
        const val EFFECT_DP = 336
        const val AFTER_MILLIS = 1_000L
        const val MAX_FRAMES = 100
    }
}
