package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.EXPANDED
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Message menu page (owner decision 2026-12-28): either choice in light and dark, 200% font scale, a wide window,
 * a phone turned sideways, the audit's variants (`docs/DESIGN_SYSTEM.md` §12), and each phone amid its demo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MessageMenuPageScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    fun fromBottomLight() = capture("fromBottomLight", ThemeMode.Light, MessageMenuStyle.FromBottom)

    @Test
    fun fromBottomDark() = capture("fromBottomDark", ThemeMode.Dark, MessageMenuStyle.FromBottom)

    @Test
    @Config(qualifiers = TALL, fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light)

    @Test
    @Config(qualifiers = EXPANDED)
    fun wide() = capture("wide", ThemeMode.Light)

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun landscape() = capture("landscape", ThemeMode.Light)

    @Test
    @Config(qualifiers = WHOLE_PAGE)
    fun switchesLight() = captureSwitches("switchesLight", ThemeMode.Light)

    @Test
    @Config(qualifiers = WHOLE_PAGE)
    fun switchesDark() = captureSwitches("switchesDark", ThemeMode.Dark)

    @Test
    @Config(qualifiers = WHOLE_PAGE)
    fun switchesRtl() =
        composeRule.captureScreen(javaClass, "switchesRtl", ScreenshotVariant.Rtl) { MessageMenuPage(someOff, {}, {}) }

    @Test
    fun reactionsOffLight() = captureOff("reactionsOffLight", MessageMenuItem.Reactions)

    @Test
    fun actionOffLight() = captureOff("actionOffLight", MessageMenuItem.Copy)

    private fun captureOff(
        name: String,
        item: MessageMenuItem,
    ) = composeRule.captureScreen(javaClass, name, ThemeMode.Light) {
        MessageMenuPage(MessageMenuPageUiState(MessageMenuStyle.FromBottom, persistentSetOf(item)), {}, {})
    }

    /** The whole page with [someOff]. */
    private fun captureSwitches(
        name: String,
        themeMode: ThemeMode,
    ) = composeRule.captureScreen(javaClass, name, themeMode) { MessageMenuPage(someOff, {}, {}) }

    @Test
    fun amoled() = captureAudit(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = captureAudit(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = captureAudit(ScreenshotVariant.Rtl)

    @Test
    fun demoNextToMessage() = captureDemo("demoNextToMessage", MessageMenuStyle.NextToMessage)

    @Test
    fun demoFromBottom() = captureDemo("demoFromBottom", MessageMenuStyle.FromBottom)

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) {
            MessageMenuPage(MessageMenuPageUiState(MessageMenuStyle.NextToMessage), {}, {})
        }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        style: MessageMenuStyle = MessageMenuStyle.NextToMessage,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        MessageMenuPage(MessageMenuPageUiState(style), {}, {})
    }

    /** The page [HALFWAY] after [style] is picked: the finger's dot leaves the message and its menu is on its way. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureDemo(
        name: String,
        style: MessageMenuStyle,
    ) {
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                MessageMenuPage(MessageMenuPageUiState(style), {}, {})
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule
            .onNode(hasContentDescription(RuntimeEnvironment.getApplication().getString(style.nameRes)))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(HALFWAY)
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.$name.png")
    }

    private companion object {
        /** Higher than a phone, so the whole page shows at 200% font scale. */
        const val TALL = "w411dp-h1500dp-xxhdpi"
        const val WHOLE_PAGE = "w411dp-h2000dp-xhdpi"
        const val LANDSCAPE = "w891dp-h411dp-land-xxhdpi"
        const val HALFWAY = 480L
        val someOff =
            MessageMenuPageUiState(
                style = MessageMenuStyle.NextToMessage,
                switchedOff =
                    persistentSetOf(
                        MessageMenuItem.Reactions,
                        MessageMenuItem.Summarize,
                        MessageMenuItem.CopyLink,
                        MessageMenuItem.Report,
                    ),
            )
    }
}
