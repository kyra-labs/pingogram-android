package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.checklist.checklistActions
import dev.kyralabs.pingogram.feature.chat.ui.poll.pollActions
import dev.kyralabs.pingogram.feature.chat.ui.rich.richActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyKindsFixtures as Fixtures

/**
 * The privacy screen over a rich message, a poll and a checklist (`REQUIREMENTS.md` FR-X25): hidden from screen readers
 * too, a tap only shows one; off, nothing changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenKindsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** What a tap sent: the conversation's events and the links opened. */
    private val sent = mutableListOf<Any>()

    /** Counts the freshly composed, hidden again rows. */
    private var generation by mutableIntStateOf(0)

    @Test
    fun `a rich message has private content`() = assertTrue("rich message", Fixtures.rich().hasPrivateContent)

    @Test
    fun `a poll has private content`() = assertTrue("poll", Fixtures.poll().hasPrivateContent)

    @Test
    fun `a checklist has private content`() = assertTrue("checklist", Fixtures.checklist().hasPrivateContent)

    @Test
    fun `screen readers hear a hidden rich message's sender and Show only`() =
        assertSpokenHidden(Fixtures.rich(), Fixtures.richWords)

    @Test
    fun `screen readers hear a hidden poll's sender and Show only`() =
        assertSpokenHidden(Fixtures.poll(), Fixtures.pollWords)

    @Test
    fun `screen readers hear a hidden checklist's sender and Show only`() =
        assertSpokenHidden(Fixtures.checklist(), Fixtures.checklistWords)

    @Test
    fun `every control of a hidden rich message's row can be reached`() = assertHiddenAccessible(Fixtures.rich())

    @Test
    fun `every control of a hidden poll's row can be reached`() = assertHiddenAccessible(Fixtures.poll())

    @Test
    fun `every control of a hidden checklist's row can be reached`() = assertHiddenAccessible(Fixtures.checklist())

    @Test
    fun `a tap anywhere on a hidden rich message only shows it`() =
        assertTapsOnlyShow(
            Fixtures.rich(),
            "centre" to { row() },
            "title" to { textNode(Fixtures.RICH_TITLE) },
            "link" to { textNode(Fixtures.RICH_LINK) },
            "section header" to { textNode(Fixtures.RICH_SECTION) },
            "photo" to { clickNode(R.string.content_open) },
            "show full message" to { textNode(string(R.string.rich_show_full)) },
        )

    @Test
    fun `a tap anywhere on a hidden poll only shows it`() =
        assertTapsOnlyShow(
            Fixtures.poll(),
            "centre" to { row() },
            "question" to { textNode(Fixtures.QUESTION) },
            "first option" to { textNode(Fixtures.FIRST_OPTION) },
            "last option" to { textNode(Fixtures.LAST_OPTION) },
            "photo" to { clickNode(R.string.poll_open_photo) },
            "add an option" to { textNode(string(R.string.poll_add_option)) },
        )

    @Test
    fun `a tap anywhere on a hidden checklist only shows it`() =
        assertTapsOnlyShow(
            Fixtures.checklist(),
            "centre" to { row() },
            "title" to { textNode(Fixtures.CHECKLIST_TITLE) },
            "first task" to { textNode(Fixtures.FIRST_TASK) },
            "last task" to { textNode(Fixtures.LAST_TASK) },
            "add task" to { textNode(string(R.string.checklist_add_task)) },
        )

    @Test
    fun `off, a rich message is spoken and offers its actions`() =
        assertShownWhenOff(Fixtures.rich(), Fixtures.richWords - Fixtures.RICH_FOLDED)

    @Test
    fun `off, a poll is spoken and offers its actions`() = assertShownWhenOff(Fixtures.poll(), Fixtures.pollWords)

    @Test
    fun `off, a checklist is spoken and offers its actions`() =
        assertShownWhenOff(Fixtures.checklist(), Fixtures.checklistWords)

    private fun show(
        bubble: ChatItem.Bubble,
        privacyScreen: Boolean,
    ) {
        val links =
            object : UriHandler {
                override fun openUri(uri: String) {
                    sent += uri
                }
            }
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalPrivacyScreen provides privacyScreen,
                    LocalUriHandler provides links,
                ) {
                    key(generation) { PrivacyKindsRows(listOf(bubble), onEvent = { sent += it }) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertSpokenHidden(
        bubble: ChatItem.Bubble,
        words: List<String>,
    ) {
        show(bubble, privacyScreen = true)

        val spoken = description()
        val actions = actionLabels()
        assertEquals("the row's description", string(R.string.chat_privacy_hidden, Fixtures.SENDER), spoken)
        assertEquals("words in the description", emptyList<String>(), words.filter { it in spoken })
        assertTrue("no Show among $actions", string(R.string.chat_privacy_show) in actions)
        assertEquals(
            "actions carrying the message's words",
            emptyList<String>(),
            actions.filter { action -> words.any { it in action } },
        )
        assertEquals("content actions", emptyList<String>(), actions.filter { it in contentActions(bubble) })
    }

    private fun assertHiddenAccessible(bubble: ChatItem.Bubble) {
        show(bubble, privacyScreen = true)

        composeRule.assertAccessible()
    }

    private fun assertTapsOnlyShow(
        bubble: ChatItem.Bubble,
        vararg taps: Pair<String, () -> SemanticsNodeInteraction>,
    ) {
        show(bubble, privacyScreen = true)

        val outcomes =
            taps.map { (place, node) ->
                generation++
                composeRule.waitForIdle()
                val before = isHidden()
                sent.clear()
                node().performTouchInput { click() }
                composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
                composeRule.waitForIdle()
                "$place: hidden before=$before, sent=${sent.toList()}, hidden after=${isHidden()}"
            }

        val expected = taps.map { (place, _) -> "$place: hidden before=true, sent=[], hidden after=false" }
        assertEquals(expected.joinToString("\n"), outcomes.joinToString("\n"))
    }

    private fun assertShownWhenOff(
        bubble: ChatItem.Bubble,
        words: List<String>,
    ) {
        show(bubble, privacyScreen = false)

        val spoken = description()
        val actions = actionLabels()
        val expected = contentActions(bubble)
        assertEquals("hidden", false, isHidden())
        assertEquals("words missing from '$spoken'", emptyList<String>(), words.filterNot { it in spoken })
        assertTrue("the fixture has no content actions", expected.isNotEmpty())
        assertEquals("content actions missing from $actions", emptyList<String>(), expected - actions.toSet())
    }

    private fun contentActions(bubble: ChatItem.Bubble): List<String> {
        val resources = composeRule.activity.resources
        val rich =
            (bubble.content as? MessageContent.RichMessage)
                ?.let { richActions(resources, bubble.id, it.message, bubble.rich) { text -> text.text } }
                .orEmpty()
        return (pollActions(resources, bubble) + checklistActions(resources, bubble) + rich).map { it.first }
    }

    private fun row() = composeRule.onNodeWithTag(PRIVACY_ROW_TAG)

    private fun textNode(text: String) = composeRule.onNodeWithText(text, substring = true, useUnmergedTree = true)

    private fun clickNode(label: Int): SemanticsNodeInteraction {
        val text = string(label)
        val matcher = SemanticsMatcher("click '$text'") { it.config.getOrNull(SemanticsActions.OnClick)?.label == text }
        return composeRule.onNode(matcher, useUnmergedTree = true)
    }

    private fun string(
        id: Int,
        vararg args: Any,
    ) = composeRule.activity.getString(id, *args)

    private fun description(): String =
        row().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    private fun isHidden() = description() == string(R.string.chat_privacy_hidden, Fixtures.SENDER)

    private fun actionLabels(): List<String> =
        row()
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            .orEmpty()
            .map { it.label }

    private companion object {
        const val SETTLE_MILLIS = 1_000L
    }
}
