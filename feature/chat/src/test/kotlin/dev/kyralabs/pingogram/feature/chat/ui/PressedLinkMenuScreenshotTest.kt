package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotButtonsPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a long-pressed link's menu (`docs/DESIGN_SYSTEM.md` §6 "Message actions"), opened by a real long press:
 * on a link of a message's text, light and dark, and at 200% font scale; and on a bot's link button. And "Open this
 * link?" after a tap on that link ([TappedLinkDialog]), light and dark, and at 200% font scale. Brand colors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PressedLinkMenuScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val lift = MessageLiftState(showsPartMenus = true)

    @Test
    fun textLinkLight() = captureTextLink("textLink.light")

    @Test
    fun textLinkDark() = captureTextLink("textLink.dark", ThemeMode.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun textLinkFontScale200() = captureTextLink("textLink.fontScale200")

    @Test
    fun tappedLight() = captureTextLink("tapped.light", tap = true)

    @Test
    fun tappedDark() = captureTextLink("tapped.dark", ThemeMode.Dark, tap = true)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun tappedFontScale200() = captureTextLink("tapped.fontScale200", tap = true)

    @Test
    fun buttonLight() = captureButton("button.light")

    @Test
    fun buttonDark() = captureButton("button.dark", ThemeMode.Dark)

    /** Long-presses, or taps if [tap], the start of the link that is the whole text of Ada's message. */
    private fun captureTextLink(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
        tap: Boolean = false,
    ) {
        val state =
            ChatPreviewData.privateChat.copy(
                content =
                    ChatPreviewData.content(
                        ChatPreviewData.bubble(
                            1,
                            LINK,
                            time = TIME,
                            sender = ChatPreviewData.ada,
                            senderId = ChatPreviewData.ADA,
                            entities = listOf(TextEntity(0, LINK.length, TextEntityType.Url)),
                        ),
                    ),
            )
        capture(name, state, themeMode, TIME, tap) { Offset(TEXT_START.toPx(), TEXT_TOP.toPx()) }
        assertEquals(LINK, if (tap) lift.tappedLink else lift.link?.url)
    }

    /** Long-presses "Results", the link button at the start of the poll's second row, in its 48 dp row. */
    private fun captureButton(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
    ) {
        capture(name, BotButtonsPreviewData.conversation, themeMode, POLL_TIME) {
            Offset(width * BUTTON_X, height - BUTTON_ABOVE_BOTTOM.toPx())
        }
        assertEquals(BotButtonsPreviewData.RESULTS_URL, lift.link?.url)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        state: ChatUiState,
        themeMode: ThemeMode,
        bubble: String,
        tap: Boolean = false,
        at: TouchInjectionScope.() -> Offset,
    ) {
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                ChatScreen(state = state, onEvent = {}, onBack = {}, lift = lift)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(bubble, substring = true).performTouchInput {
            if (tap) click(at()) else longClick(at())
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val FONT_SCALE_200 = 2f
        const val LINK = "https://developer.android.com/jetpack/androidx/releases/compose-material3"
        const val TIME = "9:47 AM"
        const val POLL_TIME = "9:42 AM"

        /** On the first line of the bubble's text, past its padding. */
        val TEXT_START = 48.dp
        val TEXT_TOP = 20.dp

        /** "Results": a quarter across the row, in the keyboard's second-to-last row (48 dp rows, 8 dp apart). */
        const val BUTTON_X = 0.25f
        val BUTTON_ABOVE_BOTTOM = 80.dp
    }
}
