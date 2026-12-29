package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the message menu over a message three screens tall, held in its middle (`docs/DESIGN_SYSTEM.md` §6
 * "Message actions"): light, dark, at 200% font scale and on a small phone, where the menu leaves the message a few
 * lines; and with both, where the menu scrolls and fades out at its cut edge. Brand colors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TallMessageMenuScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light")

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200")

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun smallPhone() = capture("smallPhone")

    @Test
    @Config(qualifiers = SMALL_PHONE, fontScale = FONT_SCALE_200)
    fun smallPhoneFontScale200() = capture("smallPhone.fontScale200")

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
    ) {
        val robot = TallMessageRobot(composeRule)
        robot.sheet = ChatPreviewData.incomingMessageActions
        robot.setScreen(themeMode = themeMode)
        robot.scrollTopTo(with(composeRule.density) { TOP.toPx() })
        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, HELD.toPx())) }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val FONT_SCALE_200 = 2f
        const val SMALL_PHONE = "w360dp-h640dp-xxhdpi"

        /** Where the message's top is scrolled to, and where it is held. */
        val TOP = (-800).dp
        val HELD = 300.dp
    }
}
