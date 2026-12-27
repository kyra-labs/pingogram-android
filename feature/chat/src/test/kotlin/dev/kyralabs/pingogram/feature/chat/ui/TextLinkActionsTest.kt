package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.RichPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The links of a message's text for screen readers, which hear the message as one and cannot reach them in it: the
 * row's actions open each of them as a tap does, asking first ([rememberLinkOpener]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TextLinkActionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val lift = MessageLiftState(showsPartMenus = true)

    @Test
    fun `a text's only link is Open link, and asks before opening`() {
        setMessage(message("Read the guide", link("the guide", GUIDE)))

        choose(string(R.string.message_action_open_link))

        assertEquals(GUIDE, lift.tappedLink)
        composeRule.onNodeWithText(GUIDE).assertExists()
    }

    @Test
    fun `several links are named by the words they are on`() {
        setMessage(message("Read the guide or the notes", link("the guide", GUIDE), link("the notes", NOTES)))

        assertEquals(listOf("Open link the guide", "Open link the notes"), linkLabels())
        choose("Open link the notes")

        assertEquals(NOTES, lift.tappedLink)
    }

    @Test
    fun `a link the message's preview opens is there once`() {
        val preview = LinkPreviewCard(GUIDE, "Example", "The guide", "All of it")
        setMessage(
            message("Read the guide or the notes", link("the guide", GUIDE), link("the notes", NOTES))
                .copy(linkPreview = preview),
        )

        assertEquals(listOf("Open link", "Open link the notes"), linkLabels())
    }

    @Test
    fun `a link in a hidden spoiler is not given away`() {
        val hidden = message("Read the guide", link("the guide", GUIDE), Part("the guide", TextEntityType.Spoiler))
        setMessage(hidden)

        assertEquals(emptyList<String>(), linkLabels())
    }

    @Test
    fun `a link in a revealed spoiler opens`() {
        val hidden = message("Read the guide", link("the guide", GUIDE), Part("the guide", TextEntityType.Spoiler))
        setMessage(hidden.copy(spoilersRevealed = true))

        assertEquals(listOf("Open link"), linkLabels())
    }

    @Test
    fun `All buttons lists the links the actions have no room for`() {
        val words = (1..MANY).map { "page%02d".format(it) }
        val links = words.map { link(it, "https://example.org/$it") }
        setMessage(message(words.joinToString(" "), *links.toTypedArray()))

        choose(string(R.string.message_all_buttons))
        val last = hasText("Open link ${words.last()}")
        composeRule.onNodeWithTag(MESSAGE_BUTTONS_TAG).performScrollToNode(last)
        composeRule.onNode(last).performClick()
        composeRule.waitForIdle()

        assertEquals("https://example.org/${words.last()}", lift.tappedLink)
    }

    @Test
    fun `a rich message's links open too`() {
        setState(RichPreviewData.collapsed())

        choose(string(R.string.message_action_open_link))

        assertEquals("https://m3.material.io", lift.tappedLink)
    }

    private fun setMessage(message: ChatItem.Bubble) {
        val chat = ChatPreviewData.groupChat
        setState(chat.copy(content = (chat.content as ChatContent.Content).copy(items = persistentListOf(message))))
    }

    private fun setState(state: ChatUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state = state, onEvent = {}, onBack = {}, lift = lift)
            }
        }
        composeRule.waitForIdle()
    }

    private fun actions(): List<CustomAccessibilityAction> {
        val label = string(R.string.message_actions)
        val isMessage =
            SemanticsMatcher("offers the message's actions") { node ->
                node.config
                    .getOrNull(SemanticsActions.CustomActions)
                    .orEmpty()
                    .any { it.label == label }
            }
        return composeRule.onNode(isMessage).fetchSemanticsNode().config[SemanticsActions.CustomActions]
    }

    private fun linkLabels() = actions().map { it.label }.filter { it.startsWith("Open link") }

    private fun choose(label: String) {
        val action = actions().single { it.label == label }
        composeRule.runOnIdle { action.action() }
        composeRule.waitForIdle()
    }

    private fun message(
        text: String,
        vararg parts: Part,
    ) = ChatPreviewData.bubble(
        id = 1,
        text = text,
        time = "9:41 AM",
        entities = parts.map { TextEntity(text.indexOf(it.words), it.words.length, it.type) },
    )

    private fun link(
        words: String,
        url: String,
    ) = Part(words, TextEntityType.TextUrl(url))

    private fun string(id: Int) = composeRule.activity.getString(id)

    /** The entity of [type] on [words] of a text. */
    private class Part(
        val words: String,
        val type: TextEntityType,
    )

    private companion object {
        const val GUIDE = "https://example.org/guide"
        const val NOTES = "https://example.org/notes"
        const val MANY = 40
    }
}
