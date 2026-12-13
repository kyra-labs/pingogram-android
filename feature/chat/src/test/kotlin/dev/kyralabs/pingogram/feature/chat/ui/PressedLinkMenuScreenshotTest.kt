package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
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
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a long-pressed link's menu (`docs/DESIGN_SYSTEM.md` §6 "Message actions"), opened by a real long press:
 * on a link of a message's text, light and dark, and at 200% font scale. Brand colors.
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

    /** Long-presses the start of the link that is the whole text of Ada's message. */
    private fun captureTextLink(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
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
        capture(name, state, themeMode, TIME) { Offset(TEXT_START.toPx(), TEXT_TOP.toPx()) }
        assertEquals(LINK, lift.link?.url)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        state: ChatUiState,
        themeMode: ThemeMode,
        bubble: String,
        at: TouchInjectionScope.() -> Offset,
    ) {
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                ChatScreen(state = state, onEvent = {}, onBack = {}, lift = lift)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(bubble, substring = true).performTouchInput { longClick(at()) }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val FONT_SCALE_200 = 2f
        const val LINK = "https://developer.android.com/jetpack/androidx/releases/compose-material3"
        const val TIME = "9:47 AM"

        /** On the first line of the bubble's text, past its padding. */
        val TEXT_START = 48.dp
        val TEXT_TOP = 20.dp
    }
}
