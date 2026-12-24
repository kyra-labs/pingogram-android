package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chats.ui.goldenPath
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the holidays' snow in the Chats header (`REQUIREMENTS.md` FR-X31), its time held: just started, in the
 * middle and just before its end, then the middle in the other looks. The shortcut chips show in all of them.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HolidaySnowScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun startedLight() = capture("startedLight", STARTED)

    @Test
    fun middleLight() = capture("middleLight", MIDDLE)

    @Test
    fun endingLight() = capture("endingLight", ENDING)

    @Test
    fun middleDark() = capture("middleDark", MIDDLE, ScreenshotVariant.Dark)

    @Test
    fun middleRtl() = capture("middleRtl", MIDDLE, ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun middleFontScale200() = capture("middleFontScale200", MIDDLE)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun middleDarkFontScale200() = capture("middleDarkFontScale200", MIDDLE, ScreenshotVariant.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun middleRtlFontScale200() = capture("middleRtlFontScale200", MIDDLE, ScreenshotVariant.Rtl)

    private fun capture(
        name: String,
        time: Float,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
    ) {
        val scaffold = HolidaySnowScaffold().apply { summary = ChatListPreviewData.summaryWithPages }
        composeRule.setContent { scaffold.Content(variant) }
        composeRule.runOnIdle { scaffold.snow.fall = Snowfall(snowPieces()).also { it.time = time } }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val STARTED = 900f
        const val MIDDLE = 2_500f
        const val ENDING = 3_900f
    }
}
