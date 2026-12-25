package dev.kyralabs.pingogram.feature.chat.ui

import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import dev.kyralabs.pingogram.core.domain.model.Checklist
import dev.kyralabs.pingogram.core.domain.model.ChecklistTask
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.component.MAX_CUSTOM_ACTIONS
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboard
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboardButton
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotButtonsPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A message with more buttons than Compose takes as custom actions on one node (31): Android's accessibility services
 * can read it, where Compose threw "Can't have more than 32 custom actions for one widget" (issue #1822); it keeps the
 * actions every message has; and "All buttons" lists every button it brings, such as a bot's or a checklist's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleActionLimitTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private val isInList = hasAnyAncestor(hasTestTag(MESSAGE_BUTTONS_TAG))

    @Test
    fun `an accessibility service reads a message with 31 buttons`() = assertReadable(buttons = 31)

    @Test
    fun `an accessibility service reads a message with 32 buttons`() = assertReadable(buttons = 32)

    @Test
    fun `an accessibility service reads a message with 100 buttons`() = assertReadable(buttons = 100)

    @Test
    fun `a message whose actions fit has no list of them`() {
        setMessage(withButtons(20))

        val spoken = bubble().nodeInfo().customLabels()

        assertEquals(buttons(20), spoken.filter { it.startsWith("Button") })
        assertTrue("$spoken", string(R.string.message_all_buttons) !in spoken)
    }

    @Test
    fun `All buttons lists every button, and choosing one presses it and closes the list`() {
        setMessage(withButtons(100))

        openList()

        composeRule.onNode(hasText(string(R.string.message_all_buttons)) and isHeading()).assertIsDisplayed()
        val list = composeRule.onNodeWithTag(MESSAGE_BUTTONS_TAG)
        buttons(100).forEachIndexed { index, label ->
            list.performScrollToIndex(index)
            composeRule.onNode(hasText(label) and hasClickAction() and isInList).assertIsDisplayed()
        }
        composeRule.onNode(hasText("Button 100") and isInList).performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(BotButtonPosition(33, 0)),
            events.filterIsInstance<BotButtonEvent.Press>().map { it.position },
        )
        list.assertDoesNotExist()
    }

    @Test
    fun `a checklist with 30 tasks lists the ones its actions have no room for`() {
        val tasks = (1..30).map { ChecklistTask(it, text("Task $it"), completedBy = null, completionDate = 0) }
        val list =
            Checklist(
                title = text("Packing"),
                tasks = tasks.toImmutableList(),
                othersCanAddTasks = false,
                canAddTasks = false,
                othersCanMarkTasksAsDone = true,
                canMarkTasksAsDone = true,
            )
        setMessage(withButtons(0).copy(content = MessageContent.Checklist(list)))
        assertReadable()

        openList()

        composeRule.onNodeWithTag(MESSAGE_BUTTONS_TAG).performScrollToIndex(29)
        composeRule.onNodeWithText(string(R.string.checklist_mark_done, "Task 30")).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(30), events.filterIsInstance<ChecklistEvent.MarkTask>().map { it.taskId })
    }

    private fun assertReadable(buttons: Int) {
        setMessage(withButtons(buttons))

        val spoken = assertReadable()

        val shown = spoken.filter { it.startsWith("Button") }
        assertEquals(buttons(shown.size), shown)
        assertEquals(string(R.string.message_all_buttons), spoken[spoken.indexOf(shown.last()) + 1])
    }

    /** The message's custom actions as Android gets them: as many as fit, with the ones every message has. */
    private fun assertReadable(): List<String> {
        val spoken = bubble().nodeInfo().customLabels()
        assertEquals("$spoken", MAX_CUSTOM_ACTIONS, spoken.size)
        assertEquals(emptyList<String>(), GENERAL.map { string(it) } - spoken.toSet())
        return spoken
    }

    /** Chooses "All buttons" in the message's custom actions, as TalkBack would. */
    private fun openList() {
        val label = string(R.string.message_all_buttons)
        val action = bubble().config[SemanticsActions.CustomActions].single { it.label == label }
        composeRule.runOnIdle { action.action() }
        composeRule.waitForIdle()
    }

    private fun text(plain: String) = FormattedText(plain, persistentListOf())

    private fun buttons(count: Int) = (1..count).map { "Button $it" }

    /** A bot's message with [count] buttons, three in a row. */
    private fun withButtons(count: Int): ChatItem.Bubble {
        val content = BotButtonsPreviewData.conversation.content as ChatContent.Content
        val message = content.items.filterIsInstance<ChatItem.Bubble>().first { it.keyboard != null }
        val rows = buttons(count).map { BotKeyboardButton(it) }.chunked(COLUMNS).map { it.toImmutableList() }
        return message.copy(keyboard = BotKeyboard(messageId = message.id, rows = rows.toImmutableList()))
    }

    private fun setMessage(message: ChatItem.Bubble) {
        val conversation = BotButtonsPreviewData.conversation
        val content = conversation.content as ChatContent.Content
        val items = listOf<ChatItem>(message).toImmutableList()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(
                    state = conversation.copy(content = content.copy(items = items), shortcuts = ALL_SHORTCUTS),
                    onEvent = { events += it },
                    onBack = {},
                )
            }
        }
    }

    private fun bubble(): SemanticsNode {
        val actions = string(R.string.message_actions)
        val isBubble =
            SemanticsMatcher("offers the message's actions") { node ->
                node.config
                    .getOrNull(SemanticsActions.CustomActions)
                    .orEmpty()
                    .any { it.label == actions }
            }
        return composeRule.onNode(isBubble).fetchSemanticsNode()
    }

    /** What Android hands an accessibility service for this node, built by Compose as on a phone. */
    private fun SemanticsNode.nodeInfo(): AccessibilityNodeInfo {
        val root = root as ViewRootForTest
        return composeRule.runOnIdle {
            (root as RootForTest).forceAccessibilityForTesting(true)
            checkNotNull(root.view.accessibilityNodeProvider.createAccessibilityNodeInfo(id))
        }
    }

    /** The labels of the custom actions, which are the ones with ids of the app's resources. */
    private fun AccessibilityNodeInfo.customLabels(): List<String> =
        actionList.filter { it.id ushr PACKAGE_SHIFT == APP_PACKAGE }.mapNotNull { it.label?.toString() }

    private fun string(
        id: Int,
        vararg args: Any,
    ) = composeRule.activity.getString(id, *args)

    private companion object {
        const val COLUMNS = 3
        val ALL_SHORTCUTS =
            MessageShortcuts(
                canReply = true,
                canCopy = true,
                canReplyElsewhere = true,
                canCopyLink = true,
                canRemind = true,
            )

        /** What every message offers with [ALL_SHORTCUTS]. */
        val GENERAL =
            listOf(
                R.string.message_action_reply,
                R.string.message_action_copy,
                R.string.message_action_reply_elsewhere,
                R.string.message_action_copy_link,
                R.string.message_action_remind,
                R.string.selection_start,
                R.string.message_actions,
            )
        const val PACKAGE_SHIFT = 24
        const val APP_PACKAGE = 0x7f
    }
}
