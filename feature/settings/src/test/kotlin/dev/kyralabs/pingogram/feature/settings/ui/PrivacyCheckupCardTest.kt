package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.ui.text.CountSentence
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.preview.SettingsPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Where the privacy checkup card puts its sentence and its buttons. The sentence is a fixed one with words before the
 * count, as Tamil has, so these hold whatever the translations say.
 */
@RunWith(RobolectricTestRunner::class)
class PrivacyCheckupCardTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = COMPACT)
    fun `the words before the count stand above it where they don't fit on its line`() {
        show { CheckupHeading(sentence) }

        assertTrue(bounds(sentence.before).bottom <= bounds(sentence.count).top)
        assertTrue(bounds(sentence.count).right <= bounds(sentence.after).left)
    }

    @Test
    @Config(qualifiers = EXPANDED)
    fun `the words before the count stand on its line where everything fits`() {
        show { CheckupHeading(sentence) }

        assertTrue(bounds(sentence.before).right <= bounds(sentence.count).left)
        assertTrue(bounds(sentence.count).right <= bounds(sentence.after).left)
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `the sentence is one heading, read in its order`() {
        show { CheckupHeading(sentence) }

        val heading = composeRule.onNode(isHeading()).fetchSemanticsNode()
        assertEquals(
            listOf(string(R.string.settings_privacy_checkup), sentence.before, sentence.count, sentence.after),
            heading.config[SemanticsProperties.Text].map { it.text },
        )
    }

    @Test
    @Config(qualifiers = "w280dp-h891dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun `Not now stands below Review where both don't fit`() {
        show { PrivacyCheckupCard(SettingsPreviewData.privacySecurity, onOpen = {}) }

        val review = bounds(string(R.string.settings_privacy_checkup_review))
        val notNow = bounds(string(R.string.settings_privacy_checkup_not_now))
        assertTrue(review.bottom <= notNow.top)
    }

    private val sentence =
        CountSentence(before = "Anyone on Telegram can see and forward", count = "4", after = "of your things")

    private fun show(content: @Composable () -> Unit) =
        composeRule.setContent { PingogramTheme(dynamicColor = false, content = content) }

    private fun bounds(text: String) =
        composeRule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)
}
