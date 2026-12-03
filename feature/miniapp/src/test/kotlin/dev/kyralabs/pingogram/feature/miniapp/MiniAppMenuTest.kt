package dev.kyralabs.pingogram.feature.miniapp

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The ⋮ menu: "Location" there once the bot asked, letting the user change the answer; "Privacy policy" always there;
 * and the open menu's golden.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MiniAppMenuTest {
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                val activity =
                    shadowOf(application.packageManager)
                        .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
                // No action bar over the golden.
                activity.theme = android.R.style.Theme_Material_Light_NoActionBar
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<MiniAppScreenEvent>()

    private fun openMenu(state: MiniAppUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                MiniAppScreen(state, title = "Pizza Bot", onEvent = { events += it }, onReload = {}, page = { Box(it) })
            }
        }
        composeRule.onNodeWithContentDescription(string(R.string.miniapp_more_options)).performClick()
    }

    private fun string(id: Int) = composeRule.activity.getString(id)

    @Test
    fun `once the bot asked, the menu's Location changes the answer`() {
        openMenu(previewContent.copy(showsLocationItem = true))

        composeRule.onNodeWithText(string(R.string.miniapp_location)).performClick()

        assertEquals(listOf(MiniAppScreenEvent.LocationSettings), events)
    }

    @Test
    fun `before the bot asked, the menu has no Location`() {
        openMenu(previewContent)

        composeRule.onNodeWithText(string(R.string.miniapp_reload)).assertExists()
        composeRule.onNodeWithText(string(R.string.miniapp_location)).assertDoesNotExist()
    }

    @Test
    fun `the menu's Privacy policy asks for the bot's policy`() {
        openMenu(previewContent)

        composeRule.onNodeWithText(string(R.string.miniapp_consent_policy)).performClick()

        assertEquals(listOf(MiniAppScreenEvent.PrivacyPolicy), events)
    }

    /** The open menu with every item: "Reload", the bot's "Settings", "Location" and "Privacy policy". */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun menuOpen() {
        openMenu(previewContent.copy(showsLocationItem = true))
        composeRule.waitForIdle()

        captureScreenRoboImage()
    }
}
