package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.MessageLiftState
import dev.kyralabs.pingogram.feature.chat.ui.PollEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOpensFixtures as Fixtures

/**
 * A message still hidden by the privacy screen opens neither the poll's voters, nor "Open this link?", nor a link's
 * menu: not by a tap, a long press or a screen reader's action (`REQUIREMENTS.md` FR-X25).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenHiddenOpensTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nodes by lazy { PrivacyRowNodes(composeRule) }
    private val events = mutableListOf<ChatEvent>()
    private val lift = MessageLiftState(showsPartMenus = true)

    @Test
    fun `a tap on a hidden poll's View votes opens no voters, and does once shown`() {
        show(Fixtures.poll())

        nodes.tap(viewVotes())

        assertNothingOpened()
        nodes.tap(viewVotes())
        assertEquals(listOf<ChatEvent>(PollEvent.OpenVoters(Fixtures.ID)), voterEvents())
    }

    @Test
    fun `a long press on a hidden poll opens no voters`() {
        show(Fixtures.poll())

        longPress(viewVotes())

        assertNothingOpened()
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `no screen reader action of a hidden poll opens the voters`() {
        show(Fixtures.poll())

        val hidden = assertNoActionOpens()

        nodes.show(nodes.string(R.string.chat_privacy_show))
        val label = nodes.string(R.string.poll_view_votes)
        assertTrue("$label once shown", label in nodes.actionLabels())
        assertTrue("$label while hidden in $hidden", label !in hidden)
    }

    @Test
    fun `a tap on a hidden link asks nothing, and does once shown`() = assertTapAsksOnceShown(Fixtures.link())

    @Test
    fun `a long press on a hidden link opens no menu, and does once shown`() =
        assertLongPressOpensOnceShown(Fixtures.link())

    @Test
    fun `no screen reader action of a hidden link's message opens it`() {
        show(Fixtures.link())

        val hidden = assertNoActionOpens()

        nodes.show(nodes.string(R.string.chat_privacy_show))
        val label = nodes.string(R.string.message_action_open_link)
        assertTrue("$label once shown", label in nodes.actionLabels())
        assertTrue("$label while hidden in $hidden", label !in hidden)
    }

    @Test
    fun `a tap on a hidden link preview asks nothing, and does once shown`() =
        assertTapAsksOnceShown(Fixtures.preview()) { nodes.text(Fixtures.PREVIEW_TITLE) }

    @Test
    fun `no screen reader action of a hidden link preview's message asks to open it`() {
        show(Fixtures.preview())

        val hidden = assertNoActionOpens()

        val label = nodes.string(R.string.message_action_open_link)
        assertTrue("$label while hidden in $hidden", label !in hidden)
    }

    @Test
    fun `a tap on a hidden voice message's caption link asks nothing, and does once shown`() =
        assertTapAsksOnceShown(Fixtures.voiceCaption())

    @Test
    fun `a long press on a hidden voice message's caption link opens no menu, and does once shown`() =
        assertLongPressOpensOnceShown(Fixtures.voiceCaption())

    private fun show(bubble: ChatItem.Bubble) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides true) {
                    PrivacyKindsRows(listOf(bubble), { events += it }, lift = lift)
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("hidden at first", nodes.isHidden())
    }

    private fun viewVotes() = nodes.text(nodes.string(R.string.poll_view_votes))

    private fun link() = nodes.text(Fixtures.LINK_TEXT)

    /** A finger held near the start of [node], where the link's characters are. */
    private fun longPress(node: SemanticsNodeInteraction) {
        node.performTouchInput { longClick(Offset(width * NEAR_START, height / 2f)) }
        composeRule.waitForIdle()
    }

    private fun voterEvents() = events.filterIsInstance<PollEvent.OpenVoters>()

    private fun assertNothingOpened() {
        assertEquals("voters", emptyList<ChatEvent>(), voterEvents())
        assertNull("asked to open", lift.tappedLink)
        assertNull("link's menu", lift.link)
    }

    private fun assertTapAsksOnceShown(
        bubble: ChatItem.Bubble,
        part: () -> SemanticsNodeInteraction = ::link,
    ) {
        show(bubble)

        nodes.tap(part())

        assertNothingOpened()
        assertEquals("hidden after the first tap", false, nodes.isHidden())
        nodes.tap(part())
        assertEquals(Fixtures.URL, lift.tappedLink)
    }

    private fun assertLongPressOpensOnceShown(bubble: ChatItem.Bubble) {
        show(bubble)

        longPress(link())

        assertNull("link's menu from a hidden message", lift.link)
        assertNull("asked to open", lift.tappedLink)
        assertTrue("still hidden", nodes.isHidden())
        nodes.show(nodes.string(R.string.chat_privacy_show))
        longPress(link())
        assertNotNull("link's menu once shown", lift.link)
    }

    /** Runs the long click and every custom action but "Show" of the hidden row, and gives the actions' names. */
    private fun assertNoActionOpens(): List<String> {
        val config = nodes.row().fetchSemanticsNode().config
        val showLabel = nodes.string(R.string.chat_privacy_show)
        val actions = config[SemanticsActions.CustomActions]
        composeRule.runOnIdle {
            config[SemanticsActions.OnLongClick].action?.invoke()
            actions.filter { it.label != showLabel }.forEach { it.action() }
        }
        composeRule.waitForIdle()

        assertNothingOpened()
        return actions.map { it.label }
    }

    private companion object {
        const val NEAR_START = 0.2f
    }
}
