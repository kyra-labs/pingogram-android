package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.feature.chat.ui.CustomEmojiFakes.HEART
import dev.kyralabs.pingogram.feature.chat.ui.CustomEmojiFakes.STAR
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the other user's emoji status after their name in the conversation's top bar, as their profile shows it:
 * a two-color one in light and dark, a single-color one in the title's color, and at 200% font scale
 * (`REQUIREMENTS.md` §6.3), where the status stays an inline icon's size and the name ellipsizes first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatTopBarEmojiStatusScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light, STAR)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark, STAR)

    @Test
    fun singleColorDark() = capture(ScreenshotVariant.Dark, HEART, "singleColorDark")

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, STAR, "fontScale200")

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        emojiStatusId: Long,
        name: String = variant.goldenName,
    ) {
        val renderer = testCustomEmojiRenderer()
        val chat = ChatPreviewData.privateChat
        val state = chat.copy(header = chat.header?.copy(emojiStatusId = emojiStatusId))
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalCustomEmoji provides renderer) {
                    ChatScreen(state = state, onEvent = {}, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }
}
