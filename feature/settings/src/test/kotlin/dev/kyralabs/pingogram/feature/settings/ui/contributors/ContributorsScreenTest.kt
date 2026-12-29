package dev.kyralabs.pingogram.feature.settings.ui.contributors

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The Contributors page: everyone on the list with what they did, the languages named in the user's own, each person
 * one item for screen readers, and nothing to tap but Back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1100dp-xxhdpi")
class ContributorsScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var wentBack = 0

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { ContributorsScreen(onBack = { wentBack++ }) }
        }
        composeRule.waitForIdle()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    /** What a screen reader says for the item that holds [name]: its texts, in order. */
    private fun spoken(name: String): List<String> =
        composeRule
            .onNodeWithText(name)
            .performScrollTo()
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.Text)
            .orEmpty()
            .map { it.text }

    @Test
    fun `thanks everyone, then names who wrote the code and who translates, each with what they did`() {
        setScreen()

        composeRule.onNodeWithText(string(R.string.settings_contributors_thanks)).assertIsDisplayed()
        assertEquals(listOf("YamTee", "Creator of Pingogram"), spoken("YamTee"))
        assertEquals(listOf("Hillary Tumwesigye", "Calls, topics and folder tabs"), spoken("Hillary Tumwesigye"))
        assertEquals(listOf("Marco Caceffo", "Folder bar and video in the attach menu"), spoken("Marco Caceffo"))
        assertEquals(listOf("avokadick", "Folder tabs"), spoken("avokadick"))
        assertEquals(listOf("odbsalt", "Brazilian Portuguese"), spoken("odbsalt"))
        assertEquals(listOf("Rafael", "Brazilian Portuguese"), spoken("Rafael"))
        assertEquals(listOf("Gamerplayhdn", "Russian"), spoken("Gamerplayhdn"))
        assertEquals(listOf("柠夏", "Chinese README"), spoken("柠夏"))
        composeRule
            .onNodeWithText(string(R.string.settings_contributors_everyone_else))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `the two groups are headed Code and Translations`() {
        setScreen()

        val headings =
            composeRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
                .fetchSemanticsNodes()
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }

        assertTrue("$headings", headings.containsAll(listOf("Code", "Translations")))
    }

    @Test
    @Config(qualifiers = "+de")
    fun `the languages are named in the user's language`() {
        setScreen()

        // German has the language's name; whether as "Brasilianisches Portugiesisch" or "Portugiesisch (Brasilien)" is
        // the system's language data.
        val portuguese = spoken("odbsalt").last()
        assertTrue(portuguese, "Portugiesisch" in portuguese && "Bras" in portuguese)
        assertEquals(listOf("Gamerplayhdn", "Russisch"), spoken("Gamerplayhdn"))
    }

    @Test
    fun `nothing on the page can be tapped but Back`() {
        setScreen()

        val clickable =
            composeRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = true)
                .fetchSemanticsNodes()

        assertEquals(1, clickable.size)
        composeRule.onNodeWithText("YamTee").assertIsDisplayed()
        assertEquals(0, wentBack)
    }

    @Test
    @Config(qualifiers = "w360dp-h2100dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun `it is accessible at 200 percent font scale`() {
        setScreen()

        composeRule.assertAccessible()
        composeRule.onRoot().assertIsDisplayed()
    }

    @Test
    fun `a language is named as a label, a regional variety by its own name`() {
        assertEquals("Brazilian Portuguese", languageName("pt-BR", Locale.ENGLISH))
        assertEquals("Russian", languageName("ru", Locale.ENGLISH))
        assertEquals("Chinese", languageName("zh", Locale.ENGLISH))
        assertEquals("Russisch", languageName("ru", Locale.GERMAN))
    }
}
