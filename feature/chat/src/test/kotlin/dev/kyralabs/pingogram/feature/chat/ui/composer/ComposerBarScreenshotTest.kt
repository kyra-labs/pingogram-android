package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.bot.ComposerBotButton
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.preview.SendAsPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the composer's bar where it is fullest (`docs/DESIGN_SYSTEM.md` §6 Composer): with the send-as avatar, the
 * bots' button and attach on a phone 360 dp wide, also at 200% font and right to left; and with more text than it
 * grows to, scrolled to its end, the text fading out at the top.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerBarScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun everyButton() = capture(ScreenshotVariant.Light, "everyButton.light")

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun everyButtonDark() = capture(ScreenshotVariant.Dark, "everyButton.dark")

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun everyButtonRtl() = capture(ScreenshotVariant.Rtl, "everyButton.rtl")

    @Test
    @Config(qualifiers = SMALL_PHONE, fontScale = FONT_SCALE_200)
    fun everyButtonFontScale200() = capture(ScreenshotVariant.Light, "everyButton.fontScale200")

    @Test
    fun longText() = capture(ScreenshotVariant.Light, "longText.light", LONG_TEXT)

    @Test
    fun longTextDark() = capture(ScreenshotVariant.Dark, "longText.dark", LONG_TEXT)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun longTextFontScale200() = capture(ScreenshotVariant.Light, "longText.fontScale200", LONG_TEXT)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String,
        typed: String = "",
    ) {
        val text = ComposerText(FormattedText("", persistentListOf()))
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatScreen(state = everyButton, onEvent = {}, onBack = {}, composerText = text)
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            text.state.edit {
                append(typed)
                placeCursorAtEnd()
            }
        }
        // To its end, as it is while typing there, without the focus and its blinking cursor.
        if (typed.isNotEmpty()) {
            composeRule.onNode(hasSetTextAction()).performTouchInput { repeat(SWIPES) { swipeUp() } }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        /** A small phone, narrower than [COMPACT]. */
        const val SMALL_PHONE = "w360dp-h740dp-xxhdpi"

        /** More than the long text is tall. */
        const val SWIPES = 6

        val LONG_TEXT = (1..9).joinToString("\n") { "$it. A line of a long message" }

        /** A group whose user sends as a channel, with a bot that takes commands. */
        val everyButton: ChatUiState =
            SendAsPreviewData.groupChat.let { chat ->
                val composer = chat.composer as ComposerUiState.Available
                chat.copy(composer = composer.copy(bot = ComposerBotButton.Commands))
            }
    }
}
