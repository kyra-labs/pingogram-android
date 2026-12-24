package dev.kyralabs.pingogram.feature.chat.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardTarget
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ForwardPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SharePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareBottomSheet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the forward and share sheets when Send sent nothing because of a slow mode group (`docs/TESTING.md`): the
 * line above the comment in light, dark and high contrast, at 200% font scale, right to left and 360 dp wide.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SendRefusalScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val group = ForwardTarget(GROUP, UiText.Plain("Compose Café"), null, null)
    private val targets = persistentListOf(ForwardPreviewData.targets.first(), group)
    private val refusal = UiText.resource(R.string.forward_slow_mode_one, group.title)
    private val comment = FormattedText("Look at this", persistentListOf())

    @Test
    fun light() = forward(ScreenshotVariant.Light, "light")

    @Test
    fun dark() = forward(ScreenshotVariant.Dark, "dark")

    @Test
    fun highContrast() = forward(ScreenshotVariant.HighContrast, "highContrast")

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = forward(ScreenshotVariant.Light, "fontScale200")

    /** The sheet's own window takes its direction from the device and the app's RTL support, not from the theme. */
    @Test
    @Config(qualifiers = "+ldrtl")
    fun rtl() {
        val info = ApplicationProvider.getApplicationContext<Context>().applicationInfo
        info.flags = info.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
        forward(ScreenshotVariant.Rtl, "rtl")
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun smallPhone() = forward(ScreenshotVariant.Light, "w360dp")

    @Test
    fun shareLight() {
        val sheet =
            SharePreviewData.photosToTwoChats.copy(
                targets = targets,
                selectedIds = persistentSetOf(SAVED_MESSAGES, GROUP),
                refusal = refusal,
            )
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                ChatScreen(state = ChatPreviewData.privateChat, onEvent = {}, onBack = {})
                ShareBottomSheet(sheet = sheet, comment = ComposerText(comment), onEvent = {})
            }
        }
        capture("share.light")
    }

    private fun forward(
        variant: ScreenshotVariant,
        name: String,
    ) {
        val sheet =
            ForwardPreviewData.sheet.copy(targets = targets, selectedIds = persistentSetOf(GROUP), refusal = refusal)
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatScreen(state = ChatPreviewData.privateChat, onEvent = {}, onBack = {})
                ForwardBottomSheet(sheet = sheet, comment = ComposerText(comment), onEvent = {})
            }
        }
        capture(name)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(name: String) {
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val SAVED_MESSAGES = 1L
        const val GROUP = 3L

        /** A small phone, narrower than [COMPACT]. */
        const val SMALL_PHONE = "w360dp-h740dp-xxhdpi"
    }
}
