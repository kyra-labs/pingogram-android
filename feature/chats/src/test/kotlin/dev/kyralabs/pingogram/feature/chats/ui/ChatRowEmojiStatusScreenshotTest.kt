package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.EmojiStatusFakes
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the users' emoji statuses after their names in the chat list, as their profiles show them: a two-color
 * one beside an online user, a single-color one in the name's color, one on a secret chat; light, dark and at 200%
 * font scale (`REQUIREMENTS.md` §6.3), where the status stays an inline icon's size and the name ellipsizes first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatRowEmojiStatusScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
    ) {
        val renderer = EmojiStatusFakes.renderer()
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalCustomEmoji provides renderer) {
                    ChatListScreen(state = withStatuses, onEvent = {})
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        /** Ada (online), Grace and Alan (a secret chat) with emoji statuses. */
        val statuses = mapOf(2L to EmojiStatusFakes.STAR, 4L to EmojiStatusFakes.HEART, 7L to EmojiStatusFakes.STAR)

        val withStatuses =
            ChatListPreviewData.content.copy(
                content =
                    ChatListPreviewData.mainList.copy(
                        items =
                            ChatListPreviewData.items
                                .map { it.copy(emojiStatusId = statuses[it.id] ?: 0L) }
                                .toImmutableList(),
                    ),
            )
    }
}
