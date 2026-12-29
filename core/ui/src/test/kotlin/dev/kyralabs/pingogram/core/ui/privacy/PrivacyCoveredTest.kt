package dev.kyralabs.pingogram.core.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The fill that covers before Android 12 ([privacyCovered]): none, part and all of it, on green over white. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PrivacyCoveredTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration(withoutActionBar = true)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `before Android 12 a whole cover draws its color in its shape and nothing of what is under it`() {
        val pixels = draw(amount = 1f)

        assertEquals(Color.Blue, pixels[pixels.width / 2, pixels.height / 2])
        // Outside the shape: had the content been drawn, it would show here.
        assertEquals(Color.White, pixels[0, 0])
        assertEquals(Color.White, pixels[pixels.width - 1, pixels.height - 1])
    }

    @Test
    fun `before Android 12 no cover leaves the content untouched`() {
        val pixels = draw(amount = 0f)

        for (x in 0 until pixels.width) {
            for (y in 0 until pixels.height) assertEquals(Color.Green, pixels[x, y])
        }
    }

    @Test
    fun `before Android 12 part of a cover lets the content show through it`() {
        val pixels = draw(amount = 0.5f)

        val centre = pixels[pixels.width / 2, pixels.height / 2]
        assertTrue("$centre", centre.green > 0f && centre.blue > 0f)
        assertEquals(Color.Green, pixels[0, 0])
    }

    /** A green box under a blue round-ended cover, as much of it as [amount]. */
    private fun draw(amount: Float): PixelMap {
        val cover = PrivacyCover(radius = 8.dp, color = Color.Blue, shape = CircleShape)
        composeRule.setContent {
            Box(Modifier.testTag(TAG).background(Color.White)) {
                Box(Modifier.size(80.dp, 40.dp).privacyCovered(cover) { amount }.background(Color.Green))
            }
        }
        return composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
    }

    private companion object {
        const val TAG = "covered"
    }
}
