package dev.kyralabs.pingogram.feature.settings.ui.privacyscreen

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.component.LoadingIndicatorDelay
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The Privacy screen page: its master switch, its loading state, its footer, and its decorative samples. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenPageTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val changes = mutableListOf<Boolean>()

    private fun setPage(enabled: Boolean?) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                WithoutRipple {
                    PrivacyScreenPage(enabled = enabled, onEnabledChange = { changes += it }, onBack = {})
                }
            }
        }
    }

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private fun master() =
        composeRule.onNode(
            hasText(string(R.string.settings_privacy_screen_use)) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
        )

    private fun screen(): Bitmap {
        composeRule.waitForIdle()
        return composeRule.onNode(isRoot()).captureToImage().asAndroidBitmap()
    }

    @Test
    fun `while off the master switch shows off and a tap turns the setting on`() {
        setPage(enabled = false)

        master().assertIsOff().performClick()

        assertEquals(listOf(true), changes)
        composeRule.assertAccessible()
    }

    @Test
    fun `while on the master switch shows on and a tap turns the setting off`() {
        setPage(enabled = true)

        master().assertIsOn().performClick()

        assertEquals(listOf(false), changes)
        composeRule.assertAccessible()
    }

    @Test
    fun `until the setting is read there is a loading indicator and no switch`() {
        setPage(enabled = null)
        composeRule.mainClock.advanceTimeBy(LoadingIndicatorDelay.inWholeMilliseconds)

        composeRule.onNodeWithContentDescription(string(R.string.settings_appearance_loading)).assertExists()
        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
    }

    @Test
    fun `the info footer says what the privacy screen is for`() {
        setPage(enabled = false)

        composeRule.onNodeWithText(string(R.string.settings_privacy_screen_info)).assertExists()
    }

    @Test
    fun `screen readers skip the sample messages`() {
        setPage(enabled = true)

        listOf(R.string.settings_chat_sample_first, R.string.settings_chat_sample_reply).forEach { sample ->
            composeRule.onNodeWithText(string(sample)).assertDoesNotExist()
            // The unmerged tree keeps what clearing hides from screen readers, so each text must sit under a
            // node that clears it.
            val texts = composeRule.onAllNodes(hasText(string(sample)), useUnmergedTree = true).fetchSemanticsNodes()
            texts.forEach { node ->
                assertTrue(generateSequence(node.parent) { it.parent }.any { it.config.isClearingSemantics })
            }
        }
    }

    @Test
    fun `tapping a sample shows it without changing the setting`() {
        setPage(enabled = true)
        val covered = screen()

        composeRule.tapFirstSample(string(R.string.settings_privacy_screen_use))

        assertFalse("the tap missed the sample", covered.sameAs(screen()))
        assertEquals(emptyList<Boolean>(), changes)
    }
}
