package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.PinnedEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOutsideScenes as Scenes

/**
 * Under the privacy screen a message's words shown outside its bubble are not spoken, no tap shows them, and what is
 * around them stays and works (`REQUIREMENTS.md` FR-X25).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOutsideBubblesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private val strip = mutableListOf<String>()

    @Test
    fun `the pinned bar's words are not spoken, and its label and actions stay`() {
        show { Scenes.PinnedScene { events += it } }

        assertNotSpoken()
        assertStays(PINNED_LABEL)
        composeRule.onNodeWithContentDescription(string(R.string.pinned_list), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription(string(R.string.pinned_hide), useUnmergedTree = true).assertExists()
        val actions =
            composeRule
                .onNodeWithText(PINNED_LABEL)
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
        assertEquals(listOf(string(R.string.pinned_list), string(R.string.pinned_hide)), actions.map { it.label })
        composeRule.runOnIdle { actions.forEach { it.action() } }
        assertEquals(listOf<ChatEvent>(PinnedEvent.OpenList, PinnedEvent.Close), events)
    }

    @Test
    fun `the pinned bar keeps the sender's name`() {
        show { Scenes.PinnedScene() }

        assertStays(Scenes.SENDER)
    }

    @Test
    fun `a tap on the pinned bar shows the message in the list and no words`() {
        show { Scenes.PinnedScene { events += it } }

        tapText(PINNED_LABEL)

        assertEquals(listOf<ChatEvent>(PinnedEvent.ShowCurrent), events)
        assertNotSpoken()
    }

    @Test
    fun `every control of the pinned bar can be reached`() {
        show { Scenes.PinnedScene() }

        composeRule.assertAccessible()
    }

    @Test
    fun `the reply strip's words are not spoken, and its name, tap and close work`() {
        show { Scenes.StripScene(Scenes.reply, { strip += "show $it" }, { strip += "close" }) }
        assertNotSpoken()
        assertStays(Scenes.SENDER)

        tapText(Scenes.SENDER)
        assertNotSpoken()
        composeRule.onNodeWithContentDescription(string(R.string.composer_reply_cancel)).performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(listOf("show ${Scenes.reply.messageId}", "close"), strip)
        assertNotSpoken()
    }

    @Test
    fun `the edit strip's words are not spoken, and its title, tap and close work`() {
        show { Scenes.StripScene(Scenes.edit, { strip += "show $it" }, { strip += "close" }) }
        assertNotSpoken()

        tapText(string(R.string.composer_edit_title))
        assertNotSpoken()
        composeRule.onNodeWithContentDescription(string(R.string.composer_edit_cancel)).performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(listOf("show ${Scenes.edit.messageId}", "close"), strip)
        assertNotSpoken()
    }

    @Test
    fun `every control of the reply strip can be reached`() {
        show { Scenes.StripScene(Scenes.reply) }

        composeRule.assertAccessible()
    }

    @Test
    fun `the bookmark sheet's words are not spoken, also after a tap on them, and the sender stays`() {
        show { Scenes.BookmarkScene() }
        assertNotSpoken()
        assertStays(Scenes.SENDER)

        // Just below the sender's name is the covered line.
        composeRule.onNodeWithText(Scenes.SENDER).performTouchInput { click(bottomCenter.copy(y = height * BELOW)) }
        composeRule.waitForIdle()

        assertNotSpoken()
    }

    @Test
    fun `the reminder sheet's words are not spoken, and the sender stays`() {
        show { Scenes.ReminderScene() }

        assertNotSpoken()
        assertStays(Scenes.SENDER)
        assertStays(string(R.string.reminder_title))
        tapText(Scenes.SENDER)
        assertNotSpoken()
    }

    @Test
    fun `the reminder sheet's words without a sender are not spoken`() {
        show { Scenes.ReminderScene(withSender = false) }

        assertNotSpoken()
        assertStays(string(R.string.reminder_title))
    }

    @Test
    fun `the reply in another chat sheet's words are not spoken, and its title stays`() {
        show { Scenes.ReplyElsewhereScene() }

        assertNotSpoken()
        assertStays(string(R.string.reply_chats_title))
    }

    @Test
    fun `off, the pinned bar speaks the words`() = assertSpokenWhenOff { Scenes.PinnedScene() }

    @Test
    fun `off, the reply strip speaks the words`() = assertSpokenWhenOff { Scenes.StripScene(Scenes.reply) }

    @Test
    fun `off, the edit strip speaks the words`() = assertSpokenWhenOff { Scenes.StripScene(Scenes.edit) }

    @Test
    fun `off, the bookmark sheet speaks the words`() = assertSpokenWhenOff { Scenes.BookmarkScene() }

    @Test
    fun `off, the reminder sheet speaks the words`() = assertSpokenWhenOff { Scenes.ReminderScene() }

    @Test
    fun `off, the reply in another chat sheet speaks the words`() = assertSpokenWhenOff { Scenes.ReplyElsewhereScene() }

    private fun show(
        privacyScreen: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides privacyScreen, content = content)
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(id: Int): String = composeRule.activity.getString(id)

    private fun tapText(value: String) {
        composeRule.onNodeWithText(value, substring = true, useUnmergedTree = true).performTouchInput { click() }
        composeRule.waitForIdle()
    }

    private fun assertStays(value: String) =
        assertTrue("'$value' is gone from ${spoken(unmerged = true)}", spoken(unmerged = true).any { value in it })

    private fun assertNotSpoken() {
        val heard = spoken(unmerged = false) + spoken(unmerged = true)
        assertEquals("spoken", emptyList<String>(), heard.filter { Scenes.WORD in it })
    }

    private fun assertSpokenWhenOff(content: @Composable () -> Unit) {
        show(privacyScreen = false, content)

        val heard = spoken(unmerged = false)
        assertTrue("not in $heard", heard.any { Scenes.WORD in it })
    }

    /** Every text, description, state and action name of every node on screen. */
    private fun spoken(unmerged: Boolean): List<String> =
        composeRule
            .onAllNodes(SemanticsMatcher("any node") { true }, unmerged)
            .fetchSemanticsNodes()
            .flatMap { node ->
                val config = node.config
                config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                    listOfNotNull(
                        config.getOrNull(SemanticsProperties.StateDescription),
                        config.getOrNull(SemanticsActions.OnClick)?.label,
                    ) +
                    config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
            }

    private companion object {
        /** `pinned_short_of` for the fourth of five. */
        const val PINNED_LABEL = "Pinned · 4\u00A0of\u00A05"
        const val BELOW = 1.5f
    }
}
