package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Swipe to reply page (`docs/DESIGN_SYSTEM.md` §13.10 "Swipe to reply"): light, dark and right to left. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SwipeToReplyPageScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = composeRule.captureScreen(javaClass, "light", ThemeMode.Light) { Page() }

    @Test
    fun dark() = composeRule.captureScreen(javaClass, "dark", ThemeMode.Dark) { Page() }

    @Test
    fun rtl() = composeRule.captureScreen(javaClass, ScreenshotVariant.Rtl.goldenName, ScreenshotVariant.Rtl) { Page() }

    @Composable
    private fun Page() = SwipeToReplyPage(SwipeToReplyPageUiState(SwipeToReplyDirection.TowardEnd), {}, {})
}
