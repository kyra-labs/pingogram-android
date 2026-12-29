package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "More" at the end of a message's menu, with what the user switched off (`REQUIREMENTS.md` FR-C6). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MenuMoreTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private var state by mutableStateOf(ChatPreviewData.privateChat)
    private var offered = ACTIONS

    /** The menu of the user's own message, which offers [actions], with [off] switched off. */
    private fun openMenu(
        off: ImmutableSet<MessageMenuItem> = OFF,
        actions: List<MessageAction> = ACTIONS,
    ) {
        offered = actions
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalSwitchedOffActions provides off,
                    LocalMessageMenuStyle provides MessageMenuStyle.FromBottom,
                ) {
                    ChatScreen(state = state, onEvent = ::onEvent, onBack = {})
                }
            }
        }
        holdMessage()
    }

    private fun holdMessage() {
        composeRule.holdBubble(TEXT)
        composeRule.waitForIdle()
    }

    private fun onEvent(event: ChatEvent) {
        events += event
        if (event is ChatEvent.ShowMessageActions) show(offered)
    }

    private fun show(actions: List<MessageAction>) {
        val sheet = ChatPreviewData.ownMessageActions.copy(actions = actions.toImmutableList())
        state = state.copy(messageActions = sheet)
    }

    private fun row(label: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(composeRule.activity.getString(label)) and hasClickAction())

    private fun more() = row(R.string.message_actions_more)

    private fun openMore() {
        more().performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** The menu's rows by name, from the top down. */
    private fun rows(): List<String> {
        val names = (MessageAction.entries.map { it.label } + R.string.message_actions_more).map(::string).toSet()
        return composeRule
            .onAllNodes(hasClickAction() and SemanticsMatcher("a row") { node -> node.name() in names })
            .fetchSemanticsNodes()
            .sortedBy { it.positionInRoot.y }
            .map { it.name() }
    }

    private fun SemanticsNode.name() = config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString("")

    private fun string(id: Int) = composeRule.activity.getString(id)

    private fun List<MessageAction>.names() = map { string(it.label) }

    @Test
    fun `with everything on there is no More`() {
        openMenu(off = persistentSetOf())

        assertEquals(ACTIONS.names(), rows())
    }

    @Test
    fun `what is switched off is under More, the last of the menu, which a tap opens and closes`() {
        openMenu()
        val closed = ON.names() + "More"
        assertEquals(closed, rows())

        openMore()
        assertEquals(closed + listOf(MessageAction.Copy, MessageAction.Edit).names(), rows())
        composeRule.assertAccessible()

        openMore()
        assertEquals(closed, rows())
    }

    @Test
    fun `where nothing would be left above it, there is no More either`() {
        val actions = listOf(MessageAction.Copy, MessageAction.Forward, MessageAction.Report)
        openMenu(ALL, actions)

        assertEquals(actions.names(), rows())
    }

    @Test
    fun `an action under More does what it says`() {
        openMenu()
        openMore()

        row(R.string.message_action_copy).performClick()
        composeRule.waitForIdle()

        assertEquals(ChatEvent.Copy(MESSAGE), events.last())
    }

    @Test
    fun `More is closed each time the menu opens`() {
        openMenu()
        openMore()

        state = state.copy(messageActions = null)
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), rows())
        holdMessage()

        assertEquals(ON.names() + "More", rows())
    }

    private companion object {
        const val MESSAGE = 6L
        const val TEXT = "Morning! I finished the draft of the talk."
        val ACTIONS =
            listOf(
                MessageAction.Reply,
                MessageAction.Copy,
                MessageAction.Forward,
                MessageAction.Edit,
                MessageAction.Pin,
                MessageAction.Delete,
            )
        val OFF = persistentSetOf(MessageMenuItem.Edit, MessageMenuItem.Copy)
        val ON = ACTIONS - setOf(MessageAction.Copy, MessageAction.Edit)
        val ALL = MessageMenuItem.entries.toImmutableSet()
    }
}
