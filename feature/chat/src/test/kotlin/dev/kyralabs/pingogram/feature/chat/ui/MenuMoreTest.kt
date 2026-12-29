package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * "More" at the end of a message's menu, with what the user switched off (`REQUIREMENTS.md` FR-C6), the menu next to
 * the message and the one from the bottom alike.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MenuMoreTest(
    private val style: MessageMenuStyle,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private var state by mutableStateOf(ChatPreviewData.privateChat)
    private var offered = ACTIONS
    private lateinit var inputModes: InputModeManager

    /**
     * The menu of the user's own message, which offers [actions], with [off] switched off; not [isLifted], it is that
     * of a message not on screen, which opens from the bottom.
     */
    private fun openMenu(
        off: ImmutableSet<MessageMenuItem> = OFF,
        actions: List<MessageAction> = ACTIONS,
        isLifted: Boolean = true,
    ) {
        offered = actions
        if (!isLifted) show(actions)
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalSwitchedOffActions provides off,
                    LocalMessageMenuStyle provides style,
                ) {
                    ChatScreen(state = state, onEvent = ::onEvent, onBack = {})
                }
            }
        }
        if (isLifted) holdMessage() else composeRule.waitForIdle()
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

    private fun top(action: MessageAction) = row(action.label).fetchSemanticsNode().positionInRoot.y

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
        openMenu((ALL - MessageMenuItem.Reactions).toImmutableSet(), actions)

        assertEquals(actions.names(), rows())
    }

    @Test
    fun `with the reactions off none show, and React, first under More, opens the reactions picker`() {
        openMenu(persistentSetOf(MessageMenuItem.Reactions, MessageMenuItem.Copy))
        composeRule.onNode(hasContentDescription(string(R.string.message_reactions_more))).assertDoesNotExist()
        composeRule.onNode(hasContentDescription(reactWith("👍"))).assertDoesNotExist()

        openMore()
        assertEquals(listOf("More", "React", string(R.string.message_action_copy)), rows().takeLast(3))
        row(R.string.message_action_react).performClick()
        composeRule.waitForIdle()

        assertEquals(ChatEvent.ExpandReactions, events.last())
        showPicker(true)
        composeRule.onAllNodes(hasContentDescription(reactWith("👍"))).onFirst().assertExists()
        showPicker(false)
        assertTrue("The menu stays", "React" in rows())
    }

    private fun reactWith(emoji: String) = composeRule.activity.getString(R.string.message_reaction_add, emoji)

    @Test
    fun `with the reactions off and nothing left above More, React comes first`() {
        openMenu(ALL, listOf(MessageAction.Copy, MessageAction.Forward))

        assertEquals(listOf(MessageAction.React, MessageAction.Copy, MessageAction.Forward).names(), rows())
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

    @Test
    fun `coming back from the reactions picker finds More as it was`() {
        openMenu()
        openMore()
        val open = rows()

        showPicker(true)
        composeRule.onNode(isDialog()).assertExists()
        showPicker(false)

        assertEquals(open, rows())
    }

    private fun showPicker(shows: Boolean) {
        state = state.copy(messageActions = state.messageActions?.copy(showsPicker = shows))
        composeRule.waitForIdle()
    }

    @Test
    fun `screen readers hear whether More is open, and open and close it`() {
        openMenu()

        more().performSemanticsAction(SemanticsActions.Expand)
        composeRule.waitForIdle()
        row(R.string.message_action_copy).assertExists()

        more().performSemanticsAction(SemanticsActions.Collapse)
        composeRule.waitForIdle()
        row(R.string.message_action_copy).assertDoesNotExist()
    }

    @Test
    fun `Enter and Space open and close More, and the arrow keys reach what it shows`() {
        // For the sheet's window, then for the conversation's, which the hold put in touch mode.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        openMenu()
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        more().requestFocus()
        more().assertIsFocused()

        press(Key.Enter)
        assertTrue(string(R.string.message_action_copy) in rows())
        press(Key.Spacebar)
        assertTrue(string(R.string.message_action_copy) !in rows())
        press(Key.Spacebar)
        more().assertIsFocused()

        press(Key.DirectionDown)
        row(R.string.message_action_copy).assertIsFocused()
        press(Key.DirectionDown)
        row(R.string.message_action_edit).assertIsFocused()
    }

    private fun press(key: Key) {
        composeRule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    @Test
    fun `the sheet grows up with what unfolds, never in a single frame`() {
        assumeTrue(style == MessageMenuStyle.FromBottom)
        openMenu()
        val height = row(R.string.message_action_reply).fetchSemanticsNode().size.height
        composeRule.mainClock.autoAdvance = false

        more().performClick()
        val tops = framesOf { top(MessageAction.Reply) }

        assertEquals("Room for two actions", tops.first() - 2 * height, tops.last(), 1f)
        val step = tops.zipWithNext { before, after -> abs(after - before) }.max()
        assertTrue("Moved $step in a frame", step < height)
    }

    /** [value] in each frame from now on, until it rests. */
    private fun framesOf(value: () -> Float): List<Float> {
        val frames = mutableListOf(value())
        while (frames.size < AT_REST || frames.takeLast(AT_REST).distinct().size > 1) {
            check(frames.size < MOST_FRAMES) { "Still moving" }
            composeRule.mainClock.advanceTimeByFrame()
            frames += value()
        }
        return frames
    }

    @Test
    fun `an answer that comes late joins the open More in its place, once no finger is on the menu`() {
        openMenu(ALL)
        openMore()
        val before = rows()
        composeRule.mainClock.autoAdvance = false

        row(R.string.message_action_forward).performTouchInput { down(center) }
        show(ACTIONS.toMutableList().apply { add(indexOf(MessageAction.Copy) + 1, MessageAction.Translate) })
        val pressed = framesOf { top(MessageAction.Forward) }
        assertEquals("Nothing moves under the finger", 1, pressed.distinct().size)

        row(R.string.message_action_forward).performTouchInput { cancel() }
        val height = row(R.string.message_action_copy).fetchSemanticsNode().size.height
        val grown = framesOf { top(MessageAction.Copy) }
        assertEquals("Joins as before", grown.first() - height, grown.last(), 1f)
        val copy = before.indexOf(string(R.string.message_action_copy))
        assertEquals(before.take(copy + 1) + string(R.string.message_action_translate) + before.drop(copy + 1), rows())
    }

    @Test
    fun `a late answer that is switched off brings More with it`() {
        openMenu(persistentSetOf(MessageMenuItem.Translate))
        assertEquals(ACTIONS.names(), rows())
        val height = row(R.string.message_action_reply).fetchSemanticsNode().size.height
        composeRule.mainClock.autoAdvance = false

        show(ACTIONS + MessageAction.Translate)
        val tops = framesOf { top(MessageAction.Reply) }

        val step = tops.zipWithNext { before, after -> abs(after - before) }.max()
        assertTrue("Moved $step in a frame", step < height)
        if (style == MessageMenuStyle.FromBottom) assertEquals(tops.first() - height, tops.last(), 1f)
        assertEquals(ACTIONS.names() + "More", rows())
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun `in a short window the menu scrolls along with More, and its last action can be reached`() =
        scrollsAlong(isLifted = false)

    @Test
    @Config(fontScale = 2f)
    fun `at font scale 200 percent the menu scrolls along with More, and its last action can be reached`() =
        scrollsAlong(isLifted = true)

    private fun scrollsAlong(isLifted: Boolean) {
        openMenu(ALL, LONG, isLifted)

        openMore()

        // Until all that unfolds is in view, or "More" is at the menu's top.
        val isAtMore = !row(R.string.message_action_delete).isDisplayed()
        assertTrue(isAtMore || row(R.string.message_action_report).isDisplayed())
        more().assertIsDisplayed()
        row(R.string.message_action_reply_elsewhere).assertIsDisplayed()
        row(R.string.message_action_report).performScrollTo().assertIsDisplayed()
    }

    companion object {
        private const val MESSAGE = 6L
        private const val TEXT = "Morning! I finished the draft of the talk."
        private val ACTIONS =
            listOf(
                MessageAction.Reply,
                MessageAction.Copy,
                MessageAction.Forward,
                MessageAction.Edit,
                MessageAction.Pin,
                MessageAction.Delete,
            )
        private val OFF = persistentSetOf(MessageMenuItem.Edit, MessageMenuItem.Copy)
        private val ON = ACTIONS - setOf(MessageAction.Copy, MessageAction.Edit)
        private val ALL = MessageMenuItem.entries.toImmutableSet()
        private val LONG =
            persistentListOf(
                MessageAction.Reply,
                MessageAction.ReplyElsewhere,
                MessageAction.RemindMe,
                MessageAction.Copy,
                MessageAction.Translate,
                MessageAction.Listen,
                MessageAction.CopyLink,
                MessageAction.Forward,
                MessageAction.Edit,
                MessageAction.Pin,
                MessageAction.Bookmark,
                MessageAction.Select,
                MessageAction.Report,
                MessageAction.Delete,
            )
        private const val AT_REST = 10
        private const val MOST_FRAMES = 200

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun styles(): List<Array<Any>> = MessageMenuStyle.entries.map { arrayOf(it) }
    }
}
