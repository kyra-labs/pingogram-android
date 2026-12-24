package dev.kyralabs.pingogram.feature.chats.ui.catchup

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.text.splitAtCount
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The counts of "All caught up": each number apart from its words, wherever the language puts it, and both still there
 * when a translation has only the words (`docs/TRANSLATING.md`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class CatchUpDoneTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `each tile shows its count and the word under it`() {
        showDone()

        assertTile("9", "read")
        assertTile("2", "replied")
        assertTile("1", "skipped")
    }

    @Test
    @Config(qualifiers = "+ta")
    fun `the tiles show their counts and words in Tamil`() {
        val resources = RuntimeEnvironment.getApplication().resources
        showDone()

        // Written to hold with and without the number in the translation.
        listOf(
            R.plurals.catch_up_done_read to 9,
            R.plurals.catch_up_done_replied to 2,
            R.plurals.catch_up_done_skipped to 1,
        ).forEach { (text, count) ->
            val words = resources.getQuantityString(text, count, count).replace("$count", "").trim()
            assertTile("$count", words)
        }
    }

    @Test
    fun `a tile shows the count and the words with the number first, last or missing`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Column {
                    DoneStat(splitAtCount("3 read", "3"), Modifier)
                    DoneStat(splitAtCount("Replied: 4", "4"), Modifier)
                    DoneStat(splitAtCount("தவிர்த்தவை", "5"), Modifier)
                }
            }
        }

        assertTile("3", "read")
        assertTile("Replied:", "4")
        assertTile("5", "தவிர்த்தவை")
    }

    private fun showDone(isHolidays: Boolean = false) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CatchUpDone(
                    stage = CatchUpPreviewData.done.stage as CatchUpStage.Done,
                    isHolidays = isHolidays,
                    onEvent = {},
                    onBack = {},
                )
            }
        }
    }

    @Test
    fun `in the holidays the greeting is heard with the title and the summary`() {
        val resources = RuntimeEnvironment.getApplication().resources
        val greeting = resources.getString(R.string.catch_up_done_holidays)
        showDone(isHolidays = true)

        composeRule
            .onNode(hasTextExactly("All caught up", "12 chats in 4 minutes. Nice.", greeting))
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun `outside the holidays there is no greeting`() {
        showDone()

        composeRule.onNode(hasTextExactly("All caught up", "12 chats in 4 minutes. Nice.")).assertIsDisplayed()
    }

    private fun assertTile(vararg texts: String) {
        composeRule.onNode(hasTextExactly(*texts)).assertIsDisplayed()
    }
}
