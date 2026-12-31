package dev.kyralabs.pingogram.core.ui.haptics

import androidx.activity.ComponentActivity
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.window.Dialog
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import dev.kyralabs.pingogram.core.ui.theme.PingogramDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where the app's touch vibrations come from: the theme gives them to everything in it, other windows too. */
@RunWith(RobolectricTestRunner::class)
class AppHapticsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a dialog and a theme inside the theme have the app's, where Compose's own is the dialog's`() {
        lateinit var app: AppHaptics
        lateinit var ofDialog: AppHaptics
        lateinit var ofDarkTheme: AppHaptics
        lateinit var compose: HapticFeedback
        lateinit var composeOfDialog: HapticFeedback
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                app = LocalAppHaptics.current
                compose = LocalHapticFeedback.current
                PingogramDarkTheme { ofDarkTheme = LocalAppHaptics.current }
                Dialog(onDismissRequest = {}) {
                    ofDialog = LocalAppHaptics.current
                    composeOfDialog = LocalHapticFeedback.current
                }
            }
        }
        composeRule.waitForIdle()

        assertSame(app, ofDarkTheme)
        assertSame(app, ofDialog)
        // Why the app has one of its own; once this fails, Compose's reaches the windows too.
        assertNotSame(compose, composeOfDialog)
    }
}
