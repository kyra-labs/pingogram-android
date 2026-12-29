package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.SendWait
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordModeUiState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * Goldens of the composer's bar while a slow mode makes the user wait (`docs/DESIGN_SYSTEM.md` §6 Composer), 360 dp
 * wide: 20 of 30 seconds left in light, dark, AMOLED, high contrast, at 200% font and right to left, the wait
 * without a time while the user's own message is being sent, a long wait as "15m", "1h" and in German, and the menu
 * that schedules a written text, open on the waiting button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = BAR_WINDOW)
class SendWaitScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val counting = SendWait(TestTimeSource().markNow() + 20.seconds, 30)

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = capture(ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @Test
    fun sending() = capture(ScreenshotVariant.Light, "sending", SendWait(null, 30))

    @Test
    fun minutes() = capture(ScreenshotVariant.Light, "minutes", long(MINUTES_LEFT))

    @Test
    fun hour() = capture(ScreenshotVariant.Light, "hour", long(HOUR))

    @Test
    @Config(qualifiers = "de-$BAR_WINDOW")
    fun minutesGerman() = capture(ScreenshotVariant.Light, "minutes.de", long(MINUTES_LEFT))

    @Test
    @Config(qualifiers = MENU_WINDOW)
    fun schedule() =
        capture(
            ScreenshotVariant.Light,
            "schedule",
            written = "See you at eight",
            menu = ::longPress to R.string.composer_schedule,
        )

    private fun longPress() {
        composeRule.onNodeWithTag(SEND_WAIT_BUTTON_TEST_TAG).performTouchInput { longClick() }
    }

    /** Opens a menu and waits for it: a window of its own, laid out and drawn only once the main looper has run. */
    private fun openMenu(
        open: () -> Unit,
        item: Int,
    ) {
        open()
        repeat(2) {
            composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(item)).assertIsDisplayed()
    }

    private fun long(seconds: Int) = SendWait(TestTimeSource().markNow() + seconds.seconds, HOUR)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        wait: SendWait = counting,
        written: String = "",
        menu: Pair<() -> Unit, Int>? = null,
    ) {
        val text = ComposerText(FormattedText(written, persistentListOf()))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ScreenshotTheme(variant) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
                        ChatBottomBar(
                            composer = ComposerUiState.Available(canSchedule = true),
                            text = text,
                            onSend = {},
                            onFocusChanged = {},
                            recordMode = RecordModeUiState(wait = wait),
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
        composeRule.mainClock.advanceTimeByFrame()
        menu?.let { (open, item) -> openMenu(open, item) }
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val SETTLE_MILLIS = 1_000L
        const val MINUTES_LEFT = 870
        const val HOUR = 3_600
    }
}

/** A small phone's width, and only as tall as the bar needs. */
private const val BAR_WINDOW = "w360dp-h160dp-xxhdpi"

/** As wide, with room above the bar for its menu. */
private const val MENU_WINDOW = "w360dp-h240dp-xxhdpi"
