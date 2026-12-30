package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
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

/**
 * About's "Check for updates": the Update page where Pingogram updates itself, else the newest release on GitHub. And
 * its "Community" rows: Contributors opens the page; "Support Pingogram" exists only where the build names its address.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AboutRouteTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var updatePages = 0
    private var contributorsPages = 0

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

    @Test
    fun `Contributors opens the Contributors page and leaves the app in place`() {
        show(AppInfo(versionName = "2.9.1", supportUrl = SUPPORT_URL))

        composeRule.onNodeWithText("Contributors").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(1, contributorsPages)
        assertNull(shadowOf(composeRule.activity).nextStartedActivity)
    }

    @Test
    fun `Support Pingogram opens its address in the browser, without a dialog first`() {
        show(AppInfo(versionName = "2.9.1", supportUrl = SUPPORT_URL))

        composeRule.onNodeWithText("Support Pingogram").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(SUPPORT_URL, shadowOf(composeRule.activity).nextStartedActivity?.dataString)
        assertEquals(0, contributorsPages)
    }

    @Test
    fun `a build without the address has Contributors but no Support Pingogram`() {
        show(AppInfo(versionName = "2.9.1"))

        composeRule.onNodeWithText("Contributors").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Support Pingogram").assertDoesNotExist()
        composeRule.onNodeWithText("Buy the developer a coffee").assertDoesNotExist()
    }

    @Test
    fun `a build Google Play installed has no Support Pingogram, even one that names the address`() {
        show(AppInfo(versionName = "2.9.1", installer = "com.android.vending", supportUrl = SUPPORT_URL))

        composeRule.onNodeWithText("Contributors").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Support Pingogram").assertDoesNotExist()
    }

    private fun checkForUpdates(updatesItself: Boolean) {
        show(AppInfo(versionName = "2.9.1"), updatesItself)
        composeRule.onNodeWithText("Check for updates").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun show(
        appInfo: AppInfo,
        updatesItself: Boolean = false,
    ) {
        val viewModel = AboutViewModel(appInfo)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalUpdateLauncher provides {}.takeIf { updatesItself }) {
                    AboutRoute(
                        onOpenContributors = { contributorsPages++ },
                        onOpenLicenses = {},
                        onOpenUpdate = { updatePages++ },
                        onBack = {},
                        viewModel = viewModel,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val SUPPORT_URL = "https://buymeacoffee.com/kyralabs"
    }
}
