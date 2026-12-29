package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarkItem
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarksScreen
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTagEvent
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTagRename
import dev.kyralabs.pingogram.feature.chat.ui.saved.savedTagPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyBookmarkScenes as Scenes

/**
 * Under the privacy screen the words of a bookmark card, its note and a tagged message are not spoken, no tap shows
 * them, and what is around them stays and works (`REQUIREMENTS.md` FR-X25).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenBookmarkCardsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val taps = mutableListOf<String>()
    private val events = mutableListOf<SavedTagEvent>()

    @Test
    fun `a bookmark card's words and note are not spoken, and what is around them stays`() {
        showCard()

        assertNotSpoken()
        listOf(Scenes.card.chatTitle, Scenes.card.sender, Scenes.DATE, Scenes.TAG, string(R.string.bookmark_remove))
            .forEach(::assertStays)
    }

    @Test
    fun `a tap, a long press and the remove button work on a card and show no words`() {
        showCard()
        val card = composeRule.onNodeWithText(Scenes.card.chatTitle)

        card.performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals(listOf("open"), taps)
        assertNotSpoken()

        card.performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(string(R.string.bookmark_remove)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("open", "edit", "remove"), taps)
        assertNotSpoken()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a card keeps its click label and custom actions for screen readers`() {
        showCard()
        val card = composeRule.onNodeWithText(Scenes.card.chatTitle)
        val config = card.fetchSemanticsNode().config
        val editTags = string(R.string.bookmarks_edit_tags)
        val remove = string(R.string.bookmark_remove)

        assertEquals(string(R.string.bookmarks_open_in_chat), config[SemanticsActions.OnClick].label)
        assertEquals(listOf(editTags, remove), config[SemanticsActions.CustomActions].map { it.label })
        card.performCustomAccessibilityActionWithLabel(editTags)
        card.performCustomAccessibilityActionWithLabel(remove)

        assertEquals(listOf("edit", "remove"), taps)
        assertNotSpoken()
    }

    @Test
    fun `a card without a note and a sender hides its words and opens`() {
        showCard(Scenes.cardWithoutNoteOrSender)
        assertNotSpoken()
        assertStays(Scenes.card.chatTitle)

        composeRule.onNodeWithText(Scenes.card.chatTitle).performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(listOf("open"), taps)
        assertNotSpoken()
    }

    @Test
    fun `every control of a bookmark card can be reached`() {
        showCard()

        composeRule.assertAccessible()
    }

    @Test
    fun `the bookmarks page speaks no words of its messages and notes`() {
        show { BookmarksScreen(Scenes.page, onEvent = {}, onBack = {}) }

        assertNotSpoken()
        assertStays(Scenes.card.chatTitle)
    }

    @Test
    fun `a tagged message's words are not spoken, and its date stays`() {
        show { Scenes.TaggedScene() }

        assertNotSpoken()
        Scenes.tagged.results.items
            .forEach { assertStays(dateOf(it.date)) }
    }

    @Test
    fun `a tap on a tagged message opens it and shows no words`() {
        show { Scenes.TaggedScene { events += it } }
        val first =
            Scenes.tagged.results.items
                .first()

        composeRule.onNodeWithText(dateOf(first.date)).performTouchInput { click() }
        composeRule.waitForIdle()

        // The list asks for more by itself as it shows its end.
        assertEquals(listOf(SavedTagEvent.Open(first.messageId)), events.filter { it != SavedTagEvent.LoadMore })
        assertNotSpoken()
    }

    @Test
    fun `every control of the tagged messages can be reached`() {
        show { Scenes.TaggedScene() }

        composeRule.assertAccessible()
    }

    @Test
    fun `the rename dialog over the tagged messages speaks no words`() {
        show { Scenes.TaggedScene(Scenes.tagged.copy(rename = SavedTagRename(savedTagPreview))) }

        assertNotSpoken()
    }

    @Test
    fun `off, a bookmark card speaks the words and the note`() {
        showCard(privacyScreen = false)

        assertSpoken(Scenes.TEXT_WORD)
        assertSpoken(Scenes.NOTE_WORD)
    }

    @Test
    fun `off, a tagged message speaks its words`() {
        show(privacyScreen = false) { Scenes.TaggedScene() }

        assertSpoken(Scenes.PREVIEW_WORD)
    }

    private fun showCard(
        item: BookmarkItem = Scenes.card,
        privacyScreen: Boolean = true,
    ) = show(privacyScreen) {
        Scenes.CardScene(item, { taps += "open" }, { taps += "remove" }, { taps += "edit" })
    }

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

    private fun dateOf(seconds: Long): String =
        DateTimeFormatter
            .ofLocalizedDate(FormatStyle.MEDIUM)
            .format(Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()))

    private fun assertStays(value: String) =
        assertTrue("'$value' is gone from ${spoken(unmerged = true)}", spoken(unmerged = true).any { value in it })

    private fun assertSpoken(word: String) {
        val heard = spoken(unmerged = false)
        assertTrue("'$word' not in $heard", heard.any { word in it })
    }

    private fun assertNotSpoken() {
        val heard = spoken(unmerged = false) + spoken(unmerged = true)
        val words = listOf(Scenes.TEXT_WORD, Scenes.NOTE_WORD, Scenes.PREVIEW_WORD)
        assertEquals("spoken", emptyList<String>(), heard.filter { line -> words.any { it in line } })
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
}
