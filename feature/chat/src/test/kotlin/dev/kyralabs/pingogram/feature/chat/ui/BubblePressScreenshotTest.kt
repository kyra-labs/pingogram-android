package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a bubble with a finger on it ([pressLayer], `docs/DESIGN_SYSTEM.md` §6 "Message actions"), received and
 * sent, light and dark, in brand colors. The finger stays without its press ever becoming a long one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubblePressScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun receivedLight() = capture("received.light", RECEIVED, ThemeMode.Light)

    @Test
    fun receivedDark() = capture("received.dark", RECEIVED, ThemeMode.Dark)

    @Test
    fun sentLight() = capture("sent.light", SENT, ThemeMode.Light)

    @Test
    fun sentDark() = capture("sent.dark", SENT, ThemeMode.Dark)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        text: String,
        themeMode: ThemeMode,
    ) {
        composeRule.setContent {
            val config = LocalViewConfiguration.current
            val patient =
                object : ViewConfiguration by config {
                    override val longPressTimeoutMillis = Long.MAX_VALUE / 2
                }
            CompositionLocalProvider(LocalViewConfiguration provides patient) {
                PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                    ChatScreen(state = ChatPreviewData.privateChat, onEvent = {}, onBack = {})
                }
            }
        }
        composeRule.onNodeWithText(text, useUnmergedTree = true).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        /** Ada's and the user's messages 10 and 6 in the private chat. */
        const val RECEIVED = "Is the meetup still on for tonight?"
        const val SENT = "Morning! I finished the draft of the talk."
        const val SETTLE_MILLIS = 1_000L
    }
}
