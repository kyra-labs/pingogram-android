package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.assertStacked
import dev.kyralabs.pingogram.core.testing.withTexts
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.profile.R
import dev.kyralabs.pingogram.feature.profile.chatinfo.requests.JoinRequestsPreviewData
import dev.kyralabs.pingogram.feature.profile.chatinfo.requests.JoinRequestsScreen
import dev.kyralabs.pingogram.feature.profile.ui.COMPACT
import dev.kyralabs.pingogram.feature.profile.ui.ComponentActivityRegistration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Add all" stands above "Dismiss all" where the two don't fit side by side, at the normal font size. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class JoinRequestsButtonsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `Add all stands above Dismiss all where they don't fit side by side`() {
        val texts =
            mapOf(R.string.join_requests_add_all to LONG_ADD, R.string.join_requests_dismiss_all to LONG_DISMISS)
        composeRule.setContent {
            CompositionLocalProvider(LocalResources provides composeRule.activity.resources.withTexts(texts)) {
                PingogramTheme(dynamicColor = false) { JoinRequestsScreen(JoinRequestsPreviewData.content, {}, {}) }
            }
        }

        composeRule.assertStacked(primary = LONG_ADD, secondary = LONG_DISMISS)
    }

    private companion object {
        const val LONG_ADD = "Add everybody who is waiting here to the group with one single tap"
        const val LONG_DISMISS = "Dismiss everybody who is waiting here, without letting them know it"
    }
}
