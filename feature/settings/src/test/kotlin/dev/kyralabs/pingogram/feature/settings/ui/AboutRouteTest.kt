package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.ui.component.LocalUpdateLauncher
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** About's "Check for updates": the Update page where Pingogram updates itself, else the newest release on GitHub. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AboutRouteTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var updatePages = 0

    @Test
    fun `Check for updates opens the Update page where Pingogram updates itself`() {
        checkForUpdates(updatesItself = true)

        assertEquals(1, updatePages)
        assertNull(shadowOf(composeRule.activity).nextStartedActivity)
    }

    @Test
    fun `elsewhere it opens the newest release on GitHub`() {
        checkForUpdates(updatesItself = false)

        assertEquals(0, updatePages)
        assertEquals(
            "https://github.com/kyra-labs/pingogram-android/releases/latest",
            shadowOf(composeRule.activity).nextStartedActivity?.dataString,
        )
    }

    private fun checkForUpdates(updatesItself: Boolean) {
        val viewModel = AboutViewModel(AppInfo(versionName = "2.9.1"))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalUpdateLauncher provides {}.takeIf { updatesItself }) {
                    AboutRoute(
                        onOpenLicenses = {},
                        onOpenUpdate = { updatePages++ },
                        onBack = {},
                        viewModel = viewModel,
                    )
                }
            }
        }
        composeRule.onNodeWithText("Check for updates").performScrollTo().performClick()
        composeRule.waitForIdle()
    }
}
