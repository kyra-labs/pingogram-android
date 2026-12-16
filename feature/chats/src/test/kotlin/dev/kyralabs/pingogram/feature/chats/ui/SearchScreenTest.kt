package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.SearchPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What global search sends as the user types, taps results, removes recent chats, retries and leaves, and what screen
 * readers hear: headings, rows as one, and the number of results. The screen is stateless: these check its events.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SearchScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<SearchEvent>()
    private var backPressed = false

    private fun setScreen(
        state: SearchUiState,
        textFieldState: TextFieldState = TextFieldState(SearchPreviewData.queryOf(state)),
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SearchScreen(
                    state = state,
                    textFieldState = textFieldState,
                    onEvent = { events += it },
                    onBack = { backPressed = true },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `typing sends the query`() {
        setScreen(SearchPreviewData.suggestions)

        composeRule.onNode(hasSetTextAction()).performTextInput("ada")
        composeRule.waitForIdle()

        assertEquals(SearchEvent.QueryChanged("ada"), events.last())
    }

    @Test
    fun `the clear button empties the field and the query`() {
        val textFieldState = TextFieldState("ada")
        setScreen(SearchPreviewData.results, textFieldState)

        composeRule.onNodeWithContentDescription(string(R.string.search_clear)).performClick()
        composeRule.waitForIdle()

        assertEquals("", textFieldState.text.toString())
        assertTrue(SearchEvent.ClearQuery in events)
        assertEquals(SearchEvent.QueryChanged(""), events.last())
    }

    @Test
    fun `the back arrow leaves search`() {
        setScreen(SearchPreviewData.suggestions)

        composeRule.onNodeWithContentDescription(string(R.string.search_back)).performClick()

        assertTrue(backPressed)
    }

    @Test
    fun `the Chats tab's sections show under headings, which screen readers hear as such`() {
        setScreen(SearchPreviewData.results)

        listOf(
            R.string.search_section_chats,
            R.string.search_section_contacts,
            R.string.search_section_global,
            R.string.search_section_messages,
        ).forEach { composeRule.onNode(hasText(string(it)) and isHeading).assertExists() }
    }

    @Test
    fun `tapping a chat opens it`() {
        setScreen(SearchPreviewData.results)

        composeRule.onNodeWithContentDescription("Ada Lovelace, Online, @ada").assertHasClickAction().performClick()

        assertEquals(listOf(SearchEvent.OpenChat(2)), events.filterIsInstance<SearchEvent.OpenChat>())
    }

    @Test
    fun `tapping a message opens it, and screen readers hear the row as one`() {
        setScreen(SearchPreviewData.results)

        composeRule
            .onNodeWithContentDescription("Charles Babbage, Lady Ada sent her notes on the Bernoulli numbers, 9:41 AM")
            .performClick()

        assertEquals(
            listOf(SearchEvent.OpenMessage(chatId = 6, messageId = 61)),
            events.filterIsInstance<SearchEvent.OpenMessage>(),
        )
    }

    @Test
    fun `a message in a group is heard with its sender`() {
        setScreen(SearchPreviewData.results)

        composeRule
            .onNodeWithContentDescription(
                "Ada's Book Club, \u2068Grace\u2069: …next month we read the letters Ada wrote to Babbage about the " +
                    "engine, Mon",
            ).assertHasClickAction()
    }

    @Test
    fun `screen readers hear how many results were found`() {
        setScreen(SearchPreviewData.results)

        composeRule
            .onNodeWithContentDescription("7 results")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun `a recent chat can be removed, and all of them cleared`() {
        setScreen(SearchPreviewData.suggestions)

        composeRule.onNodeWithContentDescription(string(R.string.search_remove_recent, "Ada Lovelace")).performClick()
        composeRule.onNodeWithText(string(R.string.search_clear_recents)).performClick()

        assertEquals(
            listOf(SearchEvent.RemoveRecent(2), SearchEvent.ClearRecents),
            events.filterNot { it is SearchEvent.QueryChanged },
        )
    }

    @Test
    fun `a person in the top row opens the chat with them`() {
        setScreen(SearchPreviewData.suggestions)

        composeRule.onAllNodesWithContentDescription("Grace Hopper", substring = true).onFirst().performClick()

        assertEquals(listOf(SearchEvent.OpenChat(8)), events.filterNot { it is SearchEvent.QueryChanged })
    }

    @Test
    fun `try again after a section failed sends Retry`() {
        setScreen(SearchPreviewData.error)

        composeRule.onAllNodes(hasText(string(R.string.search_retry))).onFirst().performClick()

        assertTrue(SearchEvent.Retry in events)
    }

    @Test
    fun `a list that shows its end while more messages can load asks for them`() {
        setScreen(SearchPreviewData.results)

        assertTrue(SearchEvent.LoadMore in events)
    }

    @Test
    fun `the tabs show every tab, the one in view selected, and tapping one sends it once its page settles`() {
        setScreen(SearchPreviewData.results)

        SearchFilter.entries.forEach { filter -> composeRule.onNode(tab(filter)).assertExists() }
        composeRule.onNode(tab(SearchFilter.Chats)).assertIsSelected()
        // The row scrolls: Media starts past the window's edge.
        composeRule.onNode(tab(SearchFilter.Media)).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNode(tab(SearchFilter.Media)).assertIsSelected()
        assertEquals(SearchEvent.FilterChanged(SearchFilter.Media), events.last())
    }

    @Test
    fun `a tab restored after the first frame brings its page into view`() {
        var state by mutableStateOf(SearchPreviewData.suggestions)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SearchScreen(state = state, textFieldState = TextFieldState(), onEvent = { events += it }, onBack = {})
            }
        }

        state = SearchPreviewData.allContacts
        composeRule.waitForIdle()

        composeRule.onNode(tab(SearchFilter.Contacts)).assertIsSelected()
        composeRule.onNodeWithText("Katherine Johnson", useUnmergedTree = true).assertExists()
    }

    /** The tab of [filter], by its label and role: the Chats tab's results have a heading of the same name. */
    private fun tab(filter: SearchFilter) =
        hasText(string(filter.label)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Test
    fun `while a section searches, one progress indicator shows under the field after a moment`() {
        composeRule.mainClock.autoAdvance = false
        setScreen(SearchPreviewData.loading)

        composeRule.onAllNodes(isProgressIndicator).assertCountEquals(0)
        composeRule.mainClock.advanceTimeBy(PROGRESS_DELAY_MILLIS)

        composeRule.onAllNodes(isProgressIndicator).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(string(R.string.search_searching)).assertExists()
    }

    @Test
    fun `nothing shows progress once every section has searched`() {
        composeRule.mainClock.autoAdvance = false
        setScreen(SearchPreviewData.results)
        composeRule.mainClock.advanceTimeBy(PROGRESS_DELAY_MILLIS)

        composeRule.onAllNodes(isProgressIndicator).assertCountEquals(0)
    }

    @Test
    fun `a failed page of messages ends their group with its error and Try again`() {
        setScreen(SearchPreviewData.error)

        // The failed section and the failed page.
        composeRule.onAllNodes(hasText(string(R.string.search_retry))).assertCountEquals(2)
    }

    @Test
    fun `media without a query that found nothing says so`() {
        setScreen(SearchPreviewData.noMedia)

        composeRule.onNodeWithText(string(R.string.search_no_media_title)).assert(isHeading)
    }

    @Test
    fun `a tab with one group shows it without a heading, as the tab names it`() {
        setScreen(SearchPreviewData.allContacts)

        composeRule.onAllNodes(isHeading).assertCountEquals(0)
        composeRule.onNodeWithText("Katherine Johnson", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the Channels tab heads the user's channels and the public ones once a query is typed`() {
        setScreen(SearchPreviewData.channelResults)

        listOf(R.string.search_section_your_channels, R.string.search_section_global).forEach {
            composeRule.onNode(hasText(string(it)) and isHeading).assertExists()
        }
        composeRule.onAllNodes(isHeading).assertCountEquals(2)
    }

    @Test
    fun `the Channels tab without a query lists the channels without a heading`() {
        setScreen(SearchPreviewData.allChannels)

        composeRule.onNode(tab(SearchFilter.Channels)).assertIsSelected()
        composeRule.onAllNodes(isHeading).assertCountEquals(0)
        composeRule.onNodeWithText("Analytical Society", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the Apps tab heads the user's apps and the popular ones, and offers to retry a failed page`() {
        setScreen(SearchPreviewData.apps)

        composeRule.onNode(tab(SearchFilter.Apps)).assertIsSelected()
        listOf(R.string.search_section_your_apps, R.string.search_section_popular_apps).forEach {
            composeRule.onNode(hasText(string(it)) and isHeading).assertExists()
        }
        composeRule.onAllNodes(isHeading).assertCountEquals(2)
        composeRule.onNodeWithText(string(R.string.search_retry)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `an app's Open sends its Mini App apart from its row, and only apps with one have it`() {
        setScreen(SearchPreviewData.apps)

        composeRule.onNode(hasContentDescription(openApp("Engine Weather"))).performClick()

        assertEquals(
            listOf(SearchEvent.OpenMiniApp(chatId = 31, botUserId = 31)),
            events.filterNot { it is SearchEvent.QueryChanged },
        )
        composeRule.onNode(hasContentDescription(openApp("Note Table"))).assertDoesNotExist()
        composeRule.assertAccessible()
    }

    /** What screen readers hear for app [name]'s "Open", the name isolated. */
    private fun openApp(name: String) = string(R.string.search_open_app_description, "\u2068$name\u2069")

    @Test
    fun `channels without a query that found none says so`() {
        setScreen(SearchPreviewData.noChannels)

        composeRule.onNodeWithText(string(R.string.search_no_channels_title)).assert(isHeading)
    }

    @Test
    fun `contacts without a query that found none says so`() {
        val all = SearchPreviewData.allContacts
        val none = (all.content as SearchContent.Results).copy(contacts = SearchSection.Items(persistentListOf()))
        setScreen(all.copy(content = none))

        composeRule.onNodeWithText(string(R.string.search_no_contacts_title)).assert(isHeading)
    }

    @Test
    fun `a query that found nothing says so`() {
        setScreen(SearchPreviewData.noResults)

        // The query, and the whole title, isolated (`bidiIsolated`).
        val title = "\u2068" + string(R.string.search_no_results_title, "\u2068qwxz\u2069") + "\u2069"
        composeRule.onNodeWithText(title).assert(isHeading)
    }

    private fun string(
        @StringRes id: Int,
        vararg args: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *args)

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private val isProgressIndicator = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
}

/** Longer than search's progress indicator waits before it shows. */
private const val PROGRESS_DELAY_MILLIS = 1_000L
