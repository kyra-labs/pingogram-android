package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A message has the privacy screen's cover only while its bubble hides it ([LocalPrivacyHidden], FR-X25). */
@RunWith(RobolectricTestRunner::class)
class PrivacyCoverHiddenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `covers nothing while the message is not hidden`() {
        var at100: HiddenCover? = null
        var at200: HiddenCover? = null

        setContent {
            AtFontScale(1f) { at100 = currentPrivacyCover(MaterialTheme.chatStyle.messageText) }
            AtFontScale(FONT_SCALE_200) { at200 = currentPrivacyCover(MaterialTheme.chatStyle.messageText) }
        }

        assertNull(at100)
        assertNull(at200)
    }

    @Test
    fun `has no cover while the message is not hidden`() {
        var cover: HiddenCover? = null

        setContent { cover = currentPrivacyCover(MaterialTheme.chatStyle.messageText) }

        assertNull(cover)
    }

    private fun setContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyHidden provides false, content = content)
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun AtFontScale(
        fontScale: Float,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale),
            content = content,
        )
    }
}
