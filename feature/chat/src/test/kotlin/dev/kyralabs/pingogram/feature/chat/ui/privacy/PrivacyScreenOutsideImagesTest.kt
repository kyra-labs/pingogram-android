package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOutsideScenes as Scenes

/** The pinned bar asks for no picture of a message while the privacy screen is on (`REQUIREMENTS.md` FR-X25). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOutsideImagesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val requests = PrivacyImageRequests()

    @After
    fun uninstall() = requests.uninstall()

    @Test
    fun `on, the pinned picture is never asked for`() {
        show(privacyScreen = true)

        assertEquals(emptyList<Int>(), requests.fileIds)
    }

    @Test
    fun `off, the pinned picture is asked for`() {
        show(privacyScreen = false)

        assertEquals(listOf(Scenes.THUMBNAIL_FILE), requests.fileIds)
    }

    private fun show(privacyScreen: Boolean) {
        requests.install(composeRule.activity)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides privacyScreen) { Scenes.PinnedScene() }
            }
        }
        composeRule.waitForIdle()
    }
}
