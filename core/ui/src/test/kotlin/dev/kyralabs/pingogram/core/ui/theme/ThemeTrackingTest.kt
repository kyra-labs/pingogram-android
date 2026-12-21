package dev.kyralabs.pingogram.core.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The tracking [PingogramTheme] hands its screens (`docs/DESIGN_SYSTEM.md` §3.2): by the app language's script for
 * Pingogram's own strings, by their own for text from people, from the same cached typographies.
 */
@RunWith(RobolectricTestRunner::class)
class ThemeTrackingTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration(withoutActionBar = true)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "en")
    fun `in English the theme keeps the typography it had`() {
        val (app, chat) = typographies()

        assertSame(pingogramTypography(), app)
        assertSame(pingogramMessageText(1f), chat.messageText)
    }

    @Test
    @Config(qualifiers = "ja")
    fun `in Japanese the app's strings take Material's tracking and Latin text Google Sans Flex's`() {
        val (app, chat) = typographies()

        assertSame(pingogramTypography(tracking = Tracking.Material), app)
        assertSame(pingogramMessageText(1f, tracking = Tracking.Material), chat.messageText)
        assertSame(pingogramMessageText(1f), chat.messageTextFor(Tracking.GoogleSansFlex))
    }

    @Test
    @Config(qualifiers = "en")
    fun `text from people takes its own tracking in the theme's typographies`() {
        lateinit var material: Typography
        lateinit var none: Typography
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                material = MaterialTheme.typographyFor(Tracking.Material)
                none = MaterialTheme.typographyFor(null)
            }
        }
        composeRule.waitForIdle()

        assertSame(pingogramTypography(tracking = Tracking.Material), material)
        assertSame(pingogramTypography(), none)
    }

    private fun typographies(): Pair<Typography, ChatStyle> {
        lateinit var app: Typography
        lateinit var chat: ChatStyle
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                app = MaterialTheme.typography
                chat = MaterialTheme.chatStyle
            }
        }
        composeRule.waitForIdle()
        return app to chat
    }
}
