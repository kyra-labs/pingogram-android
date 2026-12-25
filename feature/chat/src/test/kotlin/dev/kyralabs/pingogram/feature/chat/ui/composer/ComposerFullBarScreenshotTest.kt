package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the composer's bar as full as it gets (`docs/DESIGN_SYSTEM.md` §6 Composer): a reply strip, a link preview
 * strip and the open attach menu above the field, on a phone 360 dp wide, in light, dark and at 200% font.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp-xxhdpi")
class ComposerFullBarScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun narrow() = capture(ScreenshotVariant.Light, "narrow")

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
        val chat = ChatPreviewData.privateChat
        val composer =
            ComposerUiState.Available(
                canSchedule = true,
                bar = ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain("Is the meetup still on?")),
                linkPreview = ComposerLinkStrip("Example", "How to bake bread at home, step by step"),
                attachOptions = AttachOption.entries.toImmutableList(),
            )
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatScreen(state = chat.copy(composer = composer), onEvent = {}, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Attach").performClick()
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }
}
