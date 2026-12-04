package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the conversation's top bar in both header styles (owner decision 2026-12-04, `docs/DESIGN_SYSTEM.md`
 * §13.5): a private chat, a group, a channel, a secret chat, a forum's topic list, selection mode and connecting
 * ([ChatTopBarGallery]), light and dark, right to left and at 200% font.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT_TALL)
class ChatTopBarScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun compactLight() = capture(ChatHeaderStyle.Compact, ScreenshotVariant.Light)

    @Test
    fun compactDark() = capture(ChatHeaderStyle.Compact, ScreenshotVariant.Dark)

    @Test
    fun compactRtl() = capture(ChatHeaderStyle.Compact, ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun compactFontScale200() = capture(ChatHeaderStyle.Compact, ScreenshotVariant.Light, "fontScale200.")

    @Test
    fun detailedLight() = capture(ChatHeaderStyle.Detailed, ScreenshotVariant.Light)

    @Test
    fun detailedDark() = capture(ChatHeaderStyle.Detailed, ScreenshotVariant.Dark)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        style: ChatHeaderStyle,
        variant: ScreenshotVariant,
        prefix: String = "",
    ) {
        composeRule.setContent { ScreenshotTheme(variant) { ChatTopBarGallery(style) } }
        composeRule.waitForIdle()
        val name = style.name.replaceFirstChar { it.lowercase() }
        captureScreenRoboImage(goldenPath(javaClass, "$name.$prefix${variant.goldenName}"))
    }
}
