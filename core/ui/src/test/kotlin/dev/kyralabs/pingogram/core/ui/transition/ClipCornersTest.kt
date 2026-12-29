package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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

/** [clipCorners]: cuts as `Modifier.clip` does, whatever corners differ, without a seam between its parts. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ClipCornersTest {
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

    @Test
    fun `it cuts as a clip does`() {
        var shape by mutableStateOf<CornerBasedShape>(RoundedCornerShape(0.dp))
        var direction by mutableStateOf(LayoutDirection.Ltr)
        var parts by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.background(Color.White).testTag(TAG)) {
                    val cut = if (parts) Modifier.clipCorners(shape) { true } else Modifier.clip(shape)
                    Box(cut.size(SIDE.dp).background(Color.Black))
                }
            }
        }
        for (corners in SHAPES) {
            for (reading in LayoutDirection.entries) {
                shape = corners
                direction = reading
                parts = false
                val expected = picture()
                parts = true
                assertClose("$corners $reading", expected, picture())
            }
        }
    }

    @Test
    fun `off it cuts nothing, and it follows its shape in the draw phase`() {
        var on by mutableStateOf(false)
        composeRule.setContent {
            Box(Modifier.background(Color.White).testTag(TAG)) {
                val cut = Modifier.clipCorners(RoundedCornerShape(SIDE.dp)) { on }
                Box(cut.size(SIDE.dp).background(Color.Black))
            }
        }
        assertTrue(picture()[1, 1].red < HALF)

        on = true

        assertTrue(picture()[1, 1].red > HALF)
    }

    private fun picture(): PixelMap = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()

    /** The same picture, but for how the edges are smoothed; anything more is a seam or a gap. */
    private fun assertClose(
        what: String,
        expected: PixelMap,
        actual: PixelMap,
    ) {
        val worst =
            (0 until expected.height).maxOf { y ->
                (0 until expected.width).maxOf { x -> abs(expected[x, y].red - actual[x, y].red) }
            }
        assertTrue("$what: $worst", worst < SMOOTHING)
    }

    private companion object {
        const val TAG = "page"
        const val SIDE = 60
        const val SMOOTHING = 0.05f
        const val HALF = 0.5f
        val SHAPES =
            listOf(
                RoundedCornerShape(0.dp),
                RoundedCornerShape(30.dp),
                RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
                RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
                RoundedCornerShape(topStart = 4.dp, topEnd = 12.dp, bottomEnd = 20.dp, bottomStart = 0.dp),
            )
    }
}
